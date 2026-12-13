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
package com.disk91.data.config;

public class ActionCatalog {
    public enum Actions {
        AGGREGATION_SUCCESS,
        AGGREGATION_FAILURE,
        AGGREGATION_REPLAY,
        AGGREGATION_RECALC,

        UNKNOWN
    }

    /**
     * Get the audit name of an action of the data module
     * @param action - action
     * @return the action name written in the audit log
     */
    public static String getActionName(Actions action) {
        switch (action) {
            case AGGREGATION_SUCCESS:
                return "aggregation_success";
            case AGGREGATION_FAILURE:
                return "aggregation_failure";
            case AGGREGATION_REPLAY:
                return "aggregation_replay";
            case AGGREGATION_RECALC:
                return "aggregation_recalc";
            case UNKNOWN:
            default:
                return "unknown";
        }
    }
}
