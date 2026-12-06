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

import com.disk91.devices.interfaces.DeviceFamilyFilter;
import com.disk91.devices.mdb.entities.DeviceFamily;

import java.util.List;

/**
 * Dynamic queries on device families: optional criteria combined with the visibility rules.
 */
public interface DeviceFamilyRepositoryCustom {

    /**
     * Search the device families visible with the filter access rights and matching the filter criteria.
     * Result is sorted by name then id.
     * @param filter - access rights and criteria
     * @param page - page number, starting at 0
     * @param size - page size
     * @return the requested page of device families
     */
    List<DeviceFamily> searchFamilies(DeviceFamilyFilter filter, int page, int size);

    /**
     * Count the device families visible with the filter access rights and matching the filter criteria.
     * @param filter - access rights and criteria
     * @return number of matching device families
     */
    long countFamilies(DeviceFamilyFilter filter);

    /**
     * Get the distinct values of a hierarchy level over the visible device families matching the filter criteria.
     * Result is sorted alphabetically.
     * @param level - hierarchy level to list
     * @param filter - access rights and criteria (the criterion of the listed level is ignored)
     * @return distinct, sorted values
     */
    List<String> findDistinctHierarchyValues(DeviceFamilyFilter.HierarchyLevel level, DeviceFamilyFilter filter);


    /**
     * Get the distinct tags of the families matching the filter (visibility rules applied), optionally
     * restricted to the tags starting with a prefix
     * @param filter - access rights and optional hierarchy criteria
     * @param prefix - optional normalized tag prefix, null or empty for all tags
     * @param max - max number of tags returned, 0 for no limit
     * @return sorted distinct tags
     */
    List<String> findDistinctTags(DeviceFamilyFilter filter, String prefix, int max);
}
