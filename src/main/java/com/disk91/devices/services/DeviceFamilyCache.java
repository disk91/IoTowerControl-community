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
package com.disk91.devices.services;

import com.disk91.common.config.CommonConfig;
import com.disk91.common.config.ModuleCatalog;
import com.disk91.common.tools.Now;
import com.disk91.common.tools.ObjectCache;
import com.disk91.common.tools.exceptions.ITNotFoundException;
import com.disk91.common.tools.exceptions.ITOverQuotaException;
import com.disk91.devices.config.DevicesConfig;
import com.disk91.devices.mdb.entities.DeviceFamily;
import com.disk91.devices.mdb.repositories.DeviceFamilyRepository;
import com.disk91.integration.api.interfaces.IntegrationQuery;
import com.disk91.integration.services.IntegrationService;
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
import java.util.List;

import static com.disk91.devices.integration.DeviceActions.DEVICES_ACTION_FLUSH_CACHE_FAMILY;

@Service
public class DeviceFamilyCache {

    private final Logger log = LoggerFactory.getLogger(this.getClass());

    @Autowired
    protected DevicesConfig devicesConfig;

    @Autowired
    protected CommonConfig commonConfig;

    @Autowired
    protected DeviceFamilyRepository deviceFamilyRepository;

    @Autowired
    protected IntegrationService integrationService;

    @Autowired
    protected MeterRegistry meterRegistry;

    // ================================================================================================================
    // DEVICE FAMILY CACHE SERVICE
    // ================================================================================================================

    // In-memory cache keyed by DeviceFamily id
    private ObjectCache<String, DeviceFamily> familyCache;

    protected boolean serviceEnable = false;

    /**
     * Initialize the device family cache at application startup and register Prometheus gauges.
     */
    @PostConstruct
    private void initDeviceFamilyCache() {
        log.info("[devices] initDeviceFamilyCache");
        if ( devicesConfig.getDevicesFamilyCacheMaxSize() > 0 ) {
            this.familyCache = new ObjectCache<>(
                    "DeviceFamilyCache",
                    devicesConfig.getDevicesFamilyCacheMaxSize(),
                    devicesConfig.getDevicesFamilyCacheExpiration() * 1000L
            ) {
                @Override
                synchronized public void onCacheRemoval(String key, DeviceFamily obj, boolean batch, boolean last) {
                    // Read-only cache: no write-back on eviction
                }

                @Override
                public void bulkCacheUpdate(List<DeviceFamily> objects) {
                    // Read-only cache: no bulk update needed
                }
            };

            Gauge.builder("devices_family_cache_sum_time", this.familyCache.getTotalCacheTime())
                    .description("[Devices] total time family cache execution")
                    .register(meterRegistry);
            Gauge.builder("devices_family_cache_sum", this.familyCache.getTotalCacheTry())
                    .description("[Devices] total family cache try")
                    .register(meterRegistry);
            Gauge.builder("devices_family_cache_miss", this.familyCache.getCacheMissStat())
                    .description("[Devices] total family cache miss")
                    .register(meterRegistry);
        }
        this.serviceEnable = true;
    }

    /**
     * Gracefully stop the cache at application shutdown.
     */
    @PreDestroy
    public void destroy() {
        log.info("[devices] DeviceFamilyCache stopping");
        this.serviceEnable = false;
        if ( devicesConfig.getDevicesFamilyCacheMaxSize() > 0 ) {
            familyCache.deleteCache();
        }
        log.info("[devices] DeviceFamilyCache stopped");
    }

    /**
     * Periodically log cache statistics according to the configured period.
     * Skips logging when period >= 24h or cache is disabled.
     */
    @Scheduled(fixedRateString = "${devices.family.cache.log.period:PT24H}", initialDelay = 3600_000)
    protected void deviceFamilyCacheStatus() {
        try {
            Duration duration = Duration.parse(devicesConfig.getDevicesFamilyCacheLogPeriod());
            if (duration.toMillis() >= Now.ONE_FULL_DAY) return;
        } catch (Exception ignored) {}
        if ( !this.serviceEnable || devicesConfig.getDevicesFamilyCacheMaxSize() == 0 ) return;
        this.familyCache.log();
    }

    // ================================================================================================================
    // Cache access
    // ================================================================================================================

    /**
     * Retrieve a DeviceFamily by its id, using the cache when enabled.
     * Always returns a clone to prevent callers from mutating the cached instance.
     * @param id - DeviceFamily id
     * @return a clone of the matching DeviceFamily
     * @throws ITNotFoundException when no family with that id exists
     */
    public DeviceFamily getFamily(String id) throws ITNotFoundException {
        if ( id == null || id.isEmpty() ) throw new ITNotFoundException("dev-family-not-found");
        if ( !this.serviceEnable || devicesConfig.getDevicesFamilyCacheMaxSize() == 0 ) {
            DeviceFamily f = deviceFamilyRepository.findOneDeviceFamilyById(id);
            if ( f == null ) throw new ITNotFoundException("dev-family-not-found");
            return f.clone();
        }

        DeviceFamily f = this.familyCache.get(id);
        if ( f == null ) {
            // Cache miss: load from database and populate cache
            f = deviceFamilyRepository.findOneDeviceFamilyById(id);
            if ( f == null ) throw new ITNotFoundException("dev-family-not-found");
            this.familyCache.put(f, f.getId());
        }
        return f.clone();
    }

    /**
     * Evict a family from the local cache only (used when receiving a flush broadcast from another instance)
     * @param id - DeviceFamily id
     */
    public void flushFamilyLocal(String id) {
        if ( this.serviceEnable && devicesConfig.getDevicesFamilyCacheMaxSize() > 0 ) {
            this.familyCache.remove(id, false);
            log.debug("[devices] Cache flushed for family {}", id);
        }
    }

    /**
     * Evict a family from the local cache and broadcast the flush to the other instances
     * @param id - DeviceFamily id
     */
    public void flushFamily(String id) {
        this.flushFamilyLocal(id);
        IntegrationQuery iq = new IntegrationQuery(ModuleCatalog.Modules.DEVICES, commonConfig.getInstanceId());
        iq.setServiceNameDest(ModuleCatalog.Modules.DEVICES);
        iq.setType(IntegrationQuery.QueryType.TYPE_BROADCAST);
        iq.setAction(DEVICES_ACTION_FLUSH_CACHE_FAMILY.ordinal());
        iq.setQuery(id);
        iq.setRoute(IntegrationQuery.getRoutefromRouteString(devicesConfig.getDevicesIntracomMedium()));
        try {
            integrationService.processQuery(iq);
        } catch (ITOverQuotaException x) {
            log.warn("[devices] Failed to broadcast family {} cache flush: {}", id, x.getMessage());
        }
    }

    /**
     * Persist a DeviceFamily and evict the stale entry from the caches.
     * Raises OptimisticLockingFailureException when the family has been modified concurrently.
     * @param family - DeviceFamily to persist
     * @return the persisted DeviceFamily
     */
    public DeviceFamily saveFamily(DeviceFamily family) {
        DeviceFamily f = deviceFamilyRepository.save(family);
        this.flushFamily(f.getId());
        return f;
    }

    /**
     * Delete a DeviceFamily and evict it from the caches.
     * Raises OptimisticLockingFailureException when the family has been modified concurrently.
     * @param family - DeviceFamily to delete
     */
    public void deleteFamily(DeviceFamily family) {
        deviceFamilyRepository.delete(family);
        this.flushFamily(family.getId());
    }

}
