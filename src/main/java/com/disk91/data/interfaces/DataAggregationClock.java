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
package com.disk91.data.interfaces;

/**
 * Time computations of the aggregation scheduling. The periods are aligned on the aggregation time (local time of
 * the device written as UTC): the local hour H of all the devices is the same period, its non aggregated values have a
 * real time between H - 14h (UTC+14) and H + 1h + 12h (UTC-12). A period is "ready" when all its values can have been
 * received: its end + the largest timezone shift behind UTC + a margin. The position of a job type is the start of
 * the last aggregated period.
 */
public final class DataAggregationClock {

    public static final long HOUR_MS = DataAggregationPeriod.HOUR.getDurationMs();
    public static final long DAY_MS = DataAggregationPeriod.DAY.getDurationMs();

    // Largest timezone shifts of the aggregation time: real time window of the values of a local period
    public static final long MAX_AHEAD_MS = 14 * HOUR_MS;
    public static final long MAX_BEHIND_MS = 12 * HOUR_MS;

    private DataAggregationClock() {}

    /**
     * Start of the period containing a time
     * @param ms - time (aggregation time)
     * @param period - period
     * @return the period start
     */
    public static long floor(long ms, DataAggregationPeriod period) {
        return Math.floorDiv(ms, period.getDurationMs()) * period.getDurationMs();
    }

    /**
     * Delay after the end of a local period before it can be aggregated
     * @param maxBehindHours - largest timezone shift behind UTC of the devices (hours)
     * @param marginMinutes - additional margin (late frames, asynchronous storage)
     * @return the delay in ms
     */
    public static long readyDelayMs(int maxBehindHours, int marginMinutes) {
        return Math.max(0, maxBehindHours) * HOUR_MS + Math.max(0, marginMinutes) * 60_000L;
    }

    /**
     * True when an hour can be aggregated
     * @param hourStart - start of the hour (aggregation time)
     * @param nowMs - current time
     * @param readyDelayMs - see readyDelayMs
     * @return true when the hour is complete for all the devices
     */
    public static boolean isHourReady(long hourStart, long nowMs, long readyDelayMs) {
        return hourStart + HOUR_MS + readyDelayMs <= nowMs;
    }

    /**
     * True when a day can be aggregated: the daily aggregation relies on the hourly one, all its hours are aggregated
     * @param dayStart - start of the day (aggregation time)
     * @param hourPosition - position of the hourly aggregation of the same collection, negative when unknown
     * @return true when the last hour of the day is aggregated
     */
    public static boolean isDayReady(long dayStart, long hourPosition) {
        return hourPosition >= 0 && hourPosition >= dayStart + DAY_MS - HOUR_MS;
    }

    /**
     * Start of the last hour ready: expected position of the hourly aggregation
     * @param nowMs - current time
     * @param readyDelayMs - see readyDelayMs
     * @return the hour start
     */
    public static long lastReadyHour(long nowMs, long readyDelayMs) {
        return floor(nowMs - readyDelayMs, DataAggregationPeriod.HOUR) - HOUR_MS;
    }

    /**
     * Start of the last day whose hours are all ready: expected position of the daily aggregation
     * @param lastReadyHour - see lastReadyHour
     * @return the day start
     */
    public static long lastReadyDay(long lastReadyHour) {
        return floor(lastReadyHour + HOUR_MS, DataAggregationPeriod.DAY) - DAY_MS;
    }

    /**
     * Expected position of a job type: the last period that can be aggregated now
     * @param period - period
     * @param nowMs - current time
     * @param readyDelayMs - see readyDelayMs
     * @return the start of the last period ready
     */
    public static long expectedPosition(DataAggregationPeriod period, long nowMs, long readyDelayMs) {
        long h = lastReadyHour(nowMs, readyDelayMs);
        return ( period == DataAggregationPeriod.HOUR ) ? h : lastReadyDay(h);
    }

    /**
     * Delay of a job type behind its expected position
     * @param position - start of the last aggregated period
     * @param expected - see expectedPosition
     * @return the delay in ms, 0 when on time
     */
    public static long lagMs(long position, long expected) {
        return Math.max(0, expected - position);
    }

    /**
     * Position given to the hourly aggregation without position (first start): the next hour aggregated is the last
     * one ready, or daysBack days before
     * @param nowMs - current time
     * @param readyDelayMs - see readyDelayMs
     * @param daysBack - number of days aggregated before the last hour ready
     * @return the position
     */
    public static long initialHourPosition(long nowMs, long readyDelayMs, int daysBack) {
        return lastReadyHour(nowMs, readyDelayMs) - Math.max(0, daysBack) * DAY_MS - HOUR_MS;
    }

    /**
     * Position given to the daily aggregation without position: the next day aggregated is the first day completely
     * covered by the hourly aggregation from the given hour
     * @param firstHour - first hour aggregated (or to aggregate) by the hourly aggregation
     * @return the position
     */
    public static long initialDayPosition(long firstHour) {
        long ceil = floor(firstHour + DAY_MS - 1, DataAggregationPeriod.DAY);
        return ceil - DAY_MS;
    }

    /**
     * Real time window of the non aggregated values of a local period: the aggregation time is searched in this
     * window of the time field (time series bucket selection)
     * @param fromMs - start of the period (aggregation time)
     * @return the first real time
     */
    public static long rawFromMs(long fromMs) {
        return fromMs - MAX_AHEAD_MS;
    }

    /**
     * @param toMs - end of the period, excluded (aggregation time)
     * @return the last real time, excluded
     */
    public static long rawToMs(long toMs) {
        return toMs + MAX_BEHIND_MS;
    }
}
