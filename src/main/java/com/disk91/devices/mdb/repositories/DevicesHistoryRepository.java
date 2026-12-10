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

package com.disk91.devices.mdb.repositories;

import com.disk91.devices.mdb.entities.Device;
import com.disk91.devices.mdb.entities.DeviceHistory;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.data.mongodb.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface DevicesHistoryRepository extends MongoRepository<DeviceHistory,String> {
        public List<DeviceHistory> findOneDeviceById(String id);

        /**
         * Get the history entries of a device
         * @param devId - device id
         * @return the history entries
         */
        public List<DeviceHistory> findDeviceHistoriesByDevId(String devId);

        /**
         * Get a page of the history entries of a device, only who / when / why are read (the entries are full device
         * snapshots), the order is given by the pageable
         * @param devId - device id
         * @param pageable - page, size and sort
         * @return the entries of the page
         */
        @Query(value = "{ 'devId': ?0 }", fields = "{ 'devId': 1, 'dateMs': 1, 'reason': 1, 'updatedBy': 1 }")
        public List<DeviceHistory> findHistoryEntriesByDevId(String devId, Pageable pageable);

        /**
         * Count the history entries of a device
         * @param devId - device id
         * @return the number of entries
         */
        public long countDeviceHistoriesByDevId(String devId);
}
