## Implementation guide for the device data feature

Nuxt 4 / Nuxt UI, TypeScript. `useApi()` is the application HTTP client (JWT, base URL, `ActionResult` errors): adapt
to your implementation. It must give access to the HTTP status (206 is a success with truncated data).

## Data structures

```ts
/** Field types and units are the values of the device family data structure */
export type DataFieldType = 'string' | 'integer' | 'double' | 'boolean';
export type DataResolution = 'raw' | 'hour' | 'day';
export type DataDisplay = 'chart' | 'list';

/** Value of a field: number (integer / double), boolean, string, or an array of them for an array field */
export type DataValue = number | boolean | string | Array<number | boolean | string>;

/** One value with its timestamp (UTC ms since epoch) */
export interface DataPoint {
  t: number;
  v: DataValue;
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
  points: DataPoint[];   // oldest first, empty when grouped
}

export interface DeviceValuesResponse {
  deviceId: string;
  fromMs: number;        // included
  toMs: number;          // included
  resolution: DataResolution;
  available: boolean;    // false: aggregated resolution not yet available, no value
  truncated: boolean;    // true (HTTP 206): only the oldest values of the period
  grouped: boolean;
  fields: DataField[];   // order of the device family data structure
  rows: DataRow[];       // grouped only, oldest first
}

export interface DeviceValuesQuery {
  names?: string[];      // default: all the fields of the device family (max 50)
  from?: number;         // ms, default to - 24h
  to?: number;           // ms, default now
  grouped?: boolean;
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
        },
      }),
  };
}
```

## Periods

```ts
export interface DataPeriod { key: string; label: string; hours: number }

/** Presets, the last ones need the aggregations (available: false for now) */
export const DATA_PERIODS: DataPeriod[] = [
  { key: '1h', label: 'data-ui-period-1h', hours: 1 },
  { key: '6h', label: 'data-ui-period-6h', hours: 6 },
  { key: '24h', label: 'data-ui-period-24h', hours: 24 },
  { key: '72h', label: 'data-ui-period-72h', hours: 72 },
  { key: '7d', label: 'data-ui-period-7d', hours: 7 * 24 },
  { key: '30d', label: 'data-ui-period-30d', hours: 30 * 24 },
];
export const DEFAULT_PERIOD = '24h';
/** Longest period with raw values (backend default, data.query.raw.max.hours) */
export const RAW_MAX_HOURS = 72;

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
  let timer: ReturnType<typeof setInterval> | null = null;

  async function load() {
    loading.value = true;
    error.value = null;
    try {
      const bounds = custom.value ?? presetQuery(period.value);
      data.value = await values(deviceId.value, { ...bounds, names: names.value, grouped: grouped.value });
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

  watch([deviceId, period, custom, names, grouped], load, { deep: true });
  onMounted(() => { load(); startAutoReload(); });
  onBeforeUnmount(stopAutoReload);

  const chartFields = computed(() => data.value?.fields.filter(f => f.display === 'chart') ?? []);
  const listFields = computed(() => data.value?.fields.filter(f => f.display === 'list') ?? []);

  return { data, loading, error, loadedAt, period, custom, names, grouped, load, chartFields, listFields };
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

/** Min / max / average / last of a numeric field over the returned values */
export function seriesStats(f: DataField) {
  const v = f.points.map(p => p.v).filter((x): x is number => typeof x === 'number');
  if (!v.length) return null;
  return {
    min: Math.min(...v),
    max: Math.max(...v),
    avg: v.reduce((a, b) => a + b, 0) / v.length,
    last: v[v.length - 1],
    count: v.length,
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
