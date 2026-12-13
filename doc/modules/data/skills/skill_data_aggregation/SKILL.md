---
name: skill_data_aggregation
description: A skill to supervise the data aggregations as ROLE_GOD_ADMIN - a compact background indicator (ok / late / failing), a supervision page with the progress of each job type (hourly / daily, per collection), the running jobs, the job history as a timeline and duration chart, and the replay of past periods. Based on IoT Tower Control backend.
license: GPL-3.0
metadata:
  author: "disk91"
  version: "1.0.0"
---

# Data aggregation supervision (god admin)

## Overview

The data module aggregates the non aggregated values of the devices every hour and every day, with one **job type**
per period (`hour`, `day`) and per collection of values (`data_raw_calc`, `data_raw_counter`...): 12 job types. A
**job** aggregates one period (one hour or one day) of one collection. Each job type has a **position** (start of the
last aggregated period) and an **expected position** (last period ready to be aggregated): the difference is the
**delay**. The jobs, their duration, their result and the replays are traced in a history.

A local hour is aggregated about **12h15 after its end** (timezones of the devices, configurable): this is normal and
not a delay. The delay is only reported when the position is behind the expected position by more than the
tolerance (1 hour by default).

Three APIs are offered, **reserved to the god admin** (`ROLE_GOD_ADMIN`, complete login, API key sessions refused):

| Method | Path | Usage |
|---|---|---|
| GET | `/data/1.0/aggregation/status` | Overall state (ok flag) and detail per job type |
| GET | `/data/1.0/aggregation/jobs` | History of the jobs, most recent first, with filters |
| PUT | `/data/1.0/aggregation/replay` | Aggregate again a job type from a period |

This skill builds:

1. a **background indicator** in the application header (god admin only), green / orange / red;
2. an **Aggregations** page of the administration: summary, job types table, running jobs, history (timeline,
   durations, failures), replay dialog.

The aggregated values themselves are displayed by the device data view (`skill_device_data`,
`GET /data/1.0/device/{id}/values`), see "Related endpoints".

Data structures, the API client, the composable and helper functions are given in
[assets/data_aggregation.md](assets/data_aggregation.md). All translation keys are given in [assets/i18n.md](assets/i18n.md).

## When to use this skill

When you need to show to the platform administrator whether the aggregations are working (a small indicator always
visible), to investigate a delay or a failure (which job type, which period, which error, which instance), to view the
activity of the aggregations (jobs per hour, durations) or to aggregate past periods again (after a fix of an
aggregation method, a late import of data, a change of the device family data structure).

## How to use this skill

Examples are written in TypeScript for Nuxt 4 / Nuxt UI but can be adapted to any framework and chart library.
Every API returns an error with the `ActionResult` structure `{ "status": "...", "message": "<i18n slug>" }`; the
`message` is always an i18n key of [assets/i18n.md](assets/i18n.md) and must be displayed translated.

### Integration checklist (read first)

- **God admin only.** Show the indicator, the menu entry and the page only when the profile of the connected user
  (`GET /users/1.0/profile/basic`, `roles`) contains `ROLE_GOD_ADMIN`. Never call these APIs for another user: they
  return `403` and the backend logs the attempt. The backend checks the role again on each call (the role read from
  the user account, not from the session token): a role removed during the session gives `403
  data-aggr-god-admin-only`; then hide the indicator and leave the page, without retrying.
- **Never with an API key**: the APIs refuse API key sessions (`ROLE_LOGIN_API`). Do not offer them in the API key
  role selection either.
- **Never compute the state in the front-end**: display `ok` / `state` of the status as returned. The thresholds
  (tolerance, retry delay, readiness delay) are in the backend configuration.
- **Background polling**: the indicator calls the status **every 60 s at most**, only while the tab is visible
  (`document.visibilityState`), and stops on `403`. The status is light (12 positions + one history aggregation) but
  it is a platform wide query: never poll faster, never per component; share one poller (`useAggregationStatus()`).
- **All the times are UTC ms since epoch**. `positionMs`, `expectedMs`, `periodStartMs`, `periodEndMs` are periods of
  the **aggregation time** (device local time written as UTC): display them **as UTC** with the label
  `aggr-ui-local-time` ("device local time"), never converted to the browser timezone. `startedMs`, `endedMs`,
  `lastSuccessMs`, `lastFailureMs`, `nowMs` are real times: display them in the user timezone.
- A job type with `aggregator: false` has no aggregation method yet: show it greyed (`idle`), it is not an error.
- `lagPeriods` is the number of periods still to aggregate: show "x hours behind" / "x days behind", not a raw ms.
- The **replay** removes and recomputes data: always ask for a confirmation showing the job type, the first period
  and the number of periods to aggregate again (`(positionMs - fromPeriod) / period + 1`). Hourly replay also replays
  the days containing these hours (say so in the confirmation).
- Errors of a job (`lastError`, `error`) are i18n slugs (`data-aggr-*`) or, for an unexpected failure, a Java
  exception class name: translate when the key exists, otherwise display it as is in a monospace font.

## Background indicator

Placed in the application header (or the admin menu), visible to the god admin only:

| `state` | Color | Icon | Label |
|---|---|---|---|
| `ok` | green | check | `aggr-ui-state-ok` |
| `idle` | grey | pause | `aggr-ui-state-idle` |
| `late` | orange | clock | `aggr-ui-state-late` + max delay (`maxLagMs`) |
| `failing` | red | alert | `aggr-ui-state-failing` |
| `disabled` | grey | power off | `aggr-ui-state-disabled` |
| (load error) | grey | question | `aggr-ui-state-unknown` |

- A small dot / badge is enough; tooltip: state, number of running jobs, max delay, time of the last check.
- When `running > 0`, add a discreet activity animation (spinner on the dot).
- Click: opens the Aggregations page.
- Optionally notify (toast, once) when the state changes from `ok` to `late` or `failing`.

## Aggregations page

### Summary (top)

- Large state badge (same colors), `aggr-ui-target` (`target`), readiness delay (`readyDelayMs`, "hours aggregated
  12h15 after their end"), max delay, number of running jobs, last refresh time and a refresh button.
- Auto refresh every 30 s while the page is visible (the page replaces the background poller meanwhile).

### Job types table

One row per job type (`types`), grouped by period (hourly first, daily), sortable:

| Column | Source |
|---|---|
| Collection | `collection`, with the translated label `aggr-ui-collection-<suffix>` |
| State | `state` badge (`ok`, `late`, `failing`, `waiting`, `idle`) |
| Position | `positionMs` (aggregation time, UTC), `aggr-ui-no-position` when null |
| Expected | `expectedMs` |
| Delay | `lagPeriods` periods, orange when `late` |
| Running | `running` (spinner when > 0) |
| Last success / failure | `lastSuccessMs` / `lastFailureMs` (relative time), `lastError` in the tooltip |
| Jobs | `successCount` / `failureCount`, `avgDurationMs` |
| Instance | `instanceId` (short) |
| Actions | Replay (when `positionMs` is not null), History (opens the history filtered on the job type) |

### Running jobs

List of `runningJobs` (all the instances): job type, period, replay flag, start time and elapsed time (computed with
`nowMs` of the status to avoid the clock difference of the browser). Empty: `aggr-ui-no-running`.

### History

- Filters: period, collection, status, start range (default last 24 h), limit (100, up to 1000).
- **Timeline / Gantt** (optional): one line per job type, one bar per job from `startedMs` to `endedMs`, colored by
  status, replays hatched.
- **Duration chart**: `durationMs` per job over time (scatter or bars), one series per collection, failed jobs in red.
- **Table**: start, job type, period (`periodStartMs` → `periodEndMs`, aggregation time), status, replay, duration,
  values (`items`), instance, error. Most recent first; "load more" with a smaller `to` (the start of the oldest
  displayed job - 1).

### Replay dialog

- Fields: period (from the row), collection (from the row), first period to aggregate again: a date-time picker in
  **UTC / device local time**, rounded down to the period (hour or day), at or before the position (`positionMs`).
- Confirmation text `aggr-ui-replay-confirm` with the number of periods, and `aggr-ui-replay-days-too` for hourly
  replays.
- On success (`200`, the new status of the job type is returned): update the row, toast `aggr-ui-replay-done`.
- Errors: `400 data-aggr-replay-not-past` (date after the position), `404 data-aggr-replay-no-position` (job type not
  started), `400` invalid period / collection / date.

### Empty and error states

- Loading: skeletons. Error: translated message and a retry button. `403`: `aggr-ui-forbidden` and no retry.
- `state: disabled`: banner `aggr-ui-disabled-help` (aggregations disabled on the backend or target unavailable).
- No aggregator at all (`idle`): banner `aggr-ui-idle-help`.

## API endpoints

### GET `/data/1.0/aggregation/status`

Responses: `200` status, `403` (`data-aggr-god-admin-only`, or not god admin / API key session).

```json
{
  "ok": false,
  "state": "late",
  "nowMs": 1797163200000,
  "target": "mongo",
  "readyDelayMs": 44100000,
  "maxLagMs": 10800000,
  "running": 1,
  "runningJobs": [
    {
      "id": "6b2c1f0e8a1d4c3b2a190807", "period": "hour", "collection": "data_raw_calc",
      "periodStartMs": 1797105600000, "periodEndMs": 1797109200000, "status": "running", "replay": false,
      "instanceId": "itc-01", "startedMs": 1797163190000, "endedMs": 0, "durationMs": 0, "items": 0, "error": null
    }
  ],
  "types": [
    {
      "period": "hour", "collection": "data_raw_calc", "state": "late", "aggregator": true, "parallelizable": true,
      "positionMs": 1797102000000, "expectedMs": 1797112800000, "lagMs": 10800000, "lagPeriods": 3, "late": true,
      "running": 1, "lastStatus": "success", "lastError": null, "lastSuccessMs": 1797163100000,
      "lastFailureMs": 1797150000000, "successCount": 712, "failureCount": 2, "avgDurationMs": 850,
      "instanceId": "itc-01"
    },
    {
      "period": "day", "collection": "data_raw_none", "state": "idle", "aggregator": false, "parallelizable": false,
      "positionMs": null, "expectedMs": 1797033600000, "lagMs": 0, "lagPeriods": 0, "late": false, "running": 0,
      "lastStatus": null, "lastError": null, "lastSuccessMs": null, "lastFailureMs": null, "successCount": 0,
      "failureCount": 0, "avgDurationMs": null, "instanceId": null
    }
  ]
}
```

### GET `/data/1.0/aggregation/jobs`

Query parameters, all optional: `period` (`hour`, `day`), `collection` (`data_raw_calc`...), `status` (`running`,
`success`, `failed`, `aborted`), `from` / `to` (job start, ms), `limit` (default 100, 1 to 1000).

Responses: `200` list (empty when no job), `400` (`data-aggr-period-invalid`, `data-aggr-collection-invalid`,
`data-aggr-status-invalid`, `data-aggr-range-invalid`, `data-aggr-limit-invalid`), `403`.

`GET /data/1.0/aggregation/jobs?collection=data_raw_counter&status=failed&limit=20`

```json
[
  {
    "id": "6b2c0e9d7f1a4b3c2d1e0f98", "period": "hour", "collection": "data_raw_counter",
    "periodStartMs": 1797098400000, "periodEndMs": 1797102000000, "status": "failed", "replay": false,
    "instanceId": "itc-02", "startedMs": 1797150000000, "endedMs": 1797150002300, "durationMs": 2300,
    "items": 0, "error": "data-aggr-target-store-failed"
  }
]
```

### PUT `/data/1.0/aggregation/replay`

Body (`DataAggregationReplayBody`): `period` (`hour` / `day`), `collection`, `fromMs` (any time of the first period
to aggregate again, aggregation time; rounded down to the period by the backend).

Responses: `200` new status of the job type (same structure as an element of `types`), `400`
(`data-aggr-period-invalid`, `data-aggr-collection-invalid`, `data-aggr-replay-from-invalid`,
`data-aggr-replay-not-past`), `403`, `404` (`data-aggr-replay-no-position`). The replay is audited
(`aggregation_replay`) with the login of the requester.

```json
{ "period": "hour", "collection": "data_raw_calc", "fromMs": 1797026400000 }
```

## Related endpoints

| Method | Path | Usage | Skill |
|---|---|---|---|
| GET | `/users/1.0/profile/basic` | Roles of the connected user (`ROLE_GOD_ADMIN` to show the indicator) | `skill_user_login` |
| GET | `/data/1.0/device/{id}/values` | Values of a device; `resolution: hour / day` returns `available: false` until the aggregated values can be queried | `skill_device_data` |
| GET | `/audit/1.0/logs/search` | Audit entries `aggregation_success`, `aggregation_failure`, `aggregation_replay` (module `data`), search `aggregation_` | `skill_audit_list` |

The Prometheus metrics (`data_aggr_*`, see `doc/modules/data/aggregation.md`) are for the monitoring stack
(Grafana, alerts): the front-end uses the status API, not Prometheus.

## i18n

UI labels `aggr-ui-*` and the API error messages are given in [assets/i18n.md](assets/i18n.md).

## Acceptance checklist

- A user without `ROLE_GOD_ADMIN` sees neither the indicator nor the menu entry, and no aggregation API is called.
- The god admin sees the indicator, refreshed every 60 s while the tab is visible, with the right color per state.
- A `403` stops the polling and hides the indicator.
- The page shows all the job types with position, expected position, delay, running jobs and last results; job types
  without aggregator are greyed.
- Aggregation periods are displayed in UTC labelled "device local time"; real times in the user timezone.
- The history can be filtered, shows durations and failures with their translated error, and loads older jobs.
- The replay asks for a confirmation with the number of periods, refuses a date after the position (translated
  error) and updates the row on success.
