## Implementation guide for the aggregation supervision

Nuxt 4 / Nuxt UI, TypeScript. `useApi()` is the application HTTP client (JWT, base URL, `ActionResult` errors) and
`useAuth()` gives the profile of the connected user (`GET /users/1.0/profile/basic`): adapt to your implementation.

## Data structures

```ts
export type AggrPeriod = 'hour' | 'day';
export type AggrJobStatus = 'pending' | 'running' | 'success' | 'failed' | 'aborted';
/** Overall state; a job type can also be 'waiting' (aggregator registered, no position yet) */
export type AggrState = 'ok' | 'late' | 'failing' | 'idle' | 'disabled' | 'waiting';

export const AGGR_COLLECTIONS = [
  'data_raw_none', 'data_raw_calc', 'data_raw_count', 'data_raw_count_distinct', 'data_raw_first_last', 'data_raw_counter',
  'data_raw_compact',
] as const;
export type AggrCollection = typeof AGGR_COLLECTIONS[number];

export const PERIOD_MS: Record<AggrPeriod, number> = { hour: 3_600_000, day: 86_400_000 };

export interface AggrJob {
  id: string;
  period: AggrPeriod;
  collection: AggrCollection;
  periodStartMs: number;   // aggregation time (device local time written as UTC), included
  periodEndMs: number;     // excluded
  status: AggrJobStatus;
  replay: boolean;         // the period had already been aggregated successfully
  recalc: boolean;         // recalculation requested with the API (pending until run)
  instanceId: string;
  startedMs: number;       // real time (request time while pending)
  endedMs: number;         // 0 while pending / running
  durationMs: number;
  items: number;           // aggregated values stored
  error: string | null;    // i18n slug, or a Java exception class name
}

export interface AggrTypeStatus {
  period: AggrPeriod;
  collection: AggrCollection;
  state: AggrState;
  aggregator: boolean;     // an aggregation method exists for this collection
  parallelizable: boolean;
  positionMs: number | null;   // start of the last aggregated period, null when not started
  expectedMs: number;          // start of the last period ready
  lagMs: number;
  lagPeriods: number;          // periods still to aggregate
  late: boolean;
  running: number;
  pending: number;             // recalculations waiting
  lastStatus: AggrJobStatus | null;
  lastError: string | null;
  lastSuccessMs: number | null;
  lastFailureMs: number | null;
  successCount: number;        // over the history (30 days by default)
  failureCount: number;
  avgDurationMs: number | null;
  instanceId: string | null;   // instance handling the job type
}

export interface AggrStatus {
  ok: boolean;             // quick indicator: true for ok and idle
  state: AggrState;
  nowMs: number;           // backend time
  target: string;          // mongo
  readyDelayMs: number;    // delay after the end of a period before it is aggregated
  maxLagMs: number;
  running: number;
  pending: number;         // recalculations waiting, all the job types
  runningJobs: AggrJob[];
  types: AggrTypeStatus[];
}

export interface AggrJobsQuery {
  period?: AggrPeriod;
  collection?: AggrCollection;
  status?: AggrJobStatus;
  from?: number;           // job start, ms
  to?: number;
  limit?: number;          // default 100, max 1000
}

/** Range to recalculate (aggregation time): fromMs included (rounded down), toMs excluded (rounded up) */
export interface AggrRecalcBody {
  period: AggrPeriod;
  collection: AggrCollection;
  fromMs: number;
  toMs: number;
}

export interface AggrRecalcResponse {
  period: AggrPeriod;
  collection: AggrCollection;
  fromMs: number;          // range really queued
  toMs: number;
  periods: number;         // periods queued
  alreadyPending: number;  // periods already waiting
  days: number;            // days queued after the hours
}

export interface AggrReplayBody {
  period: AggrPeriod;
  collection: AggrCollection;
  fromMs: number;          // any time of the first period to aggregate again (aggregation time)
}
```

## API client

```ts
const BASE = '/data/1.0/aggregation';

export function useAggregationApi() {
  const api = useApi();
  return {
    status: () => api.get<AggrStatus>(`${BASE}/status`),
    jobs: (q: AggrJobsQuery = {}) => api.get<AggrJob[]>(`${BASE}/jobs`, { query: { ...q } }),
    replay: (body: AggrReplayBody) => api.put<AggrTypeStatus>(`${BASE}/replay`, body),
    // 202: accepted, run asynchronously
    recalculate: (body: AggrRecalcBody) => api.post<AggrRecalcResponse>(`${BASE}/recalculate`, body),
  };
}
```

## God admin guard

```ts
export function useIsGodAdmin() {
  const { profile } = useAuth();
  // Display condition only: the backend checks the role again on every call
  return computed(() => !!profile.value?.roles?.includes('ROLE_GOD_ADMIN'));
}
```

Add the guard to the route of the page (middleware) and to the indicator component (`v-if`).

## Shared background poller

One instance for the whole application (state in `useState`), started by the indicator, paused while the page is
open (the page refreshes itself every 30 s).

```ts
const POLL_MS = 60_000;

export function useAggregationStatus() {
  const status = useState<AggrStatus | null>('aggr-status', () => null);
  const error = useState<string | null>('aggr-status-error', () => null);
  const forbidden = useState<boolean>('aggr-status-forbidden', () => false);
  const checkedAt = useState<number | null>('aggr-status-checked', () => null);
  const isGodAdmin = useIsGodAdmin();
  const api = useAggregationApi();
  let timer: ReturnType<typeof setInterval> | null = null;

  async function refresh() {
    if (!isGodAdmin.value || forbidden.value) return;
    try {
      status.value = await api.status();
      error.value = null;
    } catch (e: any) {
      if (e?.status === 403) {
        // role removed or session not allowed: stop for good, hide the indicator
        forbidden.value = true;
        stop();
      }
      error.value = e?.data?.message ?? 'aggr-ui-load-error';
    } finally {
      checkedAt.value = Date.now();
    }
  }

  function tick() {
    if (document.visibilityState === 'visible') refresh();
  }

  function start() {
    if (timer || !isGodAdmin.value) return;
    refresh();
    timer = setInterval(tick, POLL_MS);
    document.addEventListener('visibilitychange', tick);
  }

  function stop() {
    if (timer) clearInterval(timer);
    timer = null;
    document.removeEventListener('visibilitychange', tick);
  }

  return { status, error, forbidden, checkedAt, refresh, start, stop };
}
```

## Indicator component

```vue
<script setup lang="ts">
const { t } = useI18n();
const isGodAdmin = useIsGodAdmin();
const { status, error, forbidden, checkedAt, start, stop } = useAggregationStatus();
onMounted(start);
onBeforeUnmount(stop);

const view = computed(() => indicatorView(status.value, !!error.value));
</script>

<template>
  <NuxtLink v-if="isGodAdmin && !forbidden" to="/admin/aggregations">
    <UTooltip :text="indicatorTooltip(t, status, checkedAt)">
      <UBadge :color="view.color" variant="subtle" :icon="view.icon">
        {{ t(view.label, { lag: formatLag(t, status?.maxLagMs ?? 0) }) }}
      </UBadge>
    </UTooltip>
  </NuxtLink>
</template>
```

## Helpers

```ts
export function indicatorView(s: AggrStatus | null, failed: boolean) {
  if (!s || failed) return { color: 'neutral', icon: 'i-lucide-circle-help', label: 'aggr-ui-state-unknown' };
  switch (s.state) {
    case 'ok': return { color: 'success', icon: s.running ? 'i-lucide-loader' : 'i-lucide-check', label: 'aggr-ui-state-ok' };
    case 'late': return { color: 'warning', icon: 'i-lucide-clock', label: 'aggr-ui-state-late-lag' };
    case 'failing': return { color: 'error', icon: 'i-lucide-triangle-alert', label: 'aggr-ui-state-failing' };
    case 'disabled': return { color: 'neutral', icon: 'i-lucide-power-off', label: 'aggr-ui-state-disabled' };
    default: return { color: 'neutral', icon: 'i-lucide-pause', label: 'aggr-ui-state-idle' };
  }
}

/** Delay as "3 h" / "2 d", from ms */
export function formatLag(t: (k: string, p?: any) => string, ms: number): string {
  if (ms >= 86_400_000) return t('aggr-ui-days', { n: Math.round(ms / 86_400_000) });
  if (ms >= 3_600_000) return t('aggr-ui-hours', { n: Math.round(ms / 3_600_000) });
  return t('aggr-ui-minutes', { n: Math.max(0, Math.round(ms / 60_000)) });
}

/** Periods of the aggregation time are displayed as UTC (device local time), never converted */
export function formatAggrTime(ms: number, period: AggrPeriod): string {
  const iso = new Date(ms).toISOString();
  return period === 'day' ? iso.slice(0, 10) : `${iso.slice(0, 10)} ${iso.slice(11, 16)}`;
}

/** Real times (job start / end) in the user timezone */
export function formatRealTime(ms: number | null): string {
  return ms ? new Date(ms).toLocaleString() : '-';
}

/** Elapsed time of a running job, computed with the backend clock */
export function elapsedMs(job: AggrJob, nowMs: number): number {
  return Math.max(0, nowMs - job.startedMs);
}

/** Error of a job: translated when the key exists, raw otherwise (Java exception class name) */
export function formatJobError(t: (k: string) => string, te: (k: string) => boolean, err: string | null): string {
  if (!err) return '';
  return te(err) ? t(err) : err;
}

/** First period to replay from a UTC date-time picker value, rounded down to the period */
export function replayStart(pickedUtcMs: number, period: AggrPeriod): number {
  return Math.floor(pickedUtcMs / PERIOD_MS[period]) * PERIOD_MS[period];
}

/** Number of periods aggregated again by a replay (for the confirmation) */
export function replayCount(type: AggrTypeStatus, fromMs: number): number {
  if (type.positionMs == null) return 0;
  const p = PERIOD_MS[type.period];
  const start = replayStart(fromMs, type.period);
  return start > type.positionMs ? 0 : Math.floor((type.positionMs - start) / p) + 1;
}

/** Range of a recalculation, aligned as the backend does, end limited to the aggregated periods */
export function recalcRange(type: AggrTypeStatus, fromUtcMs: number, toUtcMs: number) {
  const p = PERIOD_MS[type.period];
  const from = Math.floor(fromUtcMs / p) * p;
  let to = Math.ceil(toUtcMs / p) * p;
  if (type.positionMs != null) {
    to = Math.min(to, type.positionMs + p);
    // Sequential job types (counters, first / last): the period after the range is recalculated too
    if (!type.parallelizable && to <= type.positionMs) to += p;
  }
  return { from, to };
}

/** Number of periods of a recalculation (for the confirmation), 0 when nothing is aggregated in the range */
export function recalcCount(type: AggrTypeStatus, fromUtcMs: number, toUtcMs: number): number {
  if (type.positionMs == null || toUtcMs <= fromUtcMs) return 0;
  const { from, to } = recalcRange(type, fromUtcMs, toUtcMs);
  return from > type.positionMs || to <= from ? 0 : (to - from) / PERIOD_MS[type.period];
}

/** Collection label key: data_raw_calc -> aggr-ui-collection-calc */
export function collectionKey(c: string): string {
  return `aggr-ui-collection-${c.replace(/^data_raw_/, '').replace(/_/g, '-')}`;
}

/** Job types sorted for the table: hourly first, then by collection order */
export function sortTypes(types: AggrTypeStatus[]): AggrTypeStatus[] {
  return [...types].sort((a, b) =>
    (a.period === b.period ? 0 : a.period === 'hour' ? -1 : 1)
    || AGGR_COLLECTIONS.indexOf(a.collection) - AGGR_COLLECTIONS.indexOf(b.collection));
}

/** Duration chart series: one series per collection, points (startedMs, durationMs), failed jobs apart */
export function durationSeries(jobs: AggrJob[]) {
  const series: Record<string, { name: string; ok: [number, number][]; failed: [number, number][] }> = {};
  for (const j of jobs) {
    if (j.status === 'running') continue;
    const s = (series[`${j.period}.${j.collection}`] ??= { name: `${j.period} ${j.collection}`, ok: [], failed: [] });
    (j.status === 'success' ? s.ok : s.failed).push([j.startedMs, j.durationMs]);
  }
  return Object.values(series);
}
```

## History paging

The history is sorted by start time, most recent first. To load older jobs, call again with
`to = oldest.startedMs - 1` and the same filters; stop when fewer than `limit` jobs are returned.

```ts
async function loadMore(q: AggrJobsQuery, current: AggrJob[]) {
  const oldest = current[current.length - 1];
  const next = await useAggregationApi().jobs({ ...q, to: oldest ? oldest.startedMs - 1 : q.to });
  return { jobs: [...current, ...next], done: next.length < (q.limit ?? 100) };
}
```

## Replay flow

```ts
async function confirmReplay(type: AggrTypeStatus, pickedUtcMs: number) {
  const { t } = useI18n();
  const fromMs = replayStart(pickedUtcMs, type.period);
  const count = replayCount(type, fromMs);
  if (count === 0) throw new Error('data-aggr-replay-not-past');
  const ok = await confirmDialog({
    title: t('aggr-ui-replay-title'),
    text: t('aggr-ui-replay-confirm', {
      collection: t(collectionKey(type.collection)), from: formatAggrTime(fromMs, type.period), count,
    }) + (type.period === 'hour' ? ' ' + t('aggr-ui-replay-days-too') : ''),
  });
  if (!ok) return null;
  return useAggregationApi().replay({ period: type.period, collection: type.collection, fromMs });
}
```

## Recalculation flow

```ts
async function confirmRecalc(type: AggrTypeStatus, fromUtcMs: number, toUtcMs: number) {
  const { t } = useI18n();
  const count = recalcCount(type, fromUtcMs, toUtcMs);
  if (count === 0) throw new Error('data-aggr-recalc-not-aggregated');
  const { from, to } = recalcRange(type, fromUtcMs, toUtcMs);
  const notes = [
    type.period === 'hour' ? t('aggr-ui-recalc-days-too') : '',
    !type.parallelizable ? t('aggr-ui-recalc-next-too') : '',
  ].filter(Boolean).join(' ');
  const ok = await confirmDialog({
    title: t('aggr-ui-recalc-title'),
    text: t('aggr-ui-recalc-confirm', {
      count, collection: t(collectionKey(type.collection)),
      from: formatAggrTime(from, type.period), to: formatAggrTime(to, type.period),
    }) + (notes ? ' ' + notes : ''),
  });
  if (!ok) return null;
  try {
    const r = await useAggregationApi().recalculate({ period: type.period, collection: type.collection, fromMs: fromUtcMs, toMs: toUtcMs });
    toast(t('aggr-ui-recalc-done', { periods: r.periods, days: r.days })
      + (r.alreadyPending ? ' ' + t('aggr-ui-recalc-already', { n: r.alreadyPending }) : ''));
    await useAggregationStatus().refresh();
    return r;
  } catch (e: any) {
    // 404 data-aggr-raw-expired / data-aggr-raw-not-found: source values not available, nothing queued, no retry
    throw new Error(e?.data?.message ?? 'aggr-ui-load-error');
  }
}
```

Follow the waiting jobs with `useAggregationApi().jobs({ status: 'pending', collection })` or the `pending` counters of
the status: they disappear when done (history `success`, `recalc: true`).

## Errors

| HTTP | `message` | Display |
|---|---|---|
| 400 | `data-aggr-period-invalid`, `data-aggr-collection-invalid`, `data-aggr-status-invalid`, `data-aggr-range-invalid`, `data-aggr-limit-invalid` | Translated, on the filters |
| 400 | `data-aggr-replay-from-invalid`, `data-aggr-replay-not-past` | Translated, in the replay dialog |
| 403 | `data-aggr-god-admin-only` or empty | `aggr-ui-forbidden`, stop polling, hide the indicator |
| 404 | `data-aggr-replay-no-position` | Translated, in the replay dialog |
| 400 | `data-aggr-recalc-range-invalid`, `data-aggr-recalc-too-large`, `data-aggr-recalc-not-aggregated`, `data-aggr-no-aggregator`, `data-aggr-disabled` | Translated, in the recalculation dialog |
| 404 | `data-aggr-raw-expired`, `data-aggr-raw-not-found` | Translated, in the recalculation dialog, no retry |
