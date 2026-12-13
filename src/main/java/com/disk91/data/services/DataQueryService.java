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
package com.disk91.data.services;

import com.disk91.common.tools.Now;
import com.disk91.common.tools.exceptions.ITNotFoundException;
import com.disk91.common.tools.exceptions.ITParseException;
import com.disk91.common.tools.exceptions.ITRightException;
import com.disk91.data.api.interfaces.DataDeviceValuesResponseItf;
import com.disk91.data.api.interfaces.DataFieldResponseItf;
import com.disk91.data.api.interfaces.DataPointResponseItf;
import com.disk91.data.api.interfaces.DataRowResponseItf;
import com.disk91.data.config.DataConfig;
import com.disk91.data.interfaces.DataCollection;
import com.disk91.data.interfaces.DataResolution;
import com.disk91.data.interfaces.DataStoreValue;
import com.disk91.devices.interfaces.DeviceFamilyAggregation;
import com.disk91.devices.interfaces.DeviceFamilyFieldType;
import com.disk91.devices.mdb.entities.Device;
import com.disk91.devices.mdb.entities.DeviceFamily;
import com.disk91.devices.mdb.entities.sub.DevFamilyField;
import com.disk91.devices.services.DeviceFamilyCache;
import com.disk91.devices.services.DeviceManagementService;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;

/**
 * Read the data of a device over a period. The resolution (non aggregated or aggregated data) is chosen from the
 * length of the period, the caller does not know the aggregation of the fields.
 */
@Service
public class DataQueryService {

    private final Logger log = LoggerFactory.getLogger(this.getClass());

    // Same rule as the family field names
    protected static final Pattern FIELD_NAME_PATTERN = Pattern.compile("^[A-Za-z0-9_\\-]{1,64}$");

    // A period can end slightly in the future (clock differences)
    protected static final long MAX_FUTURE_MS = 24 * 3_600_000L;

    @Autowired
    protected DataConfig dataConfig;

    @Autowired
    protected DeviceManagementService deviceManagementService;

    @Autowired
    protected DeviceFamilyCache deviceFamilyCache;

    @Autowired
    protected DataStoreService dataStoreService;

    @Autowired
    protected DataAggregatedQueryService dataAggregatedQueryService;

    /**
     * Get the values of fields of a device over a period. The requester needs the device read role on the device
     * (global role, role on a group of the device, or owner of a group of the device), decided by the devices module.
     * Up to data.query.raw.max.hours (72h) the non aggregated values are returned, up to data.query.hour.max.days (31)
     * the hourly aggregates, the daily aggregates above; a coarser resolution can be requested. The aggregated values
     * come from the files (archived months), MongoDB, and for the periods not yet aggregated are computed on the fly
     * from the non aggregated values (provisional).
     * @param requester - login or apikey
     * @param isGodAdmin - requester has ROLE_GOD_ADMIN
     * @param id - device id
     * @param names - comma separated field names, null or empty for all the fields of the device family
     * @param fromMs - start of the period (ms), null for toMs - data.query.default.hours
     * @param toMs - end of the period (ms), null for now
     * @param grouped - group the values by timestamp in rows
     * @param resolution - requested resolution (raw, hour, day), null or auto for the choice from the period
     * @param req - request for IP tracing
     * @return the values
     * @throws ITParseException - invalid device id, period, field names or resolution
     * @throws ITRightException - no device read role on the device
     * @throws ITNotFoundException - device not found
     */
    public DataDeviceValuesResponseItf getDeviceValues(
            String requester,
            boolean isGodAdmin,
            String id,
            String names,
            Long fromMs,
            Long toMs,
            boolean grouped,
            String resolution,
            HttpServletRequest req
    ) throws ITParseException, ITRightException, ITNotFoundException {

        // Rights decided by the devices module (device read)
        Device d = deviceManagementService.getReadableDevice(requester, isGodAdmin, id);

        long now = Now.NowUtcMs();
        long to = ( toMs != null ) ? toMs : now;
        long from = ( fromMs != null ) ? fromMs : to - dataConfig.getDataQueryDefaultHours() * 3_600_000L;
        if ( from < 0 || to <= from || to > now + MAX_FUTURE_MS ) throw new ITParseException("data-query-period-invalid");

        // Resolution: from the length of the period, or a coarser one requested
        int rawMax = dataConfig.getDataQueryRawMaxHours();
        int hourMax = dataConfig.getDataQueryHourMaxDays();
        DataResolution res;
        try {
            res = DataResolution.fromValue(resolution);
        } catch (IllegalArgumentException x) {
            log.warn("[data] Requester {} sent an invalid resolution", requester);
            throw new ITParseException("data-query-resolution-invalid");
        }
        if ( res == null ) res = DataResolution.fromPeriod(from, to, rawMax, hourMax);
        else if ( !res.isAllowed(from, to, rawMax, hourMax) ) throw new ITParseException("data-query-resolution-too-fine");

        DataDeviceValuesResponseItf r = new DataDeviceValuesResponseItf();
        r.setDeviceId(d.getId());
        r.setFromMs(from);
        r.setToMs(to);
        r.setGrouped(grouped);
        r.setResolution(res);
        r.setAvailable(true);
        r.setTimezone(d.getTimezone());

        // A device without family has no data structure, so no data
        DeviceFamily family = null;
        if ( d.getFamilyId() != null && !d.getFamilyId().isEmpty() ) {
            try {
                family = deviceFamilyCache.getFamily(d.getFamilyId());
            } catch (ITNotFoundException x) {
                log.warn("[data] Family {} of device {} not found", d.getFamilyId(), d.getId());
            }
        }
        List<DevFamilyField> fields = selectFields(family, names, requester);
        // A field never aggregated keeps its received values: the last raw window of the period, nothing before
        long rawFrom = Math.max(from, to - rawMax * 3_600_000L);
        for ( DevFamilyField f : fields ) {
            DataFieldResponseItf fr = buildField(f);
            fr.setResolution(res);
            if ( res != DataResolution.RAW && isNeverAggregated(f) ) {
                fr.setResolution(DataResolution.RAW);
                if ( rawFrom > from ) fr.setFromMs(rawFrom);
            }
            r.getFields().add(fr);
        }
        if ( fields.isEmpty() ) return r;
        if ( res != DataResolution.RAW ) {
            fillAggregated(r, d, family, fields, res, from, to, rawFrom, now, grouped);
            return r;
        }

        // Non aggregated values
        Map<String, DeviceFamilyFieldType> types = new HashMap<>();
        for ( DevFamilyField f : fields ) types.put(f.getName(), f.getType());
        int max = dataConfig.getDataQueryMaxValues();
        List<DataStoreValue> values;
        try {
            // All the collections: the collection of a field depends on its aggregation, which may change over time
            values = dataStoreService.readValues(d, types, null, from, to, false, max + 1);
        } catch (RuntimeException x) {
            log.error("[data] Values of device {} can't be read: {}", d.getId(), x.getClass().getSimpleName());
            values = new ArrayList<>();
        }
        if ( values.size() > max ) {
            r.setTruncated(true);
            values = values.subList(0, max);
        }

        if ( grouped ) {
            TreeMap<Long, DataRowResponseItf> rows = new TreeMap<>();
            for ( DataStoreValue v : values ) rows.computeIfAbsent(v.getTimeMs(), DataRowResponseItf::new).getV().put(v.getName(), v.getValue());
            r.setRows(new ArrayList<>(rows.values()));
        } else {
            Map<String, DataFieldResponseItf> fieldByName = new HashMap<>();
            for ( DataFieldResponseItf f : r.getFields() ) fieldByName.put(f.getName(), f);
            for ( DataStoreValue v : values ) fieldByName.get(v.getName()).getPoints().add(new DataPointResponseItf(v.getTimeMs(), v.getValue()));
        }
        return r;
    }

    /**
     * Fill the response with the aggregated values (hourly / daily)
     * @param r - response, with its fields
     * @param d - device
     * @param family - family of the device
     * @param fields - requested fields
     * @param res - HOUR or DAY
     * @param from - start of the period
     * @param to - end of the period
     * @param rawFrom - start of the received values returned for the fields never aggregated
     * @param now - current time
     * @param grouped - group the values by timestamp
     */
    protected void fillAggregated(DataDeviceValuesResponseItf r, Device d, DeviceFamily family, List<DevFamilyField> fields,
                                  DataResolution res, long from, long to, long rawFrom, long now, boolean grouped) {
        DataAggregatedQueryService.Result a = dataAggregatedQueryService.read(d, family, fields, res.getPeriod(), from, to, now);
        r.setProvisionalFromMs(a.provisionalFromMs());
        r.setPartial(a.partial());
        HashMap<String, List<DataPointResponseItf>> points = new HashMap<>(a.points());

        // Fields never aggregated: their received values of the last raw window of the period
        Map<String, DeviceFamilyFieldType> rawTypes = new HashMap<>();
        for ( DevFamilyField f : fields ) if ( isNeverAggregated(f) ) rawTypes.put(f.getName(), f.getType());
        if ( !rawTypes.isEmpty() ) {
            try {
                for ( DataStoreValue v : dataStoreService.readValues(d, rawTypes, DeviceFamilyAggregation.NONE, rawFrom, to, false, dataConfig.getDataQueryMaxValues() + 1) ) {
                    points.computeIfAbsent(v.getName(), k -> new ArrayList<>()).add(new DataPointResponseItf(v.getTimeMs(), v.getValue()));
                }
            } catch (RuntimeException x) {
                log.error("[data] Values of device {} can't be read: {}", d.getId(), x.getClass().getSimpleName());
            }
        }

        // Limit: the oldest points of all the fields are kept
        int max = dataConfig.getDataQueryMaxValues();
        int total = 0;
        for ( List<DataPointResponseItf> l : points.values() ) total += l.size();
        long limitT = Long.MAX_VALUE;
        if ( total > max ) {
            r.setTruncated(true);
            ArrayList<Long> times = new ArrayList<>(total);
            for ( List<DataPointResponseItf> l : points.values() ) for ( DataPointResponseItf p : l ) times.add(p.getT());
            times.sort(null);
            limitT = times.get(max - 1);
        }

        if ( grouped ) {
            TreeMap<Long, DataRowResponseItf> rows = new TreeMap<>();
            for ( Map.Entry<String, List<DataPointResponseItf>> e : points.entrySet() ) {
                for ( DataPointResponseItf p : e.getValue() ) {
                    if ( p.getT() > limitT ) break;
                    rows.computeIfAbsent(p.getT(), DataRowResponseItf::new).getV().put(e.getKey(), p.getV());
                }
            }
            r.setRows(new ArrayList<>(rows.values()));
        } else {
            for ( DataFieldResponseItf f : r.getFields() ) {
                List<DataPointResponseItf> l = points.get(f.getName());
                if ( l == null ) continue;
                for ( DataPointResponseItf p : l ) {
                    if ( p.getT() > limitT ) break;
                    f.getPoints().add(p);
                }
            }
        }
    }

    /**
     * True when a field is never aggregated (aggregation none or unknown): only its received values exist
     */
    protected static boolean isNeverAggregated(DevFamilyField f) {
        return DataCollection.fromAggregation(f.getAggregation()) == DataCollection.NONE;
    }

    /**
     * Select the requested fields in the device family data structure, in the order of the structure
     * @param family - device family, null when the device has none
     * @param names - comma separated field names, null or empty for all the fields
     * @param requester - requester, for the logs
     * @return the selected fields
     * @throws ITParseException - invalid name (data-query-field-invalid), name not in the family
     *                            (data-query-field-unknown), too many names (data-query-too-many-fields)
     */
    protected List<DevFamilyField> selectFields(DeviceFamily family, String names, String requester) throws ITParseException {
        LinkedHashSet<String> requested = new LinkedHashSet<>();
        if ( names != null && !names.isBlank() ) {
            for ( String n : names.split(",") ) {
                String t = n.trim();
                if ( t.isEmpty() ) continue;
                if ( !FIELD_NAME_PATTERN.matcher(t).matches() ) {
                    log.warn("[data] Requester {} sent an invalid field name", requester);
                    throw new ITParseException("data-query-field-invalid");
                }
                requested.add(t);
            }
            if ( requested.size() > dataConfig.getDataQueryMaxFields() ) throw new ITParseException("data-query-too-many-fields");
        }
        ArrayList<DevFamilyField> r = new ArrayList<>();
        List<DevFamilyField> struct = ( family != null && family.getDataStruct() != null ) ? family.getDataStruct() : List.of();
        for ( DevFamilyField f : struct ) {
            if ( f == null || f.getName() == null ) continue;
            if ( requested.isEmpty() || requested.contains(f.getName()) ) r.add(f);
        }
        if ( !requested.isEmpty() && r.size() != requested.size() ) throw new ITParseException("data-query-field-unknown");
        // All the fields of a large family are limited the same way
        if ( r.size() > dataConfig.getDataQueryMaxFields() ) throw new ITParseException("data-query-too-many-fields");
        return r;
    }

    /**
     * Build the description of a field for the response
     * @param f - family field
     * @return the field description, without value
     */
    protected DataFieldResponseItf buildField(DevFamilyField f) {
        DataFieldResponseItf r = new DataFieldResponseItf();
        r.setName(f.getName());
        r.setDescription(f.getDescription());
        r.setType(f.getType());
        r.setUnit(f.getUnit());
        r.setIsArray(f.getIsArray());
        r.setDisplay(DataValueConverter.isChartable(f.getType(), f.getIsArray()) ? DataFieldResponseItf.DISPLAY_CHART : DataFieldResponseItf.DISPLAY_LIST);
        r.setAggregation(( f.getAggregation() != null ) ? f.getAggregation() : DeviceFamilyAggregation.NONE);
        return r;
    }
}
