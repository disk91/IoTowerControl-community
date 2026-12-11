package com.disk91.devices.interfaces;

public enum DeviceBatType {
    LITHIUM_POLYMER_3V7,
    LITHIUM_POLYMER_7V4,
    LITHIUM_ION_3V0,
    LITHIUM_ION_3V6,
    NIMH_1V2,
    NIMH_2V4,
    NIMH_3V6,
    NIMH_4V8,
    UNKNOWN_BATTERY_TYPE,
    // No battery, the device is powered by the mains: always 100%, no voltage, no capacity, no low level
    MAINS_POWERED;

    /**
     * True when the device has no battery because it is powered by the mains
     * @return true for MAINS_POWERED
     */
    public boolean isMainsPowered() {
        return this == MAINS_POWERED;
    }
}
