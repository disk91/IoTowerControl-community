## Implementation guide for the device statistics feature

Nuxt 4 / Nuxt UI, TypeScript. `useApi()` is the application HTTP client (JWT, base URL, `ActionResult` errors) and
`useAuthStore().token` the current JWT: adapt to your implementation.

## Data structures

```ts
export interface StatsHour {
  startMs: number;      // UTC hour start
  received: number;
  lost: number;
}

export interface StatsRadioPeriod {
  startMs: number;      // UTC period start (10 minutes by default)
  frames: number;
  lost: number;
  bestRssi: number | null;     // dBm
  bestSnr: number | null;      // dB
  stationsMin: number | null;
  stationsMax: number | null;
  stationsAvg: number | null;
  noiseFloor: number | null;   // dBm, average of RSSI - SNR of the best RSSI station
}

export interface DeviceStatsResponse {
  deviceId: string;
  fromMs: number;
  toMs: number;
  bucketMinutes: number;
  computedAtMs: number;
  nextRefreshMs: number;
  truncated: boolean;
  framesReceived: number;
  framesLost: number;
  framesTheoretical: number;   // received + lost
  bestRssi: number | null;
  bestSnr: number | null;
  stationsMin: number | null;
  stationsMax: number | null;
  stationsAvg: number | null;
  noiseFloor: number | null;
  hours: StatsHour[];          // oldest first
  radio: StatsRadioPeriod[];   // oldest first
}

export type NwkStatus = 'NWK_STATUS_SUCCESS' | 'NWK_STATUS_FAILURE';
export type CaptureStatus = 'CAP_STATUS_SUCCESS' | 'CAP_STATUS_PARTIAL' | 'CAP_STATUS_FAILURE' | 'CAP_STATUS_REJECTED';

export interface LiveFrame {
  id: string;                  // unique, deduplication key
  rxTimestampMs: number;
  nwkTimestamp: number;        // 0 when unknown
  payloadSize: number;         // -1 when unknown
  nwkStatus: NwkStatus | null;
  status: CaptureStatus | null;
  frameCounter: number | null;
  framePort: number | null;
  stations: number;
  rssi: number | null;         // station with the highest SNR
  snr: number | null;
}

export interface LiveOpenEvent { deviceId: string; pollMs: number; expiresMs: number }

export type LiveState = 'connecting' | 'live' | 'reconnecting' | 'paused' | 'closed' | 'error';
```

## API client

```ts
const BASE = '/capture/1.0/stats/device';

export function useDeviceStatsApi() {
  const api = useApi();
  return {
    stats: (id: string) => api.get<DeviceStatsResponse>(`${BASE}/${encodeURIComponent(id)}`),
  };
}
```

## Stream reader (Server Sent Events over fetch)

`EventSource` can't send the `Authorization` header: the stream is read with `fetch`. The reader parses the SSE
format (`event:` / `data:` / `id:` lines, events separated by an empty line, `:` comments ignored).

```ts
export class LiveHttpError extends Error {
  constructor(public status: number, public slug: string) { super(slug); }
}

export interface LiveHandlers {
  onOpen?: (e: LiveOpenEvent) => void;
  onFrame: (f: LiveFrame) => void;
  onPing?: () => void;
}

// Read one stream until it ends (server close) or the signal aborts. Throws LiveHttpError on an API error.
export async function openDeviceLive(deviceId: string, h: LiveHandlers, signal: AbortSignal): Promise<void> {
  const config = useRuntimeConfig();
  const res = await fetch(`${config.public.apiBase}${BASE}/${encodeURIComponent(deviceId)}/live`, {
    headers: {
      Authorization: `Bearer ${useAuthStore().token}`,   // adapt to your auth implementation
      Accept: 'text/event-stream, application/json',
    },
    signal,
    cache: 'no-store',
  });
  if (!res.ok || !res.body) {
    let slug = 'capture-stats-ui-live-error';
    try { slug = (await res.json()).message ?? slug; } catch { /* not JSON */ }
    throw new LiveHttpError(res.status, slug);
  }
  const reader = res.body.pipeThrough(new TextDecoderStream()).getReader();
  let buffer = '';
  for (;;) {
    const { value, done } = await reader.read();
    if (done) return;                                    // server closed the stream (expiration)
    buffer += value.replace(/\r\n?/g, '\n');
    let sep: number;
    while ((sep = buffer.indexOf('\n\n')) >= 0) {
      const block = buffer.slice(0, sep);
      buffer = buffer.slice(sep + 2);
      let event = 'message';
      const data: string[] = [];
      for (const line of block.split('\n')) {
        if (!line || line.startsWith(':')) continue;
        const i = line.indexOf(':');
        const field = i < 0 ? line : line.slice(0, i);
        const val = i < 0 ? '' : line.slice(i + 1).replace(/^ /, '');
        if (field === 'event') event = val;
        else if (field === 'data') data.push(val);
      }
      if (!data.length) continue;
      const payload = JSON.parse(data.join('\n'));
      if (event === 'frame') h.onFrame(payload as LiveFrame);
      else if (event === 'open') h.onOpen?.(payload as LiveOpenEvent);
      else if (event === 'ping') h.onPing?.();
    }
  }
}
```

### Composable: live frames with reconnection

```ts
const MAX_FRAMES = 200;

export function useDeviceLive(deviceId: Ref<string>) {
  const frames = ref<LiveFrame[]>([]);          // most recent first
  const state = ref<LiveState>('closed');
  const error = ref<string | null>(null);
  const highlighted = ref(new Set<string>());
  let controller: AbortController | null = null;
  let retryTimer: ReturnType<typeof setTimeout> | null = null;
  let attempt = 0;
  let wanted = false;

  function addFrame(f: LiveFrame, isNew: boolean) {
    if (frames.value.some(x => x.id === f.id)) return;            // already displayed (reconnection)
    const list = [...frames.value];
    // Frames can arrive late: insert by reception time, most recent first
    const at = list.findIndex(x => x.rxTimestampMs < f.rxTimestampMs);
    list.splice(at < 0 ? list.length : at, 0, f);
    frames.value = list.slice(0, MAX_FRAMES);
    if (isNew) {
      highlighted.value.add(f.id);
      setTimeout(() => highlighted.value.delete(f.id), 2000);
    }
  }

  async function run() {
    controller = new AbortController();
    state.value = attempt === 0 ? 'connecting' : 'reconnecting';
    let opened = false;
    try {
      await openDeviceLive(deviceId.value, {
        onOpen: () => { opened = true; attempt = 0; state.value = 'live'; error.value = null; },
        onFrame: f => addFrame(f, opened && frames.value.length > 0),
      }, controller.signal);
      // Normal end (server expiration): reconnect at once
      if (wanted) schedule(0);
    } catch (e) {
      if (!wanted || (e as Error).name === 'AbortError') return;
      if (e instanceof LiveHttpError) {
        error.value = e.slug;
        if (e.status === 429) { state.value = 'error'; schedule(60_000); return; }
        if (e.status < 500) { state.value = 'error'; wanted = false; return; }   // 400 / 403 / 404: no retry
      }
      // Network or server error: growing delay, 2 s to 60 s
      attempt++;
      state.value = 'reconnecting';
      schedule(Math.min(60_000, 2000 * 2 ** (attempt - 1)));
    }
  }

  function schedule(ms: number) {
    if (retryTimer) clearTimeout(retryTimer);
    retryTimer = setTimeout(() => { retryTimer = null; if (wanted) run(); }, ms);
  }

  function start() {
    if (wanted) return;
    wanted = true; attempt = 0; error.value = null;
    run();
  }

  function stop(next: LiveState = 'closed') {
    wanted = false;
    if (retryTimer) clearTimeout(retryTimer);
    controller?.abort();
    controller = null;
    state.value = next;
  }

  // Hidden page for more than 1 minute: close, reopen when visible
  let hiddenTimer: ReturnType<typeof setTimeout> | null = null;
  let resumeOnVisible = false;
  function onVisibility() {
    if (document.hidden) {
      hiddenTimer = setTimeout(() => { if (wanted) { stop('paused'); resumeOnVisible = true; } }, 60_000);
    } else {
      if (hiddenTimer) clearTimeout(hiddenTimer);
      if (resumeOnVisible) { resumeOnVisible = false; start(); }
    }
  }
  onMounted(() => document.addEventListener('visibilitychange', onVisibility));
  onBeforeUnmount(() => { document.removeEventListener('visibilitychange', onVisibility); stop(); });
  watch(deviceId, () => { frames.value = []; if (wanted) { stop(); start(); } });

  return { frames, state, error, highlighted, start, pause: () => stop('paused'), resume: start, stop };
}
```

### Composable: statistics with scheduled reload

```ts
export function useDeviceStats(deviceId: Ref<string>) {
  const stats = ref<DeviceStatsResponse | null>(null);
  const loading = ref(false);
  const error = ref<string | null>(null);
  let timer: ReturnType<typeof setTimeout> | null = null;

  async function load() {
    if (timer) { clearTimeout(timer); timer = null; }
    loading.value = true;
    try {
      stats.value = await useDeviceStatsApi().stats(deviceId.value);
      error.value = null;
      // The backend cache changes at nextRefreshMs at the earliest
      const wait = Math.max(5_000, stats.value.nextRefreshMs - Date.now() + 5_000);
      timer = setTimeout(() => { if (!document.hidden) load(); }, wait);
    } catch (e: any) {
      error.value = e?.data?.message ?? 'capture-stats-ui-load-error';
    } finally {
      loading.value = false;
    }
  }
  const canRefresh = computed(() => !!stats.value && Date.now() >= stats.value.nextRefreshMs);

  onBeforeUnmount(() => { if (timer) clearTimeout(timer); });
  watch(deviceId, load);
  return { stats, loading, error, load, canRefresh };
}
```

`canRefresh` is time dependent: re-evaluate it with a 1 s clock (`useNow()` of VueUse) for the button state.

## Helpers

```ts
// Loss rate in %, null when nothing expected
export const lossRate = (lost: number, received: number): number | null =>
  received + lost > 0 ? (100 * lost) / (received + lost) : null;

export const lossLevel = (rate: number | null): 'good' | 'medium' | 'bad' | null =>
  rate === null ? null : rate < 1 ? 'good' : rate < 5 ? 'medium' : 'bad';

// Indicative thresholds (LoRaWAN / Sigfox), to color the values
export const rssiLevel = (rssi: number | null): 'good' | 'medium' | 'bad' | null =>
  rssi === null ? null : rssi > -100 ? 'good' : rssi > -115 ? 'medium' : 'bad';
export const snrLevel = (snr: number | null): 'good' | 'medium' | 'bad' | null =>
  snr === null ? null : snr > 0 ? 'good' : snr > -10 ? 'medium' : 'bad';
export const LEVEL_COLOR = { good: 'success', medium: 'warning', bad: 'error' } as const;

// Frames lost between two consecutive live frames (older, newer), same rules as the backend
export function frameGap(older: LiveFrame, newer: LiveFrame, sigfox = false, maxGap = 1000): { lost: number; reset: boolean } {
  const a = older.frameCounter, b = newer.frameCounter;
  if (a === null || b === null || a === b) return { lost: 0, reset: false };
  if (b > a && b - a - 1 <= maxGap) return { lost: b - a - 1, reset: false };
  if (b < a && sigfox && b + 4096 - a - 1 <= maxGap) return { lost: b + 4096 - a - 1, reset: false };
  return { lost: b <= maxGap ? b : 0, reset: true };
}

// Network to platform delay in ms, null when the network time is unknown
export const receptionDelay = (f: LiveFrame): number | null =>
  f.nwkTimestamp > 0 ? f.rxTimestampMs - f.nwkTimestamp : null;

// Chart series: null values stay null (gaps), x = local Date
export function hourSeries(s: DeviceStatsResponse) {
  return s.hours.map(h => ({ x: new Date(h.startMs), received: h.received, lost: h.lost, rate: lossRate(h.lost, h.received) }));
}
export function radioSeries(s: DeviceStatsResponse) {
  return s.radio.map(p => ({
    x: new Date(p.startMs), frames: p.frames,
    rssi: p.bestRssi, snr: p.bestSnr, noise: p.noiseFloor,
    stationsMin: p.stationsMin, stationsMax: p.stationsMax, stationsAvg: p.stationsAvg,
  }));
}

export const fmtDb = (v: number | null, unit: 'dBm' | 'dB', digits = 1) =>
  v === null ? '-' : `${v.toFixed(digits)} ${unit}`;

export const isSigfoxDevice = (communicationIds: { type: string }[]) =>
  communicationIds.some(c => c.type.toLowerCase() === 'sigfox');
```

The device detail (`DeviceResponse.communicationIds` of `skill_device_management`) tells if the device is a Sigfox
device for `frameGap()`.
