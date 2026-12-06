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
package com.disk91.devices.interfaces;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import static com.disk91.devices.interfaces.DeviceFamilyUnitCategory.*;

/**
 * DeviceFamilyFieldUnit - Unit of a data field produced by a device decoder.
 * The enum constant name is what is stored in database, the value is the external (JSON) representation,
 * so the external label can evolve without data migration. Matching is case-sensitive (mb != MB).
 * Each unit belongs to a category and has two i18n keys: getSlug() for its name, getNoteDetail() for its
 * detailed description. To add a unit, add a constant to this enum and the two i18n entries.
 * UNKNOWN is used for any value received from the API not matching a known unit, always rejected.
 */
public enum DeviceFamilyFieldUnit {

    // Generic
    NONE("none", GENERIC), PERCENT("percent", GENERIC), COUNT("count", GENERIC),

    // Temperature
    CELSIUS("celsius", TEMPERATURE), FAHRENHEIT("fahrenheit", TEMPERATURE), KELVIN("kelvin", TEMPERATURE),

    // Hygrometry
    PERCENT_RH("%RH", HYGROMETRY), G_PER_M3("g/m3", HYGROMETRY), PERCENT_VWC("%VWC", HYGROMETRY),
    M3_PER_M3("m3/m3", HYGROMETRY), MM_PER_DAY("mm/d", HYGROMETRY),

    // Pressure
    PASCAL("Pa", PRESSURE), HECTO_PASCAL("hPa", PRESSURE), KILO_PASCAL("kPa", PRESSURE), BAR("bar", PRESSURE),
    MILLI_BAR("mbar", PRESSURE), PSI("psi", PRESSURE), ATM("atm", PRESSURE), MM_HG("mmHg", PRESSURE),

    // Magnetic field
    MILLI_TESLA("mT", MAGNETIC_FIELD), MICRO_TESLA("uT", MAGNETIC_FIELD), NANO_TESLA("nT", MAGNETIC_FIELD),
    TESLA("T", MAGNETIC_FIELD),

    // Tension / Current / Power efficiency
    MILLI_VOLT("mV", ELECTRICITY), VOLT("V", ELECTRICITY), AMPERE("A", ELECTRICITY), MILLI_AMPERE("mA", ELECTRICITY),
    COS_PHI("cos Phy", ELECTRICITY), MILLI_WATT("mW", ELECTRICITY), WATT("W", ELECTRICITY),
    VOLT_AMPERE("VA", ELECTRICITY), KILO_VOLT_AMPERE("kVA", ELECTRICITY), JOULE("J", ELECTRICITY),

    // Electromagnetic field
    VOLT_PER_M("V/m", ELECTROMAGNETIC_FIELD), AMPERE_PER_M("A/m", ELECTROMAGNETIC_FIELD),

    // Energy quantity
    MILLI_AMPERE_HOUR("mAh", ENERGY), WATT_HOUR("Wh", ENERGY), MILLI_WATT_HOUR("mWh", ENERGY), CALORIE("cal", ENERGY),
    KILO_CALORIE("kcal", ENERGY), BTU("BTU", ENERGY), COULOMB("C", ENERGY), AMPERE_HOUR("Ah", ENERGY),

    // Other electrical units
    OHM("Ohm", ELECTRICAL_COMPONENT), FARAD("F", ELECTRICAL_COMPONENT), MILLI_FARAD("mF", ELECTRICAL_COMPONENT),
    HENRY("H", ELECTRICAL_COMPONENT), MILLI_HENRY("mH", ELECTRICAL_COMPONENT),

    // Frequency
    HERTZ("Hz", FREQUENCY), KILO_HERTZ("kHz", FREQUENCY), MEGA_HERTZ("MHz", FREQUENCY), GIGA_HERTZ("GHz", FREQUENCY),
    FPS("fps", FREQUENCY), BPM("bpm", FREQUENCY),

    // Time
    SECOND("s", TIME), MILLI_SECOND("ms", TIME), MINUTE("minute", TIME), HOUR("hours", TIME), DAY("days", TIME),
    TIMESTAMP_MS("timestampMs", TIME), TIMESTAMP_S("timestampS", TIME),

    // Light
    LUX("lux", LIGHT), LUMEN("lm", LIGHT), CANDELA("cd", LIGHT), WATT_PER_M2("W/m2", LIGHT), UV_INDEX("UVI", LIGHT),
    CANDELA_PER_M("cd/m", LIGHT),

    // Environmental - Sound / Pollution
    PPM("ppm", ENVIRONMENT), PPB("ppb", ENVIRONMENT), DECIBEL("dB", ENVIRONMENT), DBM("dBm", ENVIRONMENT),
    DECIBEL_A("db(A)", ENVIRONMENT), AQI("AQI", ENVIRONMENT), KG_CO2E("kgCO2e", ENVIRONMENT), G_CO2E("gCOE2e", ENVIRONMENT),

    // Acceleration / Gyroscope
    M_PER_S2("m/s2", MOTION), G_FORCE("G", MOTION), MILLI_G_FORCE("mG", MOTION), RAD_PER_S("rad/s", MOTION),
    DEG_PER_S("deg/s", MOTION),

    // Mass & Forces
    NEWTON("N", MASS_FORCE), NEWTON_METER("N-m", MASS_FORCE), KILOGRAM("kg", MASS_FORCE), GRAM("g", MASS_FORCE),
    POUND("lb", MASS_FORCE), OUNCE("oz", MASS_FORCE), TONNE("tonne", MASS_FORCE),

    // Distance / length
    METER("m", DISTANCE), CENTIMETER("cm", DISTANCE), MILLIMETER("mm", DISTANCE), MICROMETER("um", DISTANCE),
    NANOMETER("nm", DISTANCE), KILOMETER("km", DISTANCE), INCH("in", DISTANCE), FOOT("ft", DISTANCE),
    YARD("yd", DISTANCE), MILE("mi", DISTANCE),

    // Area
    M2("m2", AREA), CM2("cm2", AREA), MM2("mm2", AREA), KM2("km2", AREA), IN2("in2", AREA), FT2("ft2", AREA),
    YD2("yd2", AREA), MI2("mi2", AREA), HECTARE("ha", AREA), ACRE("acres", AREA),

    // Volume
    M3("m3", VOLUME), CM3("cm3", VOLUME), MM3("mm3", VOLUME), KM3("km3", VOLUME), IN3("in3", VOLUME),
    FT3("ft3", VOLUME), YD3("yd3", VOLUME), MI3("mi3", VOLUME), MILLILITER("mL", VOLUME), LITER("L", VOLUME),
    GALLON_US("gal US", VOLUME), GALLON_UK("gal UK", VOLUME),

    // Flow
    L_PER_S("L/s", FLOW), L_PER_MIN("L/min", FLOW), M3_PER_S("m3/s", FLOW), M3_PER_MIN("m3/min", FLOW),
    M3_PER_H("m3/h", FLOW), GAL_US_PER_S("gal US/s", FLOW), GAL_US_PER_MIN("gal US/min", FLOW),
    GAL_UK_PER_S("gal UK/s", FLOW), GAL_UK_PER_MIN("gal UK/min", FLOW),

    // Data transfer
    BIT_PER_S("b/s", DATA_RATE), KBIT_PER_S("kb/s", DATA_RATE), MBIT_PER_S("Mb/s", DATA_RATE),
    GBIT_PER_S("Gb/s", DATA_RATE), BYTE_PER_S("B/s", DATA_RATE), KBYTE_PER_S("kB/s", DATA_RATE),
    MBYTE_PER_S("MB/s", DATA_RATE), GBYTE_PER_S("GB/s", DATA_RATE), BAUD("Bd", DATA_RATE), IOPS("IOPS", DATA_RATE),

    // Data size
    BIT("b", DATA_SIZE), KBIT("kb", DATA_SIZE), MBIT("mb", DATA_SIZE), GBIT("gb", DATA_SIZE), TBIT("tb", DATA_SIZE),
    BYTE("B", DATA_SIZE), KBYTE("kB", DATA_SIZE), MBYTE("MB", DATA_SIZE), GBYTE("GB", DATA_SIZE), TBYTE("TB", DATA_SIZE),

    // Speed
    M_PER_S("m/s", SPEED), KM_PER_H("km/h", SPEED), MPH("mph", SPEED), KNOT("knots", SPEED), MM_PER_H("mm/h", SPEED),
    RPS("rps", SPEED), RPM("rpm", SPEED),

    // Angle
    RADIAN("rad", ANGLE), MILLI_RADIAN("mrad", ANGLE), DEGREE("deg", ANGLE),

    // GPS positioning
    LATITUDE("latitude", POSITIONING), LONGITUDE("longitude", POSITIONING), ALTITUDE("altitude", POSITIONING),
    HDOP("hdop", POSITIONING), PDOP("pdop", POSITIONING), VDOP("vdopt", POSITIONING),
    SATELLITES("satellites", POSITIONING), ACCURACY_METER("accuracy_meter", POSITIONING),

    // Chemistry
    MG_PER_L("mg/L", CHEMISTRY), MOL_PER_L("mol/L", CHEMISTRY), PERCENT_VOL("%vol", CHEMISTRY), PH("pH", CHEMISTRY),

    // Radioactivity
    BECQUEREL("Bq", RADIOACTIVITY), GRAY("Gy", RADIOACTIVITY), SIEVERT("Sv", RADIOACTIVITY),
    MICRO_SIEVERT("uSv", RADIOACTIVITY), CPM("CPM", RADIOACTIVITY), CPS("CPS", RADIOACTIVITY),

    // Currency
    EUR("EUR", CURRENCY), USD("USD", CURRENCY), GBP("GBP", CURRENCY), JPY("JPY", CURRENCY), CNY("CNY", CURRENCY),
    CHF("CHF", CURRENCY), CAD("CAD", CURRENCY), AUD("AUD", CURRENCY), NZD("NZD", CURRENCY), SEK("SEK", CURRENCY),
    NOK("NOK", CURRENCY), DKK("DKK", CURRENCY), ZAR("ZAR", CURRENCY), INR("INR", CURRENCY),

    UNKNOWN("unknown", DeviceFamilyUnitCategory.UNKNOWN);

    private final String value;
    private final DeviceFamilyUnitCategory category;

    private static final Map<String, DeviceFamilyFieldUnit> BY_VALUE;
    static {
        HashMap<String, DeviceFamilyFieldUnit> m = new HashMap<>();
        for ( DeviceFamilyFieldUnit u : values() ) {
            m.put(u.value, u);
        }
        BY_VALUE = Collections.unmodifiableMap(m);
    }

    DeviceFamilyFieldUnit(String value, DeviceFamilyUnitCategory category) {
        this.value = value;
        this.category = category;
    }

    /**
     * Get the external (JSON) representation of the unit
     * @return the unit as exposed by the API
     */
    @JsonValue
    public String getValue() {
        return value;
    }

    /**
     * Get the category of the unit
     * @return the unit category
     */
    public DeviceFamilyUnitCategory getCategory() {
        return category;
    }

    /**
     * Get the i18n key of the unit name
     * @return kebab-case i18n key
     */
    public String getSlug() {
        return "dev-unit-" + name().toLowerCase().replace('_', '-');
    }

    /**
     * Get the i18n key of the unit detailed description
     * @return kebab-case i18n key
     */
    public String getNoteDetail() {
        return getSlug() + "-note";
    }

    /**
     * Convert an external representation into the enum, case-sensitive
     * @param v - external value
     * @return the matching unit or UNKNOWN when not recognized
     */
    @JsonCreator
    public static DeviceFamilyFieldUnit fromValue(String v) {
        if ( v == null ) return null;
        DeviceFamilyFieldUnit u = BY_VALUE.get(v);
        return ( u != null ) ? u : UNKNOWN;
    }
}
