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

import java.util.List;
import java.util.Set;

/**
 * Device search filter, built by the service after the rights verification
 * @param allAccess - no group restriction (god admin)
 * @param groups - groups the devices must belong to (one of), sub-groups already expanded
 * @param name - part of the name, case insensitive, null to ignore
 * @param anyId - exact value of one of the device identifiers, null to ignore
 * @param attributeKey - attribute key, null to ignore
 * @param attributeValue - attribute value (clear values only), null to match the key only
 * @param states - device states (one of), any state including the hidden ones; empty for the default states
 * @param tags - tags (all), empty to ignore
 * @param allStates - when no state is given: true for all the states, false to exclude the states hidden by default
 *                  (DeviceState.HIDDEN_BY_DEFAULT: lost, trashed, deleted)
 */
public record DeviceFilter(
        boolean allAccess,
        Set<String> groups,
        String name,
        String anyId,
        String attributeKey,
        String attributeValue,
        List<DeviceState> states,
        List<String> tags,
        boolean allStates
) {}
