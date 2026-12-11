---
name: skill_device_data
description: A skill to display the data of a device decoded from its frames (temperature, humidity, counters, states, texts...) over a period, as time charts for the numeric fields and as tables / timelines for the boolean, string and array fields, with an optional grouping of the values by timestamp for multi-series charts. Based on IoT Tower Control backend.
license: GPL-3.0
metadata:
  author: "disk91"
  version: "1.0.0"
---

# Device data

## Overview

Each frame received from a device carries a decoded payload. The data module extracts from it the fields described in
the **data structure of the device family** (name, type, unit, array, aggregation, see `skill_device_family_management`)
and stores one value per field per frame, with its timestamp.

One API returns the values of fields of a device over a period. The front-end does not know how the data are stored or
aggregated: it asks for a period, the backend chooses the **resolution**:

- up to 72 hours (configurable): the raw values, one per received frame (`resolution: "raw"`);
- above: the aggregated values (hourly, daily). **Not yet available**: the response has the fields but no value and
  `available: false`.

The response describes each requested field (type, unit, array) and suggests its display: `chart` for a numeric non
array field, `list` for boolean, string and array fields. Every value comes with its timestamp.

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
- The front-end does not handle the aggregation: it only gives the period. A period longer than 72 hours returns
  `available: false` and no value for now: show `data-ui-aggregated-unavailable` with a button to come back to the
  last 72 hours, never an empty chart without explanation. Use `resolution` to label the chart ("raw values").
- All the times are **UTC ms since epoch** (`t`, `fromMs`, `toMs`): display them in the user timezone, with the date
  when the period covers more than one day.
- `display: "chart"` (integer / double, not an array): draw a **time chart** (x = time, y = value), one series per
  field. Put the fields of the **same unit** on the same chart (shared y axis), one chart per unit; label the axis with
  the unit. Points are the received values: draw a line with markers, no smoothing, and a **gap** when two values
  are separated by much more than the usual interval (`withGaps()`), never an interpolation over hours without data.
- `display: "list"`: booleans as a **state timeline** (segments true / false, the last state lasting until `toMs`) or
  a table; strings as a table (time, value); arrays as a table with the values joined, or a small chart per value
  when the array is numeric and short. Encrypted fields are returned in clear: never store them in the browser
  storage nor in the logs.
- `grouped=true` returns `rows` sharing a timestamp (`{ t, v: { name: value } }`): use it for a **table** of all the
  values of a frame, or a multi-series chart library expecting aligned x values; a field without value at a timestamp
  is absent from the row (show an empty cell / gap, never 0). With `grouped=false`, use `fields[].points`.
- HTTP **206** (`truncated: true`): only the oldest values of the period have been returned (limit 20000 by default).
  Display the data with a warning `data-ui-truncated` and suggest a shorter period or less fields.
- The data are not real time: reload when the period / fields change, on the refresh button, and optionally every
  60 s while the tab is visible and the period ends now. Never poll faster.
- `from` and `to` are both **included**; `to` must be after `from` (`data-query-period-invalid` otherwise). For a
  "last N hours" period, send `from = now - N h` and no `to` (the backend uses now).
- A device without family (or a family without data structure) returns no field: show `data-ui-no-field` with a link
  to the device configuration (family selection).

## Page layout (Data tab)

### Header

- Title `data-ui-title`, subtitle with the period (local dates) and the resolution (`data-ui-resolution-raw`).
- Period selector: presets `data-ui-period-1h`, `-6h`, `-24h` (default), `-72h`, `-7d`, `-30d`, and a custom range
  (date-time pickers). `-7d` / `-30d` return `available: false` for now (see the checklist): keep them so the page
  works without change once the aggregations exist.
- Refresh button (`data-ui-refresh`) and the time of the last load.

### Field selector

- Multi-select of the fields (`fields` of the first load, labels = field name, description as hint, unit as badge),
  grouped by display (`data-ui-group-chart`, `data-ui-group-list`). Default selection: all the chart fields, at most
  6; remember the selection per device family in the local storage (field names only).

### Charts

- One card per unit among the selected chart fields (`chartGroups()`), title = unit label, one series per field with
  the field name in the legend; tooltip with the local date-time, the value and the unit. Empty field:
  `data-ui-no-value`.
- Optional: min / max / average / last value of each series under the chart (`seriesStats()`), computed on the
  returned values.

### Values

- One card per selected list field: boolean timeline (`booleanSegments()`), string or array table (time, value), the
  most recent first, paginated (50 rows).
- A toggle `data-ui-show-table` displays all the selected fields in one table, grouped by timestamp (call with
  `grouped=true`): one row per timestamp, one column per field.

### Empty and error states

- Loading: skeleton of the charts. Error: translated `message` and a retry button. `403`: `data-ui-forbidden`.
- `available: false`: `data-ui-aggregated-unavailable` with the button `data-ui-back-raw` (last 72 hours).
- No value in the period for all the fields: `data-ui-empty-period`.

## API endpoint

| Method | Path | Usage |
|---|---|---|
| GET | `/data/1.0/device/{id}/values` | values of fields of a device over a period |

Query parameters: `names` (comma separated field names, default all the fields of the family, at most 50), `from`
(ms, included, default `to` - 24h), `to` (ms, included, default now), `grouped` (`true` / `false`, default false).

Responses: `200` values, `206` values truncated to the oldest ones, `400` (`dev-device-invalid-id`,
`data-query-period-invalid`, `data-query-field-invalid`, `data-query-field-unknown`, `data-query-too-many-fields`),
`403` (`dev-device-forbidden`), `404` (`dev-device-not-found`).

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
  "fields": [
    {
      "name": "temperature", "description": "Ambient temperature", "type": "double", "unit": "celsius",
      "isArray": false, "display": "chart",
      "points": [ { "t": 1796820000000, "v": 21.5 }, { "t": 1796823600000, "v": 22.1 } ]
    },
    {
      "name": "door", "description": "Door state", "type": "boolean", "unit": "none",
      "isArray": false, "display": "list",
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

### Example: period above 72 hours (aggregations not yet available)

`GET /data/1.0/device/6b1af08b87c5ad6b63dcaff4/values?names=temperature&from=1796300000000`

```json
{
  "deviceId": "6b1af08b87c5ad6b63dcaff4", "fromMs": 1796300000000, "toMs": 1796904410000,
  "resolution": "hour", "available": false, "truncated": false, "grouped": false,
  "fields": [ { "name": "temperature", "type": "double", "unit": "celsius", "isArray": false, "display": "chart", "points": [] } ],
  "rows": []
}
```

## Value rules (to explain in the help)

- One value per field per received frame; its time is the network reception time of the frame.
- A field missing from a frame has no value at this time (gap), it is not 0.
- Values not matching the field type are ignored by the backend; a frame without one of the mandatory fields of the
  family is ignored entirely.
- Integer values are numbers without decimals, double values may have decimals, booleans are `true` / `false`, arrays
  are JSON arrays of the field type.
- Changing the data structure of the family only applies to the frames received afterward; a field removed from the
  family can't be displayed anymore.

## i18n

UI labels `data-ui-*` and the API error messages are given in [assets/i18n.md](assets/i18n.md). Unit labels come from
the device family skill (`dev-unit-*` keys of the units catalog).

## Acceptance checklist

- The Data tab loads the last 24 hours of all the chart fields of the device family, one chart per unit.
- Changing the period or the fields reloads the data; the selection is kept per device family.
- Values are displayed with their local date-time; gaps are drawn when data are missing, never a 0.
- Boolean fields are shown as a timeline, string and array fields as tables.
- The grouped table shows one row per timestamp, empty cells for missing values.
- A period above 72 hours shows the "aggregated data not yet available" message with a button back to 72 hours.
- A 206 response shows the data with the truncation warning.
- A user without the device read role gets the translated forbidden message, the page does not break.
- A device without family shows the "no field" message.
