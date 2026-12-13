/*
 * Copyright (c) - Paul Pinault (aka disk91) - 2026.
 *
 *    Permission is hereby granted, free of charge, to any person obtaining a copy of this software
 *    and associated documentation files (the "Software"), to deal in the Software without restriction,
 *    including without limitation the rights to use, copy, modify, merge, publish, distribute,
 *    sublicense, and/or sell copies of the Software, and to permit persons to whom the Software is
 *    furnished to do so, subject to the following conditions:
 *
 *    The above copyright notice and this permission notice shall be included in all copies or
 *    substantial portions of the Software.
 *
 *    THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 *    IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS
 *    FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS
 *    OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY,
 *    WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT OF OR
 *    IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.
 */
package com.disk91.data.aggregators;

import com.disk91.common.tools.exceptions.ITNotFoundException;
import com.disk91.common.tools.exceptions.ITParseException;
import com.disk91.data.interfaces.*;
import com.disk91.data.mdb.entities.DataRawValue;
import com.disk91.devices.interfaces.DeviceFamilyAggregation;
import com.disk91.devices.interfaces.DeviceFamilyFieldUnit;
import com.disk91.devices.mdb.entities.Device;
import com.disk91.devices.mdb.entities.DeviceFamily;
import com.disk91.devices.mdb.entities.sub.DevFamilyField;
import com.disk91.devices.services.DeviceCache;
import com.disk91.devices.services.DeviceFamilyCache;
import com.mongodb.MongoException;
import com.mongodb.client.MongoCursor;
import com.mongodb.client.model.Sorts;
import org.bson.Document;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * Compaction of the values that can't be aggregated (family field aggregation "compact", collection data_raw_compact),
 * to keep their history once the detailed values are removed:
 * - a value (state, mode, text, boolean, array, number): its changes as segments of the same value, or fixed slots
 *   with the dominant value when it changes too often (DataCompactValues);
 * - a position (latitude and longitude fields in compact, with the optional accuracy_meter field, found with the
 *   units of the device family): area, distance, still flag and simplified track (DataCompactPosition), stored under
 *   the name of the latitude field.
 *
 * Hourly and daily: from the raw values of the local period (the segments and the tracks of a day can't be built from
 * the hours without loss), streamed sorted by device, field and time; the values of one device are kept in memory,
 * processed when the next device starts, then released. The results are written by batch.
 *
 * The values of an encrypted field are decrypted to be compared and stay encrypted as stored in the segments; the
 * summary of an encrypted position is stored as one encrypted JSON string. encrypted = true for both.
 *
 * Parallelizable: a period does not depend on the previous one.
 */
@Service
public class DataCompactAggregator extends DataAbstractAggregator {

    private final Logger log = LoggerFactory.getLogger(this.getClass());

    public static final String F_KIND = "kind";
    public static final String KIND_VALUES = "values";
    public static final String KIND_POSITION = "position";
    public static final String F_COUNT = "count";
    public static final String F_POSITION = "position";
    public static final String F_LON_NAME = "lonName";
    public static final String F_ACC_NAME = "accName";

    @Autowired
    protected DeviceCache deviceCache;

    @Autowired
    protected DeviceFamilyCache deviceFamilyCache;

    @Override
    public DataCollection getCollection() {
        return DataCollection.COMPACT;
    }

    @Override
    public boolean isParallelizable() {
        return true;
    }

    /**
     * Latitude, longitude and accuracy fields of a position in a device family
     * @param lat - latitude field name
     * @param lon - longitude field name
     * @param acc - accuracy field name, null when none
     */
    public record PositionSpec(String lat, String lon, String acc) {}

    /**
     * State of a job: caches and pending results
     */
    protected static class JobState {
        protected final HashMap<String, Optional<Device>> keys = new HashMap<>();
        protected final HashMap<String, List<PositionSpec>> familySpecs = new HashMap<>();
        protected final ArrayList<DataAggregatedValue> out = new ArrayList<>();
        protected long stored = 0;
        protected long positions = 0;
    }

    @Override
    public long aggregate(DataAggregationContext ctx) throws ITParseException {
        JobState job = new JobState();
        String device = null;
        LinkedHashMap<String, List<DataRawValue>> fields = new LinkedHashMap<>();
        try ( MongoCursor<Document> c = rawCollection().find(periodFilter(ctx))
                .projection(rawProjection())
                .sort(Sorts.ascending(DataRawValue.F_META_DEVICE_ID, DataRawValue.F_META_NAME, DataRawValue.F_TIME))
                .allowDiskUse(true)
                .batchSize(READ_BATCH)
                .iterator() ) {
            while ( c.hasNext() ) {
                DataRawValue rv = DataRawValue.fromDocument(c.next());
                if ( rv == null || rv.getDeviceId() == null || rv.getName() == null || rv.getValue() == null ) continue;
                if ( !rv.getDeviceId().equals(device) ) {
                    // Next device: the values of the previous one are complete
                    if ( device != null ) processDevice(ctx, job, device, fields);
                    if ( ctx.isStopRequested() ) throw new ITParseException("data-aggr-job-interrupted");
                    device = rv.getDeviceId();
                    fields = new LinkedHashMap<>();
                }
                fields.computeIfAbsent(rv.getName(), k -> new ArrayList<>()).add(rv);
            }
        } catch (MongoException x) {
            log.error("[data] Compact values of {} can't be read: {}", label(ctx), x.getClass().getSimpleName());
            throw new ITParseException("data-aggr-source-read-failed");
        }
        if ( device != null ) processDevice(ctx, job, device, fields);
        job.stored += store(ctx, job.out, true);
        log.debug("[data] Compact {} {}: {} fields compacted ({} positions)", ctx.getPeriod().getValue(), label(ctx), job.stored, job.positions);
        return job.stored;
    }

    /**
     * Compact the values of one device: its positions, then its other fields
     * @param ctx - job context
     * @param job - job state
     * @param deviceId - device
     * @param fields - values of the device per field, sorted by time
     * @throws ITParseException - store or encryption failure
     */
    protected void processDevice(DataAggregationContext ctx, JobState job, String deviceId, LinkedHashMap<String, List<DataRawValue>> fields)
            throws ITParseException {
        boolean hour = ( ctx.getPeriod() == DataAggregationPeriod.HOUR );

        // Positions: latitude / longitude (and accuracy) fields of the family processed together
        for ( PositionSpec spec : positionSpecs(job, deviceId) ) {
            List<DataRawValue> lat = fields.get(spec.lat());
            List<DataRawValue> lon = fields.get(spec.lon());
            if ( lat == null || lon == null ) continue;
            fields.remove(spec.lat());
            fields.remove(spec.lon());
            List<DataRawValue> acc = ( spec.acc() != null ) ? fields.remove(spec.acc()) : null;
            DataAggregatedValue v = position(ctx, job, deviceId, spec, lat, lon, acc,
                    hour ? dataConfig.getDataAggrCompactTrackPointsHour() : dataConfig.getDataAggrCompactTrackPointsDay());
            if ( v != null ) {
                job.out.add(v);
                job.positions++;
            }
        }

        // Other fields: changes of the value
        long silence = Math.max(1, dataConfig.getDataAggrCompactSilenceMinutes()) * 60_000L;
        int maxSegments = hour ? dataConfig.getDataAggrCompactMaxSegmentsHour() : dataConfig.getDataAggrCompactMaxSegmentsDay();
        for ( Map.Entry<String, List<DataRawValue>> e : fields.entrySet() ) {
            boolean encrypted = e.getValue().stream().anyMatch(DataRawValue::isEncrypted);
            Device dev = encrypted ? keyedDevice(job.keys, deviceId) : null;
            if ( encrypted && dev == null ) continue;
            ArrayList<DataCompactValues.Point> pts = new ArrayList<>(e.getValue().size());
            for ( DataRawValue rv : e.getValue() ) {
                pts.add(new DataCompactValues.Point(rv.getTimeMs(), rv.getAggregationTimeMs(), compareKey(dev, rv), rv.getValue()));
            }
            Document r = DataCompactValues.build(pts, ctx.getFromMs(), ctx.getToMs(), silence, maxSegments);
            if ( r == null ) continue;
            DataAggregatedValue v = DataAggregatedValue.of(deviceId, e.getKey(), ctx.getFromMs()).with(F_KIND, KIND_VALUES);
            for ( Map.Entry<String, Object> x : r.entrySet() ) v.with(x.getKey(), x.getValue());
            if ( encrypted ) v.with(F_ENCRYPTED, true);
            job.out.add(v);
        }
        job.stored += store(ctx, job.out, false);
    }

    /**
     * Summary of a position: latitude, longitude and accuracy values of the same frame (same real time) joined
     * @return the aggregated value, null without valid position or when encrypted without device key
     * @throws ITParseException - encryption failure
     */
    protected DataAggregatedValue position(DataAggregationContext ctx, JobState job, String deviceId, PositionSpec spec,
                                           List<DataRawValue> lat, List<DataRawValue> lon, List<DataRawValue> acc, int maxTrack)
            throws ITParseException {
        boolean encrypted = lat.stream().anyMatch(DataRawValue::isEncrypted) || lon.stream().anyMatch(DataRawValue::isEncrypted)
                || ( acc != null && acc.stream().anyMatch(DataRawValue::isEncrypted) );
        Device dev = encrypted ? keyedDevice(job.keys, deviceId) : null;
        if ( encrypted && dev == null ) return null;

        HashMap<Long, DataRawValue> lonAt = new HashMap<>();
        for ( DataRawValue rv : lon ) lonAt.putIfAbsent(rv.getTimeMs(), rv);
        HashMap<Long, DataRawValue> accAt = new HashMap<>();
        if ( acc != null ) for ( DataRawValue rv : acc ) accAt.putIfAbsent(rv.getTimeMs(), rv);

        ArrayList<DataCompactPosition.GeoPoint> pts = new ArrayList<>(lat.size());
        for ( DataRawValue la : lat ) {
            DataRawValue lo = lonAt.get(la.getTimeMs());
            if ( lo == null ) continue;
            Double y = number(dev, la), x = number(dev, lo);
            if ( y == null || x == null ) continue;
            DataRawValue ac = accAt.get(la.getTimeMs());
            pts.add(new DataCompactPosition.GeoPoint(la.getTimeMs(), y, x, ( ac != null ) ? number(dev, ac) : null));
        }
        Document pos = DataCompactPosition.build(pts, Math.max(1, dataConfig.getDataAggrCompactStillRadiusM()), maxTrack);
        if ( pos == null ) {
            log.debug("[data] Position {} of device {} without valid position in {}", spec.lat(), deviceId, label(ctx));
            return null;
        }
        DataAggregatedValue v = DataAggregatedValue.of(deviceId, spec.lat(), ctx.getFromMs())
                .with(F_KIND, KIND_POSITION)
                .with(F_LON_NAME, spec.lon());
        if ( spec.acc() != null ) v.with(F_ACC_NAME, spec.acc());
        v.with(F_COUNT, pos.get(DataCompactPosition.F_COUNT));
        if ( encrypted ) {
            // A position of an encrypted field is never stored in clear: the whole summary is encrypted
            v.with(F_POSITION, protect(dev, pos.toJson())).with(F_ENCRYPTED, true);
        } else {
            v.with(F_POSITION, pos);
        }
        return v;
    }

    // ==========================
    // Tools

    /**
     * Position fields of the family of a device, cached per family for the job
     * @return the positions, empty when none or when the device / family is unknown
     */
    protected List<PositionSpec> positionSpecs(JobState job, String deviceId) {
        String familyId;
        try {
            familyId = deviceCache.getDevice(deviceId).getFamilyId();
        } catch (ITNotFoundException x) {
            return List.of();
        }
        if ( familyId == null ) return List.of();
        return job.familySpecs.computeIfAbsent(familyId, id -> {
            try {
                DeviceFamily f = deviceFamilyCache.getFamily(id);
                return pairPositions(f.getDataStruct());
            } catch (ITNotFoundException x) {
                return List.of();
            }
        });
    }

    /**
     * Find the positions of a data structure: compact, non array fields with the units latitude, longitude and
     * accuracy_meter. One latitude and one longitude are paired whatever their names; several are paired by name once
     * the latitude / longitude / accuracy words are removed (gps_lat + gps_lon, home_latitude + home_longitude). An
     * accuracy field is attached by the same name, or when it is the only one for a single position.
     * @param fields - data structure of the family
     * @return the positions found
     */
    public static List<PositionSpec> pairPositions(List<DevFamilyField> fields) {
        ArrayList<String> lats = new ArrayList<>(), lons = new ArrayList<>(), accs = new ArrayList<>();
        if ( fields == null ) return List.of();
        for ( DevFamilyField f : fields ) {
            if ( f == null || f.getName() == null || f.getIsArray() || f.getAggregation() != DeviceFamilyAggregation.COMPACT ) continue;
            if ( f.getUnit() == DeviceFamilyFieldUnit.LATITUDE ) lats.add(f.getName());
            else if ( f.getUnit() == DeviceFamilyFieldUnit.LONGITUDE ) lons.add(f.getName());
            else if ( f.getUnit() == DeviceFamilyFieldUnit.ACCURACY_METER ) accs.add(f.getName());
        }
        ArrayList<PositionSpec> r = new ArrayList<>();
        if ( lats.size() == 1 && lons.size() == 1 ) {
            String acc = ( accs.size() == 1 ) ? accs.getFirst() : accs.stream().filter(a -> base(a).equals(base(lats.getFirst()))).findFirst().orElse(null);
            r.add(new PositionSpec(lats.getFirst(), lons.getFirst(), acc));
            return r;
        }
        for ( String la : lats ) {
            String b = base(la);
            lons.stream().filter(lo -> base(lo).equals(b)).findFirst().ifPresent(lo ->
                    r.add(new PositionSpec(la, lo, accs.stream().filter(a -> base(a).equals(b)).findFirst().orElse(null))));
        }
        return r;
    }

    /**
     * Name of a position field without the latitude / longitude / accuracy words and separators
     */
    protected static String base(String name) {
        return name.toLowerCase(Locale.ROOT)
                .replaceAll("latitude|longitude|accuracy_meter|accuracy|long|lat|lng|lon|acc", "")
                .replaceAll("[^a-z0-9]+", "");
    }

    /**
     * Clear comparison key of a value: decrypted for an encrypted value (each element of an array)
     * @return the key, null when it can't be decrypted
     */
    protected String compareKey(Device dev, DataRawValue rv) {
        Object v = rv.getValue();
        if ( !rv.isEncrypted() ) return String.valueOf(v);
        if ( v instanceof Collection<?> l ) {
            StringBuilder sb = new StringBuilder("[");
            for ( Object o : l ) {
                String c = dataStoreService.decryptToString(dev, o);
                if ( c == null ) return null;
                sb.append(c).append('\u0001');
            }
            return sb.append(']').toString();
        }
        return dataStoreService.decryptToString(dev, v);
    }

    /**
     * Numeric value of a raw value, decrypted when needed
     * @return the value, null when not a number
     */
    protected Double number(Device dev, DataRawValue rv) {
        var d = decimal(dev, rv.getValue(), rv.isEncrypted());
        return ( d != null ) ? d.doubleValue() : null;
    }
}
