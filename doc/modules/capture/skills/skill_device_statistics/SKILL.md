---
name: skill_device_statistics
description: A skill to build the statistics and real time view of a device (frames received and lost per hour, radio quality over the last 24 hours with best RSSI / SNR, network stations and noise floor, live table of the frames as they arrive through a Server Sent Events stream). Based on IoT Tower Control backend.
license: GPL-3.0
metadata:
  author: "disk91"
  version: "1.0.0"
---

# Device statistics and real time frames

## Overview

The capture module stores every received frame as a **pivot** object (network metadata, independent of the device
type). Two APIs expose these metadata for one device:

1. **Statistics** of the last hours (24h by default): frames received and lost per hour, radio quality per period
   (10 minutes by default): best RSSI, best SNR, min / average / max number of network stations, theoretical noise
   floor. Computed by the backend, cached and updated at most every 5 minutes.
2. **Real time frames**: a stream (Server Sent Events) sending each frame of the device as soon as it is stored, with
   its reception times, payload size, statuses, frame counter, port, number of stations and the RSSI / SNR of the
   station with the highest SNR.

This skill builds a **Statistics** view of the device detail (a tab of the device page, see
`skill_device_management`): summary cards, 3 charts and the live frame table.

Data structures, the API client, the stream reader and helper functions are given in
[assets/device_statistics.md](assets/device_statistics.md). All translation keys are given in [assets/i18n.md](assets/i18n.md).

## When to use this skill

When you need to show the communication activity and the radio quality of a device, or to follow its frames in real
time (installation, debugging, coverage check).

## How to use this skill

Examples are written in TypeScript for Nuxt 4 / Nuxt UI but can be adapted to any framework. Every API returns an
error with the `ActionResult` structure `{ "status": "...", "message": "<i18n slug>" }`; the `message` is always an
i18n key of [assets/i18n.md](assets/i18n.md) and must be displayed translated.

### Integration checklist (read first)

- Never compute the rights in the front-end: the backend decides (any device role, at least read, on the device). Show
  the tab to every user who can open the device page and rely on the `403` error.
- The statistics are **cached by the backend**: calling the API again before `nextRefreshMs` returns the same values.
  Never poll faster: schedule the next reload at `nextRefreshMs` (+ a few seconds) while the tab is visible, and
  disable the manual refresh button until then.
- The **loss rate** is not returned: compute `framesLost / framesTheoretical` (0 when `framesTheoretical` is 0). The
  same per hour: `lost / (received + lost)`.
- All the times are **UTC ms since epoch**: display them in the user timezone. The periods are aligned on UTC; the
  first hour of `hours` can be partial (start of the window).
- Radio values are `null` when a period has no radio data (no frame, or frames without station): draw a **gap** in
  the line charts, never a 0.
- The stream **can't use `EventSource`** (it can't send the `Authorization` header): use the `openDeviceLive()` reader
  of the assets, based on `fetch`. Always send `Accept: text/event-stream, application/json`: the errors (400, 403,
  404, 429) come as JSON before the stream opens.
- The server **closes the stream** after 30 minutes (`expiresMs` of the `open` event): reconnect automatically while
  the tab is visible. Reconnect also on a network error, with a growing delay; never on 400 / 403 / 404. On 429
  (`capture-live-too-many`, other tabs or pages already open on streams), show the message and retry after 60 s.
- Close the stream (`AbortController`) when the tab is left, the page unmounted or the browser tab hidden for more
  than 1 minute; reopen it when visible again. A user can't have more than 3 open streams.
- When the stream opens, the last 20 frames are sent again: **deduplicate on `id`** (a reconnection resends frames
  already displayed). Keep at most 200 frames in the table.
- The frames are read from the database every 5 s and their storage can be delayed by the asynchronous batches (up to
  1 minute by default): a frame can arrive late and **out of order**. Insert it at its place by `rxTimestampMs`.

## Page layout (Statistics tab)

### Header

Title `capture-stats-ui-title`, sub-title with the period: "Last 24 hours" (`capture-stats-ui-period`, hours =
`(toMs - fromMs)` rounded to the hour), the update time `capture-stats-ui-computed-at` (`computedAtMs`, relative:
"3 min ago") and a refresh button (`capture-stats-ui-refresh`) disabled until `nextRefreshMs` (tooltip
`capture-stats-ui-refresh-wait` with the remaining time). When `truncated` is true show the warning
`capture-stats-ui-truncated`.

### Summary cards

| Card | Value | Detail |
|---|---|---|
| `capture-stats-ui-received` | `framesReceived` | |
| `capture-stats-ui-lost` | `framesLost` | loss rate `capture-stats-ui-loss-rate` in %, 1 decimal, color: < 1 % green, < 5 % orange, else red |
| `capture-stats-ui-best-rssi` | `bestRssi` dBm | colored with `rssiLevel()` |
| `capture-stats-ui-best-snr` | `bestSnr` dB | colored with `snrLevel()` |
| `capture-stats-ui-stations` | `stationsAvg` (1 decimal) | "min `stationsMin` / max `stationsMax`" |
| `capture-stats-ui-noise-floor` | `noiseFloor` dBm | help `capture-stats-ui-noise-floor-help` |

A `null` value shows `-` with the tooltip `capture-stats-ui-no-radio`. When `framesReceived` is 0, replace the cards
and the charts with the empty state `capture-stats-ui-empty`.

### Chart 1: frames per hour

Stacked bars per hour (`hours`): received (`capture-stats-ui-received`) and lost (`capture-stats-ui-lost`, red). X axis:
local hour. Tooltip: received, lost, loss rate.

### Chart 2: radio quality

Lines per period (`radio`), X axis: local time of `startMs`:

- left axis dBm: best RSSI (`capture-stats-ui-best-rssi`) and noise floor (`capture-stats-ui-noise-floor`, dashed);
- right axis dB: best SNR (`capture-stats-ui-best-snr`).

`null` values break the lines (gaps), never 0. Tooltip: the values of the period and its number of frames.

### Chart 3: network stations

Per period: area between `stationsMin` and `stationsMax` and the `stationsAvg` line (`capture-stats-ui-stations`).
Gaps for `null`.

### Live frames

Card `capture-stats-ui-live-title` with a connection badge (`capture-stats-ui-live-<state>`: connecting, live,
reconnecting, paused, closed, error) and a pause / resume button (`capture-stats-ui-live-pause` /
`capture-stats-ui-live-resume`: pausing closes the stream).

Table, the most recent first (by `rxTimestampMs`):

| Column | Value |
|---|---|
| `capture-stats-ui-col-rx-time` | `rxTimestampMs`, local date and time with seconds |
| `capture-stats-ui-col-nwk-time` | `nwkTimestamp` (`-` when 0), tooltip: delay `rxTimestampMs - nwkTimestamp` |
| `capture-stats-ui-col-counter` | `frameCounter` (`-` when null) |
| `capture-stats-ui-col-port` | `framePort` (`-` when null) |
| `capture-stats-ui-col-size` | `payloadSize` bytes (`-` when -1) |
| `capture-stats-ui-col-stations` | `stations` |
| `capture-stats-ui-col-rssi` | `rssi` dBm, colored with `rssiLevel()` |
| `capture-stats-ui-col-snr` | `snr` dB, colored with `snrLevel()` |
| `capture-stats-ui-col-nwk-status` | `nwkStatus` translated `capture-nwk-status-<value>` |
| `capture-stats-ui-col-status` | `status` translated `capture-status-<value>`, badge: success green, partial orange, failure red, rejected grey |

Between two consecutive rows, when `frameGap()` is greater than 0 insert a thin separator
`capture-stats-ui-live-gap` ("2 frames lost"); a counter going down shows `capture-stats-ui-live-reset`. A new frame
is highlighted for 2 seconds. Empty table: `capture-stats-ui-live-empty`.

A new frame does not update the statistics (they are cached): optionally, increment locally a "received since"
counter next to the live title.

## API endpoints

Base path `/capture/1.0/stats/device`. Both require `Authorization: Bearer <jwt>`, a completed login and a device
role on the device.

| Method | Path | Response |
|---|---|---|
| GET | `/capture/1.0/stats/device/{id}` | `DeviceStatsResponse` |
| GET | `/capture/1.0/stats/device/{id}/live` | `text/event-stream`: events `open`, `frame` (`LiveFrame`), `ping` |

Errors: `dev-device-invalid-id` (400), `dev-device-forbidden` (403), `dev-device-not-found` (404),
`capture-live-too-many` (429, stream only).

### Example: statistics

```http
GET /capture/1.0/stats/device/6b1af08b87c5ad6b63dcaff4
Authorization: Bearer {{jwt}}
```

```json
{
  "deviceId": "6b1af08b87c5ad6b63dcaff4",
  "fromMs": 1796818200000, "toMs": 1796904420000,
  "bucketMinutes": 10,
  "computedAtMs": 1796904420000, "nextRefreshMs": 1796904720000,
  "truncated": false,
  "framesReceived": 7, "framesLost": 6, "framesTheoretical": 13,
  "bestRssi": -90, "bestSnr": 9.5,
  "stationsMin": 1, "stationsMax": 3, "stationsAvg": 1.6, "noiseFloor": -103.7,
  "hours": [ { "startMs": 1796817600000, "received": 0, "lost": 0 } ],
  "radio": [ { "startMs": 1796818200000, "frames": 0, "lost": 0, "bestRssi": null, "bestSnr": null,
               "stationsMin": null, "stationsMax": null, "stationsAvg": null, "noiseFloor": null } ]
}
```

`radio` has 144 periods (24h / 10 min) and `hours` 24 or 25 hours, oldest first, empty ones included.

### Example: stream

```http
GET /capture/1.0/stats/device/6b1af08b87c5ad6b63dcaff4/live
Authorization: Bearer {{jwt}}
Accept: text/event-stream, application/json
```

```
event:open
data:{"deviceId":"6b1af08b87c5ad6b63dcaff4","pollMs":5000,"expiresMs":1796906220000}

id:6b1b2c9e87c5ad6b63dcb001
event:frame
data:{"id":"6b1b2c9e87c5ad6b63dcb001","rxTimestampMs":1796904410000,"nwkTimestamp":1796904409800,"payloadSize":12,
      "nwkStatus":"NWK_STATUS_SUCCESS","status":"CAP_STATUS_SUCCESS","frameCounter":22,"framePort":2,
      "stations":1,"rssi":-97,"snr":5.0}

event:ping
data:{"timeMs":1796904445000}
```

## Computation rules (to explain in the help)

- A frame is received when it is stored by the platform, whatever its status.
- Lost frames come from the frame counter: a counter jumping from 1 to 3 means 1 frame lost. A retransmission (same
  counter) is not a loss. A counter going down means it rolled over through zero or was reset (rejoin, reboot), whatever
  the counter size of the network (12, 16, 32 bits...): the frame is the first one of a new sequence, the counters
  before it are not counted as lost, and the ones between the previous value and the counter maximum can't be known.
- Theoretical frames = received + lost.
- Noise floor = RSSI - SNR of the station with the best RSSI, averaged per period: an indication of the radio noise
  around the device, theoretical as it mixes the stations.
- The statistics are updated at most every 5 minutes, the recent frames can need up to one minute to be stored.

Short help texts: `capture-stats-ui-help-lost`, `capture-stats-ui-help-noise`, `capture-stats-ui-help-delay`.

## i18n

All keys are in [assets/i18n.md](assets/i18n.md): UI labels (`capture-stats-ui-*`), statuses (`capture-status-*`,
`capture-nwk-status-*`) and API errors.

## Acceptance checklist

- [ ] The tab loads the statistics once, then reloads at `nextRefreshMs` only while visible; refresh button disabled before.
- [ ] Loss rates computed with `framesTheoretical`, no division by 0.
- [ ] `null` radio values shown as `-` in the cards and as gaps in the charts.
- [ ] Times displayed in the user timezone, hours chart with 24 / 25 bars.
- [ ] Stream read with `fetch` + `Authorization`, `Accept: text/event-stream, application/json`.
- [ ] JSON errors of the stream translated; no reconnection on 400 / 403 / 404; 429 retried after 60 s.
- [ ] Automatic reconnection after the server closes the stream and after a network error (growing delay).
- [ ] Stream closed on tab change, unmount, hidden page; reopened when visible.
- [ ] Frames deduplicated on `id`, inserted by `rxTimestampMs`, 200 rows max, lost frames separator between rows.
- [ ] Empty states for statistics and live table.
