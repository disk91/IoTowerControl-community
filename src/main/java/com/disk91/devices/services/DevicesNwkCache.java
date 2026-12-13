/*
 * Copyright (c) - Paul Pinault (aka disk91) - 2024.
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
package com.disk91.devices.services;

import com.disk91.common.tools.CloneableObject;
import com.disk91.common.tools.Now;
import com.disk91.common.tools.ObjectCache;
import com.disk91.common.tools.exceptions.ITNotFoundException;
import com.disk91.devices.config.DevicesConfig;
import com.disk91.devices.interfaces.DeviceState;
import com.disk91.devices.mdb.entities.Device;
import com.disk91.devices.mdb.entities.sub.DevHardwareId;
import com.disk91.devices.mdb.entities.sub.DeviceHistoryReason;
import com.disk91.devices.mdb.repositories.DevicesRepository;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

@Service
public class DevicesNwkCache {

    private final Logger log = LoggerFactory.getLogger(this.getClass());

    /**
     * Device Cache Using the networkIds as a key for the Search
     * Must be read only !
     */

    @Autowired
    protected DevicesConfig deviceConfig;

    @Autowired
    protected DevicesRepository devicesRepository;

    @Autowired
    protected MeterRegistry meterRegistry;

    @Autowired
    protected DeviceCache deviceCache;


    // ================================================================================================================
    // CACHE SERVICE
    // ================================================================================================================

    private static class DeviceNwkCacheEntry implements CloneableObject<DeviceNwkCacheEntry> {
        public String deviceId;
        public DeviceNwkCacheEntry clone() {
            DeviceNwkCacheEntry copy = new DeviceNwkCacheEntry();
            copy.deviceId = this.deviceId;
            return copy;
        }
    }

    private ObjectCache<String, DeviceNwkCacheEntry> devicesCache;

    protected boolean serviceEnable = false;
    protected final ArrayList<DeviceState> validStates = new ArrayList<>();

    @PostConstruct
    private void initDevicesNwkCache() {
        log.info("[devices] initDevicesNwkCache");
        if ( deviceConfig.getDevicesNwkIdCacheMaxSize() > 0 ) {
            this.devicesCache = new ObjectCache<String, DeviceNwkCacheEntry>(
                    "DevicesNwkROCache",
                    deviceConfig.getDevicesNwkIdCacheMaxSize(),
                    deviceConfig.getDevicesNwkIdCacheExpiration()*1000L
            ) {
                @Override
                synchronized public void onCacheRemoval(String key, DeviceNwkCacheEntry obj, boolean batch, boolean last) {
                    // read only cache, do nothing
                }
                @Override
                public void bulkCacheUpdate(List<DeviceNwkCacheEntry> objects) {
                    // read only cache, do nothing
                }
            };
        }

        this.serviceEnable = true;

        Gauge.builder("devices_nwkid_cache_sum_time", this.devicesCache.getTotalCacheTime())
                .description("[Devices] total time cache execution")
                .register(meterRegistry);
        Gauge.builder("devices_nwkid_cache_sum", this.devicesCache.getTotalCacheTry())
                .description("[Devices] total cache try")
                .register(meterRegistry);
        Gauge.builder("devices_nwkid_cache_miss", this.devicesCache.getCacheMissStat())
                .description("[Devices] total cache miss")
                .register(meterRegistry);

        // Setup the state we consider for the cache as active devices (the other will be rejected)
        this.validStates.add(DeviceState.ACTIVATED);
        this.validStates.add(DeviceState.OPEN);
        this.validStates.add(DeviceState.ACTION_PENDING);
        this.validStates.add(DeviceState.ACTION_DONE);
    }

    @PreDestroy
    public void destroy() {
        log.info("[devices] DevicesNwkCache stopping");
        this.serviceEnable = false;
        if ( deviceConfig.getDevicesNwkIdCacheMaxSize() > 0 ) {
            devicesCache.deleteCache();
        }
        log.info("[devices] DevicesNwkCache stopped");
    }

    @Scheduled(fixedRateString = "${devices.cache.log.period:PT24H}", initialDelay = 3605_000)
    protected void devicesNwkCacheStatus() {
        try {
            Duration duration = Duration.parse(deviceConfig.getDevicesNwkIdCacheLogPeriod());
            if (duration.toMillis() >= Now.ONE_FULL_DAY ) return;
        } catch (Exception ignored) {}
        if ( ! this.serviceEnable || deviceConfig.getDevicesNwkIdCacheMaxSize() == 0 ) return;
        this.devicesCache.log();
    }

    // ================================================================================================================
    // Cache access
    // ================================================================================================================

    /**
     * Get the device from the cache or from the database if not in cache
     * @param type - type of networkId ( ex LoRa )
     * @param key - param of the search ( ex deveui)
     * @param value - param of the search ( ex value for deveui)
     * @return the device object
     * @throws ITNotFoundException if not found
     */
    public Device getDevice(String type, String key, String value) throws ITNotFoundException {
        if (!this.serviceEnable || deviceConfig.getDevicesNwkIdCacheMaxSize() == 0) {
            // direct access from database
            List<Device> u = devicesRepository.findDevicesByCommunicationIdTypeAndParamAndStates(type, key, value, this.validStates);
            if (u == null || u.isEmpty()) throw new ITNotFoundException("device-not-found");
            if ( u.size() > 1 ) {
                log.warn("[devices] getDevice multiple devices found for {}:{}/{}", type, key,value);
            }
            deviceCache.addDevicesToCache(u.getFirst());
            return u.getFirst().clone();
        } else {
            String searchKey = type + ":" + key + ":" + value;
            DeviceNwkCacheEntry u = this.devicesCache.get(searchKey);
            if (u == null) {
                // not in cache, get it from the database
                List<Device> _u = devicesRepository.findDevicesByCommunicationIdTypeAndParamAndStates(type, key, value, this.validStates);
                if (_u == null || _u.isEmpty()) throw new ITNotFoundException("device-not-found");
                if ( _u.size() > 1 ) {
                    log.warn("[devices] getDevice multiple devices found for {}:{}/{}", type, key,value);
                }
                Device d = _u.getFirst();
                deviceCache.addDevicesToCache(d);
                u = new DeviceNwkCacheEntry();
                u.deviceId = d.getId();
                this.devicesCache.put(u, searchKey);
                return d;
            }
            return deviceCache.getDevice(u.deviceId);
        }
    }

    // Wrapper to the underlaying device cache to avoid import of the other cache
    public void saveDevice(Device d, DeviceHistoryReason reason) {
        if ( ! this.serviceEnable || deviceConfig.getDevicesNwkIdCacheMaxSize() == 0 ) return;
        if ( d == null ) return;
        deviceCache.saveDevice(d, reason);
    }

    /**
     * Remove a device from the local cache if exists (this is when the user has been updated somewhere else
     * @param deviceId - deviceId to be removed
     * @return
     */
    public void flushDevice(String deviceId) {
        if ( this.serviceEnable && deviceConfig.getDevicesNwkIdCacheMaxSize() > 0 ) {
            // This is a bit complex because we need to list all devices in the cache and remove those matching the deviceId
            // there is no key to directly find the deviceId
            // So as we use the cache for just the link nwkId -> DeviceId we may just remove entry when this information
            // has changed.
            ConcurrentLinkedQueue<String> kToRemove = new ConcurrentLinkedQueue<>();
            List<String> keys = Collections.list(this.devicesCache.list());
            keys.parallelStream().forEach(k -> {
                DeviceNwkCacheEntry e = this.devicesCache.get(k);
                if (e != null && e.deviceId != null && e.deviceId.equals(deviceId)) {
                    kToRemove.add(k);
                }
            });

            String k = kToRemove.poll();
            if ( k == null ) return;
            do {
                this.devicesCache.remove(k, false);
                k = kToRemove.poll();
            } while ( k != null );
        }
    }

    /**
     * We are going to create a device, but first we will make sure it has not been
     * created in parallel, to avoid duplicates that would be problematic. Only an actual creation is counted in the
     * created devices metric (a device created in parallel is returned without being counted again).
     *
     * @param d - device to create
     * @param type - communication id type (LoRa, sigfox...)
     * @param key - communication id key (deveui...)
     * @param value - communication id value
     * @param protocol - protocol id of the frame at the origin of the creation, for the metrics
     * @return the created device, the device created in parallel, null on incoherent state
     */
    synchronized public Device createDevice(Device d, String type, String key, String value, String protocol) {
        String searchKey = type + ":" + key + ":" + value;
        DeviceNwkCacheEntry u = this.devicesCache.get(searchKey);
        if ( u == null) {
            d = devicesRepository.save(d);
            deviceCache.addDevicesToCache(d);
            u = new DeviceNwkCacheEntry();
            u.deviceId = d.getId();
            this.devicesCache.put(u, searchKey);
            incDevicesCreated(protocol);
            log.info("[devices] Device {} created from a {} frame", d.getId(), ( protocol != null ) ? protocol : "unknown");
            return d;
        } else {
            try {
                return deviceCache.getDevice(u.deviceId);
            } catch (ITNotFoundException e) {
                log.error("[devices] incoherent state : device not found for {}:{}/{}", type, key, value);
                return null;
            }
        }
    }

    // ================================================================================================================
    // Metrics
    // ================================================================================================================

    protected static final String METRIC_DEVICES_CREATED = "devices_service_created";
    protected static final String METRIC_UNKNOWN_PROTOCOL = "unknown";

    // Created devices counters, one per protocol, registered with the first creation of the protocol
    protected final ConcurrentHashMap<String, Counter> createdCounters = new ConcurrentHashMap<>();

    /**
     * Get the counter of the created devices for a protocol, registered in Prometheus when it does not exist yet
     * @param protocol - protocol id, null or empty for unknown
     * @return the counter
     */
    public Counter getDevicesCreatedCounter(String protocol) {
        String p = ( protocol != null && !protocol.isEmpty() ) ? protocol : METRIC_UNKNOWN_PROTOCOL;
        return createdCounters.computeIfAbsent(p, k -> Counter.builder(METRIC_DEVICES_CREATED)
                .description("[Devices] Number of devices created from start")
                .tag("protocol", k)
                .register(meterRegistry));
    }

    /**
     * Count one device creation
     * @param protocol - protocol id of the frame at the origin of the creation
     */
    protected void incDevicesCreated(String protocol) {
        getDevicesCreatedCounter(protocol).increment();
    }

    /**
     * Total number of devices created from start, all the protocols
     * @return the number of created devices
     */
    public long getDevicesCreated() {
        long r = 0;
        for ( Counter c : createdCounters.values() ) r += (long) c.count();
        return r;
    }

    // @TODO - manage the broadcast request for user flush and scan for flush trigger on each of the instances

}
