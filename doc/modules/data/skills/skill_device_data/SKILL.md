---
name: skill_device_data
description: A skill to display the data of a device decoded from its frames (temperature, humidity, counters, states, texts, positions...) over a period, from the last hour to several years, as time charts for the numeric fields and as tables / timelines / tracks for the boolean, string, array and position fields. Short periods return the received values, long periods the hourly or daily aggregates (average with min / max, sums, counts, increases, value segments, tracks). Optional grouping of the values by timestamp. Based on IoT Tower Control backend.
license: GPL-3.0
metadata:
  author: "disk91"
  version: "1.1.0"
---

# Device data

## Overview

Each frame received from a device carries a decoded payload. The data module extracts from it the fields described in
the **data structure of the device family** (name, type, unit, array, aggregation, see `skill_device_family_management`)
and stores one value per field per frame, with its timestamp.

One API returns the values of fields of a device over a period. The front-end does not know how the data are stored or
aggregated: it asks for a period, the backend chooses the **resolution**:

- up to 72 hours (configurable): the raw values, one per received frame (`resolution: "raw"`);
- up to 31 days (configurable): the **hourly** aggregates, one point per local hour of the device (`"hour"`);
- above: the **daily** aggregates, one point per local day of the device (`"day"`), up to years of history.

A coarser resolution can be requested (`resolution=hour` or `day`: a week in days), never a finer one.

The response describes each requested field (type, unit, array, **aggregation**) and suggests its display: `chart`
for a numeric non array field, `list` for boolean, string and array fields. Every value comes with its timestamp. In
the aggregated resolutions the value of a point depends on the **aggregation of the field** (device family): the
average with the min / max of the period, a sum, a count, an increase, the segments of the same value of a state, the
track of a position... (table below). The hours / days are the local ones of the device (`timezone` of the response);
the most recent periods (the last ~48 hours) are computed on the fly and may still change (`provisionalFromMs`).

This skill builds a **Data** view of the device detail (a tab of the device page, see `skill_device_management`):
period selector, field selector, time charts and value tables.

Data structures, the API client, the composable and helper functions are given in
[assets/device_data.md](assets/device_data.md). All translation keys are given in [assets/i18n.md](assets/i18n.md).

## When to use this skill

When you need to show the measures of a device (history chart of a temperature, a counter, a battery voltage...),
the states it reported (door open / closed, alarm) or its text values, over the last hours or a chosen period.

## How to use this skill

Examples are written in TypeScript for Nuxt 4 / Nuxt UI but can be adapted to any framework and chart library
(ECharts, ApexCharts, Chart.js...). Every API returns an error with the `ActionResult` structure
`{ "status": "...", "message": "<i18n slug>" }`; the `message` is always an i18n key of [assets/i18n.md](assets/i18n.md)
and must be displayed translated.

### Integration checklist (read first)

- Never compute the rights in the front-end: the backend decides. Reading the data requires the **device read** role on
  the device (global device read role, device read role on a group of the device, or owner of one of its groups).
  Show the tab to the users who can open the device page and rely on the `403 dev-device-forbidden` error, displayed as
  "no access to the data of this device".
- **Never hard-code the fields**: they come from the device family. Call the API without `names` to get the description
  of all the fields (with their values), or use the family data structure; then ask only for the displayed fields
  (`names`) when the user changes the selection.
- The front-end does not compute any aggregation: it gives the period (and optionally a coarser `resolution`), and
  draws the points returned according to `resolution` and to the `aggregation` of each field (see "Aggregated
  values"). Label the chart with the resolution (`data-ui-resolution-raw` / `-hour` / `-day`).
- Each field gives the `resolution` of its values. A field never aggregated (aggregation `none`) in an hourly / daily
  response has `resolution: "raw"`: its **received values over the last 72 hours of the period only**, nothing before,
  and `fromMs` = start of these values (absent when they cover the whole period). Draw them as raw values (line or
  list, `withGaps()`), on the same time axis, with the part before `fromMs` marked "no data kept" and the message
  `data-ui-field-raw-only`; never an interpolation, never a 0 before `fromMs`.
- `provisionalFromMs` (aggregated resolutions, not null): the points from this time are computed on the fly from the
  received values and may still change with late frames. Shade this part of the time axis and show the legend
  `data-ui-provisional`. `partial: true`: some older periods are not aggregated yet (aggregation late): show the
  warning `data-ui-partial`, missing periods are gaps.
- All the times are **UTC ms since epoch** (`t`, `to`, `fromMs`, `toMs`): display them in the user timezone, with the
  date when the period covers more than one day. Exception: a **daily** point is a local day of the device, label it
  with its date in the device `timezone` (`formatPeriod()`), not in the user timezone (a day of a device in Paris
  starts at 22:00 or 23:00 UTC).
- `display: "chart"` (integer / double, not an array): draw a **time chart** (x = time, y = value), one series per
  field. Put the fields of the **same unit** on the same chart (shared y axis), one chart per unit; label the axis with
  the unit. Raw points are the received values: draw a line with markers, no smoothing, and a **gap** when two values
  are separated by much more than the usual interval (`withGaps()`), never an interpolation over hours without data.
  Aggregated points: one per period with data, a **gap** for each missing period (`periodGaps()`), never a 0.
- `display: "list"`: booleans as a **state timeline** (segments true / false, the last state lasting until `toMs`) or
  a table; strings as a table (time, value); arrays as a table with the values joined, or a small chart per value
  when the array is numeric and short. Encrypted fields are returned in clear: never store them in the browser
  storage nor in the logs.
- `grouped=true` returns `rows` sharing a timestamp (`{ t, v: { name: value } }`): use it for a **table** of all the
  values of a frame, or a multi-series chart library expecting aligned x values; a field without value at a timestamp
  is absent from the row (show an empty cell / gap, never 0). With `grouped=false`, use `fields[].points`.
- HTTP **206** (`truncated: true`): only the oldest values of the period have been returned (limit 20000 by default,
  all the fields together). Display the data with a warning `data-ui-truncated` and suggest a shorter period, less
  fields or the daily resolution.
- The data are not real time: reload when the period / fields change, on the refresh button, and optionally every
  60 s while the tab is visible and the period ends now. Never poll faster.
- `from` and `to` are both **included**; `to` must be after `from` (`data-query-period-invalid` otherwise). For a
  "last N hours" period, send `from = now - N h` and no `to` (the backend uses now). Only offer the resolutions
  allowed for the period (`allowedResolutions()`): a finer one returns `400 data-query-resolution-too-fine`.
- A device without family (or a family without data structure) returns no field: show `data-ui-no-field` with a link
  to the device configuration (family selection).

## Aggregated values (resolution hour / day)

Draw each field according to its `aggregation` (`chartKind()` in the asset). `n` is the number of values received in
the period: show it in the tooltip. `approx: true`: prefix the value with "≈" / "≥" (`data-ui-approx`).

| Field aggregation | Point | Display |
|---|---|---|
| `avg_min_max` | `v` average, `min`, `max`, `n` | line of the averages with a **band** min / max (`bandSeries()`) |
| `sum`, `count`, `increase`, `counter` | `v` total of the period (sum, number of values, increase), `n` | **bars**, one per period (sum of a quantity over the period: a line between two totals has no meaning) |
| `count_distinct` | `v` number of distinct values, `n`, `approx` | bars |
| `min`, `max`, `first`, `last` (numeric) | `v` value of the period, `n` | line with markers |
| `first`, `last` (boolean, text, array) | `v` value of the period | table / state timeline, one row per period |
| `compact` (value) | one point per **segment** of the same value: `t` first value, `to` last value, `v`, `n`; `approx: true` for the slots of a value changing too often (dominant value of the slot) | **state timeline** (`compactSegments()`): a bar from `t` to `to` per segment, the space between two segments has no data (device silent); numeric values: step line |
| `compact` latitude / longitude | track points (`t` time of the position), lat / lon at the same `t` | **map** with the track (`trackOf()`, grouped query or both fields), the last point marked |
| `compact` accuracy | `v` radius (meters) containing 95 % of the positions of the period, `n` | line, or circle around the track points |
| `none` | received values of the last 72 hours of the period, field `resolution: "raw"`, `fromMs` | raw display (line / list), area before `fromMs` marked, message `data-ui-field-raw-only` |

- Tooltips give the period, not an instant: "10:00 – 11:00" for an hour, the date for a day (`formatPeriod()`),
  with the meaning of the value (`data-ui-agg-<aggregation>`: "Average", "Sum", "Increase"...).
- `seriesStats()` on aggregated points: min / max from the `min` / `max` of the points when present, the average of
  the averages weighted by `n`, the sum of the values for the totals (sum, count, increase, counter).

## Page layout (Data tab)

### Header

- Title `data-ui-title`, subtitle with the period (local dates) and the resolution (`data-ui-resolution-raw`,
  `-hour`, `-day`); with an aggregated resolution, the device timezone when it differs from the user one
  (`data-ui-device-timezone`).
- Period selector: presets `data-ui-period-1h`, `-6h`, `-24h` (default), `-72h` (raw values), `-7d`, `-30d` (hourly),
  `-90d`, `-1y` (daily), and a custom range (date pickers, date-time for the short periods).
- Resolution selector (`data-ui-resolution`): `data-ui-resolution-auto` (default) and the coarser resolutions allowed
  for the period (`allowedResolutions()`), e.g. "Daily values" over 7 days.
- Refresh button (`data-ui-refresh`) and the time of the last load.

### Field selector

- Multi-select of the fields (`fields` of the first load, labels = field name, description as hint, unit as badge),
  grouped by display (`data-ui-group-chart`, `data-ui-group-list`). Default selection: all the chart fields, at most
  6; remember the selection per device family in the local storage (field names only).

### Charts

- One card per unit among the selected chart fields (`chartGroups()`), title = unit label, one series per field with
  the field name in the legend; tooltip with the local date-time (the period for the aggregated values), the value,
  its meaning and the unit. Empty field: `data-ui-no-value`. Aggregated resolutions: the series kind follows the
  field aggregation (line + band, bars...), see "Aggregated values"; bars and lines can share a card when their unit
  is the same, otherwise split the card.
- Position fields (`compact` latitude / longitude): a map card (`data-ui-track`) with the track of the period.
- Optional: min / max / average / last value of each series under the chart (`seriesStats()`), computed on the
  returned values.

### Values

- One card per selected list field: boolean timeline (`booleanSegments()`), string or array table (time, value), the
  most recent first, paginated (50 rows). Aggregated resolutions: `compact` fields as a timeline of their segments
  (`compactSegments()`), the table showing "from – to (n values)"; `first` / `last` fields one row per period.
- A toggle `data-ui-show-table` displays all the selected fields in one table, grouped by timestamp (call with
  `grouped=true`): one row per timestamp, one column per field.

### Empty and error states

- Loading: skeleton of the charts. Error: translated `message` and a retry button. `403`: `data-ui-forbidden`.
- Field `resolution: "raw"` in an aggregated response: `data-ui-field-raw-only` in its card, with the button
  `data-ui-back-raw` (last 72 hours) when it has no value.
- `partial: true`: warning `data-ui-partial` above the charts. `provisionalFromMs`: shaded area + `data-ui-provisional`.
- No value in the period for all the fields: `data-ui-empty-period`.

## API endpoint

| Method | Path | Usage |
|---|---|---|
| GET | `/data/1.0/device/{id}/values` | values of fields of a device over a period |

Query parameters: `names` (comma separated field names, default all the fields of the family, at most 50), `from`
(ms, included, default `to` - 24h), `to` (ms, included, default now), `grouped` (`true` / `false`, default false),
`resolution` (`auto` default, `raw`, `hour`, `day`: coarser than the one of the period only).

Responses: `200` values, `206` values truncated to the oldest ones, `400` (`dev-device-invalid-id`,
`data-query-period-invalid`, `data-query-field-invalid`, `data-query-field-unknown`, `data-query-too-many-fields`,
`data-query-resolution-invalid`, `data-query-resolution-too-fine`), `403` (`dev-device-forbidden`), `404`
(`dev-device-not-found`).

### Example: values of two fields over the last 24 hours

`GET /data/1.0/device/6b1af08b87c5ad6b63dcaff4/values?names=temperature,door`

```json
{
  "deviceId": "6b1af08b87c5ad6b63dcaff4",
  "fromMs": 1796818010000,
  "toMs": 1796904410000,
  "resolution": "raw",
  "available": true,
  "truncated": false,
  "grouped": false,
  "timezone": "Europe/Paris",
  "provisionalFromMs": null,
  "partial": false,
  "fields": [
    {
      "name": "temperature", "description": "Ambient temperature", "type": "double", "unit": "celsius",
      "isArray": false, "display": "chart", "aggregation": "avg_min_max", "resolution": "raw",
      "points": [ { "t": 1796820000000, "v": 21.5 }, { "t": 1796823600000, "v": 22.1 } ]
    },
    {
      "name": "door", "description": "Door state", "type": "boolean", "unit": "none",
      "isArray": false, "display": "list", "aggregation": "compact", "resolution": "raw",
      "points": [ { "t": 1796820000000, "v": false }, { "t": 1796823600000, "v": true } ]
    }
  ],
  "rows": []
}
```

### Example: grouped by timestamp

`GET /data/1.0/device/6b1af08b87c5ad6b63dcaff4/values?names=temperature,humidity&grouped=true`

```json
{
  "deviceId": "6b1af08b87c5ad6b63dcaff4",
  "fromMs": 1796818010000,
  "toMs": 1796904410000,
  "resolution": "raw",
  "available": true,
  "truncated": false,
  "grouped": true,
  "fields": [
    { "name": "temperature", "type": "double", "unit": "celsius", "isArray": false, "display": "chart", "points": [] },
    { "name": "humidity", "type": "integer", "unit": "percent", "isArray": false, "display": "chart", "points": [] }
  ],
  "rows": [
    { "t": 1796820000000, "v": { "temperature": 21.5, "humidity": 45 } },
    { "t": 1796823600000, "v": { "temperature": 22.1 } }
  ]
}
```

### Example: last 7 days (hourly aggregates)

`GET /data/1.0/device/6b1af08b87c5ad6b63dcaff4/values?names=temperature,pulses,door,label&from=1796300000000`

```json
{
  "deviceId": "6b1af08b87c5ad6b63dcaff4", "fromMs": 1796300000000, "toMs": 1796904410000,
  "resolution": "hour", "available": true, "truncated": false, "grouped": false,
  "timezone": "Europe/Paris",
  "provisionalFromMs": 1796731200000,
  "partial": false,
  "fields": [
    { "name": "temperature", "type": "double", "unit": "celsius", "isArray": false, "display": "chart",
      "aggregation": "avg_min_max", "resolution": "hour",
      "points": [ { "t": 1796302800000, "v": 21.2, "min": 20.5, "max": 22.0, "n": 4 },
                  { "t": 1796306400000, "v": 21.9, "min": 21.5, "max": 22.4, "n": 4 } ] },
    { "name": "pulses", "type": "integer", "unit": "count", "isArray": false, "display": "chart",
      "aggregation": "counter", "resolution": "hour",
      "points": [ { "t": 1796302800000, "v": 25, "n": 4 }, { "t": 1796306400000, "v": 8, "n": 4 } ] },
    { "name": "door", "type": "boolean", "unit": "none", "isArray": false, "display": "list",
      "aggregation": "compact", "resolution": "hour",
      "points": [ { "t": 1796302900000, "to": 1796304100000, "v": false, "n": 3 },
                  { "t": 1796304700000, "to": 1796305300000, "v": true, "n": 2 } ] },
    { "name": "label", "type": "string", "unit": "none", "isArray": false, "display": "list",
      "aggregation": "none", "resolution": "raw", "fromMs": 1796645210000,
      "points": [ { "t": 1796890000000, "v": "maintenance" } ] }
  ],
  "rows": []
}
```

The points after `provisionalFromMs` (last ~48 hours) are computed on the fly: shade them. `label` (aggregation
`none`) returns its received values of the last 72 hours of the period only (`fromMs`), nothing before.

### Example: last year (daily aggregates)

`GET /data/1.0/device/6b1af08b87c5ad6b63dcaff4/values?names=temperature&from=1765368410000`

```json
{
  "resolution": "day", "timezone": "Europe/Paris", "provisionalFromMs": 1796680800000, "partial": false,
  "fields": [ { "name": "temperature", "aggregation": "avg_min_max", "display": "chart", "resolution": "day",
                "points": [ { "t": 1765407600000, "v": 8.4, "min": 3.1, "max": 12.0, "n": 96 } ] } ]
}
```

`t` = 1765407600000 is 2025-12-10T23:00Z: the local day December 11 in Paris, label it "Dec 11" with the device
timezone.

## Value rules (to explain in the help)

- One value per field per received frame; its time is the network reception time of the frame.
- A field missing from a frame has no value at this time (gap), it is not 0.
- Values not matching the field type are ignored by the backend; a frame without one of the mandatory fields of the
  family is ignored entirely.
- Integer values are numbers without decimals, double values may have decimals, booleans are `true` / `false`, arrays
  are JSON arrays of the field type.
- Changing the data structure of the family only applies to the frames received afterward; a field removed from the
  family can't be displayed anymore.
- Hourly / daily values summarize the received values of a local hour / day of the device; the values of the last
  ~48 hours are computed on the fly and may change slightly when late frames arrive. A field with the aggregation
  `none` is kept only as received values (short history).

## i18n

UI labels `data-ui-*` and the API error messages are given in [assets/i18n.md](assets/i18n.md). Unit labels come from
the device family skill (`dev-unit-*` keys of the units catalog).

## Acceptance checklist

- The Data tab loads the last 24 hours of all the chart fields of the device family, one chart per unit.
- Changing the period or the fields reloads the data; the selection is kept per device family.
- Values are displayed with their local date-time; gaps are drawn when data are missing, never a 0.
- Boolean fields are shown as a timeline, string and array fields as tables.
- The grouped table shows one row per timestamp, empty cells for missing values.
- A period above 72 hours shows hourly values (daily above 31 days): averages with their min / max band, totals as
  bars, states as segment timelines, positions as a track; daily points labeled with the device local date.
- The provisional part (after `provisionalFromMs`) is shaded; `partial: true` shows its warning.
- A field with the aggregation `none` shows its received values of the last 72 hours of the period, the time before
  `fromMs` marked "no data kept", with the "received values only" message.
- The resolution selector only offers the allowed resolutions; daily values over 7 days work.
- A 206 response shows the data with the truncation warning.
- A user without the device read role gets the translated forbidden message, the page does not break.
- A device without family shows the "no field" message.
