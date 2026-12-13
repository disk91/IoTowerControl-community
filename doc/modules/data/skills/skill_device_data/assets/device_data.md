## Implementation guide for the device data feature

Nuxt 4 / Nuxt UI, TypeScript. `useApi()` is the application HTTP client (JWT, base URL, `ActionResult` errors): adapt
to your implementation. It must give access to the HTTP status (206 is a success with truncated data).

## Data structures

```ts
/** Field types and units are the values of the device family data structure */
export type DataFieldType = 'string' | 'integer' | 'double' | 'boolean';
export type DataResolution = 'raw' | 'hour' | 'day';
export type DataDisplay = 'chart' | 'list';
/** Aggregation of the field (device family): meaning of the aggregated values */
export type DataAggregation = 'none' | 'sum' | 'avg_min_max' | 'min' | 'max' | 'count' | 'count_distinct'
  | 'first' | 'last' | 'increase' | 'counter' | 'compact';

/** Value of a field: number (integer / double), boolean, string, or an array of them for an array field */
export type DataValue = number | boolean | string | Array<number | boolean | string>;

/**
 * One value with its timestamp (UTC ms since epoch). Aggregated resolutions: t = real UTC start of the local hour /
 * day of the device, or start of a compact segment, or time of a track position; optional details below
 */
export interface DataPoint {
  t: number;
  v: DataValue;
  to?: number;       // compact segment: time of its last value; slot: end of the slot
  min?: number;      // avg_min_max: lowest value of the period
  max?: number;      // avg_min_max: highest value of the period
  n?: number;        // number of values received in the period / segment
  approx?: boolean;  // lower bound (distinct count) or dominant value of a slot
}

/** Values of several fields sharing a timestamp (grouped query), a field without value is absent */
export interface DataRow {
  t: number;
  v: Record<string, DataValue>;
}

export interface DataField {
  name: string;
  description?: string;
  type: DataFieldType;
  unit: string;          // unit value of the units catalog, 'none' when no unit
  isArray: boolean;
  display: DataDisplay;  // chart: numeric non array field; list: boolean, string, array
  aggregation: DataAggregation;
  resolution: DataResolution; // of its values: the response one, raw for a field never aggregated (aggregation none)
  fromMs?: number | null;      // its values start here (none field: last 72h of the period only), null: whole period
  points: DataPoint[];   // oldest first, empty when grouped
}

export interface DeviceValuesResponse {
  deviceId: string;
  fromMs: number;        // included
  toMs: number;          // included
  resolution: DataResolution;
  available: boolean;    // always true (compatibility)
  truncated: boolean;    // true (HTTP 206): only the oldest values of the period
  grouped: boolean;
  timezone: string;      // device timezone: local hours / days of the aggregated points
  provisionalFromMs: number | null; // aggregated: points from this time computed on the fly, may change
  partial: boolean;      // aggregated: some periods not aggregated yet (aggregation late), gaps
  fields: DataField[];   // order of the device family data structure
  rows: DataRow[];       // grouped only, oldest first
}

export interface DeviceValuesQuery {
  names?: string[];      // default: all the fields of the device family (max 50)
  from?: number;         // ms, default to - 24h
  to?: number;           // ms, default now
  grouped?: boolean;
  resolution?: DataResolution; // coarser than the one of the period only, default automatic
}
```

## API client

```ts
const BASE = '/data/1.0/device';

export function useDeviceDataApi() {
  const api = useApi();
  return {
    values: (id: string, q: DeviceValuesQuery = {}) =>
      api.get<DeviceValuesResponse>(`${BASE}/${encodeURIComponent(id)}/values`, {
        query: {
          names: q.names && q.names.length ? q.names.join(',') : undefined,
          from: q.from,
          to: q.to,
          grouped: q.grouped ? 'true' : undefined,
          resolution: q.resolution,
        },
      }),
  };
}
```

## Periods

```ts
export interface DataPeriod { key: string; label: string; hours: number }

/** Presets: raw values up to 72h, hourly up to 31 days, daily above */
export const DATA_PERIODS: DataPeriod[] = [
  { key: '1h', label: 'data-ui-period-1h', hours: 1 },
  { key: '6h', label: 'data-ui-period-6h', hours: 6 },
  { key: '24h', label: 'data-ui-period-24h', hours: 24 },
  { key: '72h', label: 'data-ui-period-72h', hours: 72 },
  { key: '7d', label: 'data-ui-period-7d', hours: 7 * 24 },
  { key: '30d', label: 'data-ui-period-30d', hours: 30 * 24 },
  { key: '90d', label: 'data-ui-period-90d', hours: 90 * 24 },
  { key: '1y', label: 'data-ui-period-1y', hours: 365 * 24 },
];
export const DEFAULT_PERIOD = '24h';
/** Longest period with raw values (backend default, data.query.raw.max.hours) */
export const RAW_MAX_HOURS = 72;
/** Longest period with hourly values (backend default, data.query.hour.max.days) */
export const HOUR_MAX_DAYS = 31;

/** Resolution the backend chooses for a period */
export function autoResolution(fromMs: number, toMs: number): DataResolution {
  const h = (toMs - fromMs) / 3_600_000;
  return h <= RAW_MAX_HOURS ? 'raw' : h <= HOUR_MAX_DAYS * 24 ? 'hour' : 'day';
}

/** Resolutions that can be requested for a period: the automatic one and the coarser ones */
export function allowedResolutions(fromMs: number, toMs: number): DataResolution[] {
  const all: DataResolution[] = ['raw', 'hour', 'day'];
  return all.slice(all.indexOf(autoResolution(fromMs, toMs)));
}

/** Query bounds of a preset: from only, the backend uses now as end */
export function presetQuery(p: DataPeriod): Pick<DeviceValuesQuery, 'from' | 'to'> {
  return { from: Date.now() - p.hours * 3_600_000 };
}
```

## Composable: device values

```ts
export function useDeviceData(deviceId: Ref<string>) {
  const { values } = useDeviceDataApi();
  const data = ref<DeviceValuesResponse | null>(null);
  const loading = ref(false);
  const error = ref<string | null>(null);        // i18n key
  const loadedAt = ref<number | null>(null);
  const period = ref<DataPeriod>(DATA_PERIODS.find(p => p.key === DEFAULT_PERIOD)!);
  const custom = ref<{ from: number; to: number } | null>(null);
  const names = ref<string[]>([]);               // empty: all the fields
  const grouped = ref(false);
  const resolution = ref<DataResolution | undefined>(undefined); // undefined: automatic
  let timer: ReturnType<typeof setInterval> | null = null;

  async function load() {
    loading.value = true;
    error.value = null;
    try {
      const bounds = custom.value ?? presetQuery(period.value);
      // A resolution no longer allowed for the new period comes back to automatic
      const from = bounds.from!, to = bounds.to ?? Date.now();
      if (resolution.value && !allowedResolutions(from, to).includes(resolution.value)) resolution.value = undefined;
      data.value = await values(deviceId.value, { ...bounds, names: names.value, grouped: grouped.value, resolution: resolution.value });
      loadedAt.value = Date.now();
    } catch (e: any) {
      error.value = e?.data?.message ?? 'data-ui-load-error';
    } finally {
      loading.value = false;
    }
  }

  // Auto reload every 60 s while the page is visible and the period ends now (not real time data)
  function startAutoReload() {
    stopAutoReload();
    timer = setInterval(() => {
      if (document.visibilityState === 'visible' && !custom.value && !loading.value) load();
    }, 60_000);
  }
  function stopAutoReload() {
    if (timer) clearInterval(timer);
    timer = null;
  }

  watch([deviceId, period, custom, names, grouped, resolution], load, { deep: true });
  onMounted(() => { load(); startAutoReload(); });
  onBeforeUnmount(stopAutoReload);

  const chartFields = computed(() => data.value?.fields.filter(f => f.display === 'chart') ?? []);
  const listFields = computed(() => data.value?.fields.filter(f => f.display === 'list') ?? []);

  return { data, loading, error, loadedAt, period, custom, names, grouped, resolution, load, chartFields, listFields };
}
```

Load first without `names` to get all the fields of the family, then set `names` to the user selection (kept in the
local storage per family: `data-fields-<familyId>` = list of names; drop the names no longer in `fields`).

## Helpers

```ts
/** Chart series [time, value] of a numeric field, null values insert a gap */
export function toSeries(f: DataField): Array<[number, number | null]> {
  return f.points.map(p => [p.t, typeof p.v === 'number' ? p.v : null]);
}

/**
 * Insert a null point (gap) between two values separated by more than `factor` times the median interval, so the
 * line is not drawn over a period without data
 */
export function withGaps(series: Array<[number, number | null]>, factor = 3): Array<[number, number | null]> {
  if (series.length < 3) return series;
  const gaps = series.slice(1).map((p, i) => p[0] - series[i][0]).sort((a, b) => a - b);
  const median = gaps[Math.floor(gaps.length / 2)];
  const r: Array<[number, number | null]> = [series[0]];
  for (let i = 1; i < series.length; i++) {
    if (median > 0 && series[i][0] - series[i - 1][0] > factor * median) r.push([series[i - 1][0] + 1, null]);
    r.push(series[i]);
  }
  return r;
}

/** One chart per unit: the numeric fields sharing a unit share the y axis */
export function chartGroups(fields: DataField[]): Array<{ unit: string; fields: DataField[] }> {
  const m = new Map<string, DataField[]>();
  for (const f of fields.filter(x => x.display === 'chart')) {
    m.set(f.unit, [...(m.get(f.unit) ?? []), f]);
  }
  return [...m.entries()].map(([unit, fs]) => ({ unit, fields: fs }));
}

/** Aggregations whose value is a total over the period: bars, summed in the statistics */
export const TOTAL_AGGREGATIONS: DataAggregation[] = ['sum', 'count', 'count_distinct', 'increase', 'counter'];

/**
 * Min / max / average / last of a numeric field over the returned values. Aggregated points: min / max from the
 * min / max of the periods, average weighted by the number of values, total for the sums / counts / increases
 */
export function seriesStats(f: DataField) {
  const pts = f.points.filter(p => typeof p.v === 'number');
  if (!pts.length) return null;
  const v = pts.map(p => p.v as number);
  const weights = pts.map(p => p.n ?? 1);
  const wsum = weights.reduce((a, b) => a + b, 0);
  return {
    min: Math.min(...pts.map(p => p.min ?? (p.v as number))),
    max: Math.max(...pts.map(p => p.max ?? (p.v as number))),
    avg: v.reduce((a, x, i) => a + x * weights[i], 0) / wsum,
    total: TOTAL_AGGREGATIONS.includes(f.aggregation) ? v.reduce((a, b) => a + b, 0) : undefined,
    last: v[v.length - 1],
    count: pts.reduce((a, p) => a + (p.n ?? 1), 0),
  };
}

/** Boolean timeline: consecutive segments of the same state, the last one lasting until the end of the period */
export function booleanSegments(f: DataField, toMs: number): Array<{ from: number; to: number; value: boolean }> {
  const r: Array<{ from: number; to: number; value: boolean }> = [];
  for (const p of f.points) {
    if (typeof p.v !== 'boolean') continue;
    const last = r[r.length - 1];
    if (last && last.value === p.v) continue;
    if (last) last.to = p.t;
    r.push({ from: p.t, to: toMs, value: p.v });
  }
  return r;
}

/** Table rows of a list field, most recent first */
export function listRows(f: DataField) {
  return [...f.points].reverse().map(p => ({ t: p.t, value: formatValue(p.v, f) }));
}

/** Display a value: array joined, boolean translated, number with its unit symbol */
export function formatValue(v: DataValue | undefined, f: DataField, t: (k: string) => string = k => k): string {
  if (v === undefined || v === null) return '';
  if (Array.isArray(v)) return v.map(x => formatValue(x, { ...f, isArray: false }, t)).join(', ');
  if (typeof v === 'boolean') return t(v ? 'data-ui-true' : 'data-ui-false');
  if (typeof v === 'number') {
    const s = f.type === 'integer' ? v.toFixed(0) : String(Math.round(v * 1000) / 1000);
    const u = unitSymbol(f.unit);
    return u ? `${s} ${u}` : s;
  }
  return v;
}

/** Short symbol of the most common units, the unit value otherwise; empty for 'none' */
const UNIT_SYMBOLS: Record<string, string> = {
  celsius: '°C', fahrenheit: '°F', kelvin: 'K', percent: '%', count: '', none: '',
  latitude: '°', longitude: '°', altitude: 'm', accuracy_meter: 'm', minute: 'min', hours: 'h', days: 'd',
};
export function unitSymbol(unit: string): string {
  return unit in UNIT_SYMBOLS ? UNIT_SYMBOLS[unit] : unit;
}

/** Unit label for a chart title: name from the units catalog of the device family skill (findUnit) */
export function unitLabel(catalog: DeviceFamilyUnitCategory[], unit: string, t: (k: string) => string): string {
  if (unit === 'none') return t('data-ui-unit-none');
  const u = findUnit(catalog, unit);
  return u ? t(u.unit.slug) : unit;
}

// ---------------------------------------------------------------------------------------------------------------
// Aggregated resolutions

export type ChartKind = 'line' | 'band' | 'bar' | 'timeline' | 'track' | 'list';

/** How to draw a field in a resolution (see the table "Aggregated values" of the skill) */
export function chartKind(f: DataField, resolution: DataResolution, isPosition = false): ChartKind {
  // A field never aggregated keeps its received values (raw), whatever the response resolution
  if (resolution === 'raw' || f.resolution === 'raw') return f.display === 'chart' ? 'line' : 'list';
  if (f.aggregation === 'compact') return isPosition ? 'track' : 'timeline';
  if (f.display !== 'chart') return 'list';
  if (f.aggregation === 'avg_min_max') return 'band';
  if (TOTAL_AGGREGATIONS.includes(f.aggregation)) return 'bar';
  return 'line';
}

/** Duration of the period of a point */
export function periodMs(resolution: DataResolution): number {
  return resolution === 'day' ? 86_400_000 : 3_600_000;
}

/**
 * Insert a null point (gap) after a period followed by a missing one, so lines are not drawn over periods without
 * data (1.5 period of tolerance: local days of 23 / 25 hours)
 */
export function periodGaps(series: Array<[number, number | null]>, resolution: DataResolution): Array<[number, number | null]> {
  const step = periodMs(resolution);
  const r: Array<[number, number | null]> = [];
  for (let i = 0; i < series.length; i++) {
    if (i > 0 && series[i][0] - series[i - 1][0] > 1.5 * step) r.push([series[i - 1][0] + step, null]);
    r.push(series[i]);
  }
  return r;
}

/** Average line and min / max band of an avg_min_max field: [t, value] series */
export function bandSeries(f: DataField, resolution: DataResolution) {
  const num = (x: unknown) => (typeof x === 'number' ? x : null);
  return {
    avg: periodGaps(f.points.map(p => [p.t, num(p.v)] as [number, number | null]), resolution),
    min: periodGaps(f.points.map(p => [p.t, num(p.min ?? p.v)] as [number, number | null]), resolution),
    max: periodGaps(f.points.map(p => [p.t, num(p.max ?? p.v)] as [number, number | null]), resolution),
  };
}

/** Segments of a compact field for a state timeline: [from, to] with the value; slots are approximate */
export function compactSegments(f: DataField): Array<{ from: number; to: number; value: DataValue; n?: number; approx: boolean }> {
  return f.points.map(p => ({ from: p.t, to: Math.max(p.to ?? p.t, p.t), value: p.v, n: p.n, approx: !!p.approx }));
}

/** Track of a position: latitude and longitude points of the same time (compact positions) */
export function trackOf(lat: DataField, lon: DataField): Array<{ t: number; lat: number; lon: number }> {
  const lons = new Map(lon.points.map(p => [p.t, p.v]));
  return lat.points
    .filter(p => typeof p.v === 'number' && typeof lons.get(p.t) === 'number')
    .map(p => ({ t: p.t, lat: p.v as number, lon: lons.get(p.t) as number }));
}

/** Position fields of the family: latitude / longitude units (pair them as the family skill does) */
export function isPositionField(f: DataField): boolean {
  return f.unit === 'latitude' || f.unit === 'longitude';
}

/**
 * Label of an aggregated point: the hour "10:00 – 11:00" in the user timezone, the day in the device timezone (a local
 * day of the device)
 */
export function formatPeriod(t: number, resolution: DataResolution, deviceTimezone: string, locale?: string): string {
  if (resolution === 'day') {
    return new Date(t).toLocaleDateString(locale, { dateStyle: 'medium', timeZone: deviceTimezone });
  }
  if (resolution === 'hour') {
    const f = (x: number) => new Date(x).toLocaleTimeString(locale, { hour: '2-digit', minute: '2-digit' });
    return `${new Date(t).toLocaleDateString(locale, { dateStyle: 'short' })} ${f(t)} – ${f(t + 3_600_000)}`;
  }
  return new Date(t).toLocaleString(locale, { dateStyle: 'short', timeStyle: 'medium' });
}

/** Tooltip line of an aggregated point: meaning of the value, value, details */
export function aggregatedTooltip(p: DataPoint, f: DataField, t: (k: string, a?: Record<string, unknown>) => string): string {
  const head = `${t(`data-ui-agg-${f.aggregation}`)}: ${p.approx ? t('data-ui-approx') : ''}${formatValue(p.v, f, t)}`;
  const range = p.min !== undefined && p.max !== undefined ? ` (${formatValue(p.min, f, t)} – ${formatValue(p.max, f, t)})` : '';
  const n = p.n !== undefined ? ` · ${t('data-ui-values-count', { n: p.n })}` : '';
  return head + range + n;
}

/** Local date-time of a value, with the date when the period covers several days */
export function formatTime(t: number, fromMs: number, toMs: number, locale?: string): string {
  const d = new Date(t);
  return toMs - fromMs > 24 * 3_600_000
    ? d.toLocaleString(locale, { dateStyle: 'short', timeStyle: 'short' })
    : d.toLocaleTimeString(locale, { timeStyle: 'medium' });
}
```

`findUnit` and `DeviceFamilyUnitCategory` come from the device family skill (`GET /devices/1.0/family/units`, cached
for the session).

## Grouped table

```ts
/** Columns of the grouped table: time then one column per field */
export function groupedColumns(data: DeviceValuesResponse) {
  return [{ key: 't', label: 'data-ui-col-time' }, ...data.fields.map(f => ({ key: f.name, label: f.name, unit: f.unit }))];
}

/** Rows of the grouped table, most recent first; a missing value is an empty cell */
export function groupedRows(data: DeviceValuesResponse, t: (k: string) => string) {
  return [...data.rows].reverse().map(r => {
    const row: Record<string, string | number> = { t: r.t };
    for (const f of data.fields) row[f.name] = formatValue(r.v[f.name], f, t);
    return row;
  });
}
```

## Window of the received values of a field never aggregated

```ts
/** ECharts markArea marking the part of the period without kept values of a field never aggregated (before fromMs) */
export function noDataKeptArea(data: DeviceValuesResponse, f: DataField, t: (k: string) => string) {
  if (f.resolution !== 'raw' || data.resolution === 'raw' || !f.fromMs) return undefined;
  return {
    silent: true,
    itemStyle: { color: 'rgba(128,128,128,0.06)' },
    label: { show: true, position: 'insideTop', formatter: t('data-ui-no-data-kept') },
    data: [[{ xAxis: data.fromMs }, { xAxis: f.fromMs }]],
  };
}
```

## Provisional area

```ts
/** ECharts markArea shading the provisional part of the time axis (values computed on the fly) */
export function provisionalArea(data: DeviceValuesResponse, t: (k: string) => string) {
  if (data.provisionalFromMs === null || data.resolution === 'raw') return undefined;
  return {
    silent: true,
    itemStyle: { color: 'rgba(128,128,128,0.12)' },
    label: { show: true, position: 'insideTop', formatter: t('data-ui-provisional') },
    data: [[{ xAxis: data.provisionalFromMs }, { xAxis: data.toMs }]],
  };
}
```

## ECharts example (one chart per unit)

```ts
export function chartOption(group: { unit: string; fields: DataField[] }, title: string) {
  return {
    title: { text: title },
    tooltip: { trigger: 'axis' },
    legend: { data: group.fields.map(f => f.name) },
    xAxis: { type: 'time' },
    yAxis: { type: 'value', name: unitSymbol(group.unit), scale: true },
    series: group.fields.map(f => ({
      name: f.name,
      type: 'line',
      showSymbol: true,
      symbolSize: 4,
      connectNulls: false,
      data: withGaps(toSeries(f)),
    })),
  };
}
```

## ECharts example (aggregated resolutions)

```ts
/** Series of an aggregated field: line + min / max band, bars for the totals, line otherwise */
export function aggregatedSeries(f: DataField, data: DeviceValuesResponse, t: (k: string) => string) {
  const kind = chartKind(f, data.resolution);
  if (kind === 'band') {
    const b = bandSeries(f, data.resolution);
    // Band: transparent min series + stacked (max - min) area
    const diff = b.max.map(([x, y], i) => [x, y === null || b.min[i][1] === null ? null : y - (b.min[i][1] as number)]);
    return [
      { name: `${f.name}-min`, type: 'line', data: b.min, stack: f.name, lineStyle: { opacity: 0 }, symbol: 'none', tooltip: { show: false } },
      { name: `${f.name}-range`, type: 'line', data: diff, stack: f.name, lineStyle: { opacity: 0 }, symbol: 'none',
        areaStyle: { opacity: 0.2 }, tooltip: { show: false } },
      { name: f.name, type: 'line', data: b.avg, showSymbol: false, connectNulls: false, markArea: provisionalArea(data, t) },
    ];
  }
  const series = periodGaps(toSeries(f), data.resolution);
  if (kind === 'bar') {
    return [{ name: f.name, type: 'bar', data: series.filter(p => p[1] !== null), barMaxWidth: 12, markArea: provisionalArea(data, t) }];
  }
  return [{ name: f.name, type: 'line', data: series, showSymbol: true, symbolSize: 4, connectNulls: false, markArea: provisionalArea(data, t) }];
}

/** Daily axis labels in the device timezone */
export function dayAxisLabel(data: DeviceValuesResponse, locale?: string) {
  return data.resolution === 'day'
    ? { formatter: (v: number) => new Date(v).toLocaleDateString(locale, { day: '2-digit', month: 'short', timeZone: data.timezone }) }
    : undefined;
}
```

A state timeline of a compact field can use an ECharts `custom` series drawing one rectangle per segment
(`compactSegments()`), the color by value; the slots (`approx`) hatched or lighter. The track of a position goes on a
map component (Leaflet, MapLibre...): a polyline of `trackOf()` with the last point marked.

