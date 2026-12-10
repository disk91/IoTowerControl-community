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

package com.disk91.devices.mdb.repositories;

import com.disk91.devices.interfaces.DeviceFilter;
import com.disk91.devices.interfaces.DeviceSort;
import com.disk91.devices.mdb.entities.Device;

import java.util.List;

public interface DevicesRepositoryCustom {

    /**
     * A device to display: the master device (instanceOfId target) or the device itself when it is not an instance
     * @param rootId - id of the device to display
     * @param matchedIds - ids of the devices matching the filter collapsed in this entry
     * @param name - name of the device to display
     */
    record DeviceRoot(String rootId, List<String> matchedIds, String name) {}

    /**
     * A page of devices to display
     * @param roots - entries of the page
     * @param total - number of entries, all pages included
     */
    record DeviceRootPage(List<DeviceRoot> roots, long total) {}

    /**
     * Search the devices matching the filter and collapse the instances (devices with an instanceOfId) into their
     * master device, so a master device is listed once even when several of its instances match. The sort applies on
     * the values of the displayed device (the master device for an instance), the devices without value at the end.
     * @param filter - rights and criteria
     * @param order - sort field and direction
     * @param page - page number starting at 0
     * @param size - page size
     * @return the page of entries to display
     */
    DeviceRootPage searchDeviceRoots(DeviceFilter filter, DeviceSort.Order order, int page, int size);

    /**
     * Search the devices matching the filter, sorted by name
     * @param filter - rights and criteria
     * @param page - page number starting at 0
     * @param size - page size
     * @return the devices of the page
     */
    List<Device> searchDevices(DeviceFilter filter, int page, int size);

    /**
     * Count the devices matching the filter
     * @param filter - rights and criteria
     * @return the number of devices, all pages included
     */
    long countDevices(DeviceFilter filter);
}
