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
package com.disk91.iot.data;

import com.disk91.common.tools.exceptions.ITParseException;
import com.disk91.data.interfaces.DataCollection;
import com.disk91.data.interfaces.DataAggregationPeriod;
import com.disk91.data.interfaces.DataResolution;
import com.disk91.data.mdb.entities.DataRawValue;
import com.disk91.data.services.DataValueConverter;
import com.disk91.devices.interfaces.DeviceFamilyAggregation;
import com.disk91.devices.interfaces.DeviceFamilyFieldType;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.bson.Document;
import org.junit.jupiter.api.Test;

import java.util.Date;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Data module: storage routing, resolution and value conversion
 */
public class DataProcessingTests {

    private final ObjectMapper mapper = new ObjectMapper();

    private JsonNode j(String json) throws Exception {
        return mapper.readTree(json);
    }

    private Object conv(String json, DeviceFamilyFieldType type, boolean array) throws Exception {
        return DataValueConverter.fromJson(j(json), type, array, 10, 3);
    }

    private void invalid(String json, DeviceFamilyFieldType type, boolean array, String slug) {
        ITParseException x = assertThrows(ITParseException.class, () -> conv(json, type, array));
        assertEquals(slug, x.getMessage());
    }

    @Test
    public void testCollectionRouting() {
        assertEquals(DataCollection.NONE, DataCollection.fromAggregation(null));
        assertEquals(DataCollection.NONE, DataCollection.fromAggregation(DeviceFamilyAggregation.NONE));
        assertEquals(DataCollection.NONE, DataCollection.fromAggregation(DeviceFamilyAggregation.UNKNOWN));
        for ( DeviceFamilyAggregation a : List.of(DeviceFamilyAggregation.SUM, DeviceFamilyAggregation.AVG_MIN_MAX, DeviceFamilyAggregation.MIN, DeviceFamilyAggregation.MAX) ) {
            assertEquals(DataCollection.CALCULATION, DataCollection.fromAggregation(a));
        }
        assertEquals(DataCollection.COUNT, DataCollection.fromAggregation(DeviceFamilyAggregation.COUNT));
        assertEquals(DataCollection.COUNT_DISTINCT, DataCollection.fromAggregation(DeviceFamilyAggregation.COUNT_DISTINCT));
        for ( DeviceFamilyAggregation a : List.of(DeviceFamilyAggregation.FIRST, DeviceFamilyAggregation.LAST, DeviceFamilyAggregation.INCREASE) ) {
            assertEquals(DataCollection.FIRST_LAST, DataCollection.fromAggregation(a));
        }
        assertEquals(DataCollection.COUNTER, DataCollection.fromAggregation(DeviceFamilyAggregation.COUNTER));
        assertEquals(DataCollection.COMPACT, DataCollection.fromAggregation(DeviceFamilyAggregation.COMPACT));
        assertEquals("data_raw_compact", DataCollection.COMPACT.getCollectionName());
    }

    @Test
    public void testResolution() {
        long h = 3_600_000L;
        assertEquals(DataResolution.RAW, DataResolution.fromPeriod(0, 72 * h, 72, 31));
        assertEquals(DataResolution.HOUR, DataResolution.fromPeriod(0, 72 * h + 1, 72, 31));
        assertEquals(DataResolution.RAW, DataResolution.fromPeriod(0, 100 * h, 120, 31));
        assertEquals(DataResolution.HOUR, DataResolution.fromPeriod(0, 31 * 24 * h, 72, 31));
        assertEquals(DataResolution.DAY, DataResolution.fromPeriod(0, 31 * 24 * h + 1, 72, 31));
        // A coarser resolution can be requested, never a finer one
        assertTrue(DataResolution.DAY.isAllowed(0, h, 72, 31));
        assertTrue(DataResolution.HOUR.isAllowed(0, 100 * h, 72, 31));
        assertFalse(DataResolution.RAW.isAllowed(0, 100 * h, 72, 31));
        assertFalse(DataResolution.HOUR.isAllowed(0, 40 * 24 * h, 72, 31));
        assertNull(DataResolution.fromValue("auto"));
        assertNull(DataResolution.fromValue(null));
        assertEquals(DataResolution.DAY, DataResolution.fromValue("Day"));
        assertThrows(IllegalArgumentException.class, () -> DataResolution.fromValue("minute"));
        assertEquals(DataAggregationPeriod.HOUR, DataResolution.HOUR.getPeriod());
        assertNull(DataResolution.RAW.getPeriod());
        assertEquals("raw", DataResolution.RAW.getValue());
    }

    @Test
    public void testNumbers() throws Exception {
        assertEquals(12L, conv("12", DeviceFamilyFieldType.INTEGER, false));
        assertEquals(12L, conv("12.0", DeviceFamilyFieldType.INTEGER, false));
        assertEquals(-3L, conv("\" -3 \"", DeviceFamilyFieldType.INTEGER, false));
        assertEquals(4L, conv("\"4.0\"", DeviceFamilyFieldType.INTEGER, false));
        invalid("12.5", DeviceFamilyFieldType.INTEGER, false, "data-value-invalid");
        invalid("true", DeviceFamilyFieldType.INTEGER, false, "data-value-invalid");
        invalid("\"abc\"", DeviceFamilyFieldType.INTEGER, false, "data-value-invalid");
        invalid("99999999999999999999", DeviceFamilyFieldType.INTEGER, false, "data-value-invalid");
        assertEquals(21.5, conv("21.5", DeviceFamilyFieldType.DOUBLE, false));
        assertEquals(3.0, conv("3", DeviceFamilyFieldType.DOUBLE, false));
        assertEquals(22.5, conv("\"22.5\"", DeviceFamilyFieldType.DOUBLE, false));
        invalid("\"NaN\"", DeviceFamilyFieldType.DOUBLE, false, "data-value-invalid");
        invalid("{\"a\":1}", DeviceFamilyFieldType.DOUBLE, false, "data-value-invalid");
        invalid("null", DeviceFamilyFieldType.DOUBLE, false, "data-value-invalid");
    }

    @Test
    public void testBooleansAndStrings() throws Exception {
        assertEquals(true, conv("true", DeviceFamilyFieldType.BOOLEAN, false));
        assertEquals(true, conv("1", DeviceFamilyFieldType.BOOLEAN, false));
        assertEquals(false, conv("\"FALSE\"", DeviceFamilyFieldType.BOOLEAN, false));
        invalid("2", DeviceFamilyFieldType.BOOLEAN, false, "data-value-invalid");
        invalid("\"yes\"", DeviceFamilyFieldType.BOOLEAN, false, "data-value-invalid");
        assertEquals("ok", conv("\"ok\"", DeviceFamilyFieldType.STRING, false));
        assertEquals("12.5", conv("12.5", DeviceFamilyFieldType.STRING, false));
        assertEquals("0123456789", conv("\"0123456789abc\"", DeviceFamilyFieldType.STRING, false));
        assertEquals("{\"a\":1}", conv("{\"a\":1}", DeviceFamilyFieldType.STRING, false));
    }

    @Test
    public void testArrays() throws Exception {
        assertEquals(List.of(1L, 2L, 3L), conv("[1,2,3]", DeviceFamilyFieldType.INTEGER, true));
        assertEquals(List.of(7L), conv("7", DeviceFamilyFieldType.INTEGER, true));
        assertEquals(List.of(), conv("[]", DeviceFamilyFieldType.INTEGER, true));
        assertEquals(List.of("a", "b"), conv("[\"a\",\"b\"]", DeviceFamilyFieldType.STRING, true));
        invalid("[1,2,3,4]", DeviceFamilyFieldType.INTEGER, true, "data-array-too-large");
        invalid("[1,\"x\"]", DeviceFamilyFieldType.INTEGER, true, "data-value-invalid");
        invalid("[1,2]", DeviceFamilyFieldType.INTEGER, false, "data-value-invalid");
        assertEquals(List.of("1", "true"), DataValueConverter.toStrings(List.of(1L, true)));
    }

    @Test
    public void testFromStringAndDisplay() throws Exception {
        assertEquals(5L, DataValueConverter.fromString("5", DeviceFamilyFieldType.INTEGER));
        assertEquals(5.5, DataValueConverter.fromString("5.5", DeviceFamilyFieldType.DOUBLE));
        assertEquals(true, DataValueConverter.fromString("true", DeviceFamilyFieldType.BOOLEAN));
        assertEquals("x", DataValueConverter.fromString("x", DeviceFamilyFieldType.STRING));
        assertThrows(ITParseException.class, () -> DataValueConverter.fromString("x", DeviceFamilyFieldType.INTEGER));
        assertTrue(DataValueConverter.isChartable(DeviceFamilyFieldType.DOUBLE, false));
        assertTrue(DataValueConverter.isChartable(DeviceFamilyFieldType.INTEGER, false));
        assertFalse(DataValueConverter.isChartable(DeviceFamilyFieldType.INTEGER, true));
        assertFalse(DataValueConverter.isChartable(DeviceFamilyFieldType.BOOLEAN, false));
        assertFalse(DataValueConverter.isChartable(DeviceFamilyFieldType.STRING, false));
    }

    @Test
    public void testTimeSeriesDocument() {
        DataRawValue v = new DataRawValue();
        v.setDeviceId("dev1");
        v.setName("temperature");
        v.setTimeMs(1_700_000_000_000L);
        v.setAggregationTimeMs(1_700_003_600_000L);
        v.setValue(21.5);
        Document d = v.toDocument();
        // Only the time, the meta (device, field), the aggregation time and the value are stored
        assertEquals(List.of(DataRawValue.F_TIME, DataRawValue.F_META, DataRawValue.F_AGGREGATION_TIME, DataRawValue.F_VALUE), List.copyOf(d.keySet()));
        assertEquals(new Date(1_700_000_000_000L), d.get(DataRawValue.F_TIME));
        assertEquals("dev1", d.get(DataRawValue.F_META, Document.class).getString(DataRawValue.F_DEVICE_ID));
        DataRawValue r = DataRawValue.fromDocument(d);
        assertNotNull(r);
        assertEquals("temperature", r.getName());
        assertEquals(1_700_003_600_000L, r.getAggregationTimeMs());
        assertEquals(21.5, r.getValue());
        assertFalse(r.isEncrypted());

        // An encrypted value is stored apart, no flag
        v.setEncrypted(true);
        v.setValue(List.of("enc1", "enc2"));
        d = v.toDocument();
        assertFalse(d.containsKey(DataRawValue.F_VALUE));
        r = DataRawValue.fromDocument(d);
        assertTrue(r.isEncrypted());
        assertEquals(List.of("enc1", "enc2"), r.getValue());

        // Projection without the time
        assertNull(DataRawValue.fromDocument(new Document(DataRawValue.F_VALUE, 1L)));
    }
}
