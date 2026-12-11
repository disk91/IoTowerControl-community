## Implementation guide for the device management feature

TypeScript examples for Nuxt 4. `useApi()` stands for the project HTTP client adding the JWT and the base URL, `t()` is
the i18n function. Every error is an `ActionResult` `{ status, message }` where `message` is an i18n key.

## Data structures

```ts
export type DeviceState =
  | 'IDENTIFIED' | 'ASSOCIATED' | 'STORED' | 'COMMISSIONED'
  | 'AFFECTABLE' | 'AFFECTED' | 'ACTIVATED' | 'OPEN'
  | 'ACTION_PENDING' | 'ACTION_DONE' | 'OUT_OF_SUBSCRIPTION'
  | 'DEFECTIVE' | 'LOST'
  | 'RETURNABLE' | 'RETURNED' | 'TRASHED' | 'RECYCLED' | 'DELETED';

export type DeviceRole = 'READ' | 'WRITE' | 'ADMIN' | 'CONFIG';

export type DeviceBatType =
  | 'LITHIUM_POLYMER_3V7' | 'LITHIUM_POLYMER_7V4' | 'LITHIUM_ION_3V0' | 'LITHIUM_ION_3V6'
  | 'NIMH_1V2' | 'NIMH_2V4' | 'NIMH_3V6' | 'NIMH_4V8' | 'UNKNOWN_BATTERY_TYPE'
  | 'MAINS_POWERED';  // no battery, powered by the mains: percent always 100, no voltage, no capacity, no low level

export interface KeyValues { key: string; values: string[] }
export interface DevAttribute { type: string; params: KeyValues[] }
export interface DevHardwareId { type: string; id: string }

export interface DevLocation {
  locationMs: number;       // 0 when no location
  latitude: number;
  longitude: number;
  altitude: number;
  accuracy: number;         // meters
  hexLocation: string;      // H3 cell (resolution 14)
  floor: string;
  referential: string;
}

export interface DeviceGroup { groupId: string; name: string }

export interface DeviceListElement {
  id: string;
  name: string;
  description?: string;
  icon?: string;
  familyId?: string;
  familyName?: string;
  devState: DeviceState;
  subState: number;         // bitfield, see SUB_STATES
  devStateDateMs: number;
  lastSeenDateMs: number;
  batteryType?: DeviceBatType; // MAINS_POWERED = no battery
  batteryLevel: number;     // mV, 0 = unknown
  batteryPercent: number;   // %, -1 = unknown, always 100 when MAINS_POWERED
  batteryLowLevel: number;  // mV, 0 = unknown
  customerId?: string;
  tags: string[];
  dataEncrypted: boolean;
  matchingInstances: number;
  associatedGroups: DeviceGroup[];
  roles: DeviceRole[];
  firmwareVersion?: string;
  communicationIds: DevAttribute[];    // never encrypted
  location: DevLocation | null;        // decrypted; locationMs 0 = no location, null = can't be decrypted
}

export interface DeviceListResponse {
  devices: DeviceListElement[];
  page: number;
  size: number;
  total: number;
}

// Light list to compose a selector: first devices of a group sorted by name
export interface DeviceName { id: string; name: string }
export interface DeviceNameListResponse {
  total: number;            // devices of the group, can be greater than devices.length
  devices: DeviceName[];
}

export interface DeviceResponse {
  id: string;
  instanceOfId?: string;
  publicId?: string;
  hardwareIds: DevHardwareId[];
  nearFieldId?: string;
  customerId?: string;
  dataStreamId?: string;
  onboardingId?: string;
  familyId?: string;
  familyName?: string;
  name: string;
  description?: string;
  icon?: string;
  devState: DeviceState;
  subState: number;
  devStateDateMs: number;
  lastSeenDateMs: number;
  lastRestartDateMs: number;
  firmwareVersion?: string;
  hardwareVersion?: string;
  tags: string[];
  fuotaProtocolId?: string;
  batteryType: DeviceBatType;
  batteryCapacity: number;
  batteryLowLevel: number;
  batteryLevel: number;
  batteryPercent: number;
  batteryUpdateMs: number;
  timezone: string;
  creationBy?: string;
  creationOnMs: number;
  updatedBy?: string;
  updatedOnMs: number;
  billingGroupId: string;   // '' when none or not visible
  billingGroupName: string;
  dynamicLocation: boolean;
  location?: DevLocation | null;
  dataEncrypted: boolean;
  communicationIds: DevAttribute[];
  attributes: DevAttribute[];
  associatedGroups: DeviceGroup[];
  roles: DeviceRole[];
}

// Sort of the device lists, devices without value always at the end
export type DeviceSort = 'name' | 'lastSeen' | 'batteryLevel' | 'firmwareVersion';
export type SortOrder = 'asc' | 'desc';
export interface ListSort { sort?: DeviceSort; order?: SortOrder }

// Modification history
export type DeviceHistoryReason = 'NO_REASON' | 'DEVICE_DISASSOCIATION' | 'DEVICE_UPDATE' | 'DEVICE_GROUP_CHANGE'
  | 'DEVICE_DELETION' | 'DEVICE_COMMUNICATION_CHANGE';
export interface DeviceHistoryEntry {
  dateMs: number;
  updatedBy: string;        // login, or 'system:<source>' for an automatic update
  self: boolean;            // made by the requester
  system: boolean;          // automatic update
  reason: DeviceHistoryReason;
}
export interface DeviceHistoryResponse { entries: DeviceHistoryEntry[]; page: number; size: number; total: number }

export interface DeviceSearchBody {
  groupId?: string;
  includeSubGroups?: boolean;
  name?: string;
  anyId?: string;
  attributeKey?: string;
  attributeValue?: string;
  states?: DeviceState[];
  tags?: string[];
  allStates?: boolean;      // without states: also the LOST, TRASHED, DELETED devices
  page?: number;
  size?: number;            // 0 = default
  sort?: DeviceSort;        // default 'name'
  order?: SortOrder;        // default 'desc' for 'lastSeen', 'asc' otherwise
}

export interface DeviceLocationBody {
  latitude: number;
  longitude: number;
  altitude?: number;
  accuracy?: number;        // meters
  floor?: string;           // '2', 'B1', 'roof'...
  referential?: string;     // building / site name or custom map id, '' = global location
}

// Address geocoding (common module)
export type GeocodingLocationType = 'ROOFTOP' | 'RANGE_INTERPOLATED' | 'GEOMETRIC_CENTER' | 'APPROXIMATE';
export interface AddressCandidate {
  formattedAddress: string;
  latitude: number;
  longitude: number;
  accuracy: number;         // meters, estimated
  locationType: GeocodingLocationType;
  placeId?: string;
}
export interface AddressGeocodingResponse { results: AddressCandidate[] }

// Every field is optional: absent = unchanged
export interface DeviceUpdateBody {
  hardwareIds?: DevHardwareId[];
  nearFieldId?: string;
  customerId?: string;
  onboardingId?: string;
  familyId?: string;
  name?: string;
  description?: string;
  icon?: string;
  firmwareVersion?: string;
  hardwareVersion?: string;
  fuotaProtocolId?: string;
  batteryType?: DeviceBatType;
  batteryCapacity?: number;
  batteryLowLevel?: number;
  timezone?: string;
  billingGroupId?: string;  // '' to remove
  dynamicLocation?: boolean;
  location?: DeviceLocationBody;
  dataEncrypted?: boolean;
  attributes?: DevAttribute[];
  communicationIds?: DevAttribute[];
}

export interface DeviceGroupsUpdateBody { add: string[]; remove: string[] }
```

## API client

```ts
const BASE = '/devices/1.0/device';

export function useDeviceApi() {
  const api = useApi();
  return {
    // Default view: the LOST, TRASHED and DELETED devices are never returned
    // Light list (id + name), max from 1 to 1000
    listGroupNames: (groupId: string, max: number, s: ListSort = {}) =>
      api.get<DeviceNameListResponse>(`${BASE}/group/${encodeURIComponent(groupId)}/names`, { params: { max, ...s } }),
    listGroup: (groupId: string, page = 0, size = 0, subGroups = false, s: ListSort = {}) =>
      api.get<DeviceListResponse>(`${BASE}/group/${encodeURIComponent(groupId)}`, { params: { page, size, subGroups, ...s } }),
    search: (body: DeviceSearchBody) => api.post<DeviceListResponse>(`${BASE}/search`, body),
    get: (id: string) => api.get<DeviceResponse>(`${BASE}/${encodeURIComponent(id)}`),
    update: (id: string, body: DeviceUpdateBody) => api.put<DeviceResponse>(`${BASE}/${encodeURIComponent(id)}`, body),
    generatePublicId: (id: string) => api.put<{ publicId: string }>(`${BASE}/${encodeURIComponent(id)}/publicid`),
    updateGroups: (id: string, body: DeviceGroupsUpdateBody) =>
      api.put<DeviceResponse>(`${BASE}/${encodeURIComponent(id)}/groups`, body),
    remove: (id: string) => api.delete<{ status: string; message: string }>(`${BASE}/${encodeURIComponent(id)}`),
    history: (id: string, page = 0, size = 0) =>
      api.get<DeviceHistoryResponse>(`${BASE}/${encodeURIComponent(id)}/history`, { params: { page, size } }),
    // Address resolution, billed and rate limited: call it on explicit user action only
    geocode: (address: string, language?: string) =>
      api.post<AddressGeocodingResponse>('/common/1.0/geocoding/address', { address, language }),
  };
}

// States hidden from the default views, only reachable with the advanced filters
export const HIDDEN_STATES: DeviceState[] = ['LOST', 'TRASHED', 'DELETED'];
export const isHiddenState = (s: DeviceState) => HIDDEN_STATES.includes(s);

// True when the current filters can return hidden devices (hint `dev-device-ui-hidden-hint` otherwise)
export const searchesHidden = (f: DeviceSearchBody) =>
  f.states?.length ? f.states.some(isHiddenState) : !!f.allStates;

// Choose the list endpoint: a group alone uses the group list (default view), anything else the search
export function loadDevices(groupId: string | null, filters: DeviceSearchBody, page: number, size: number) {
  const api = useDeviceApi();
  const hasFilter = !!(filters.name || filters.anyId || filters.attributeKey || filters.states?.length
    || filters.tags?.length || filters.allStates);
  if (groupId && !hasFilter) {
    return api.listGroup(groupId, page, size, !!filters.includeSubGroups, { sort: filters.sort, order: filters.order });
  }
  // allStates is meaningless with explicit states
  const body = { ...filters, allStates: filters.states?.length ? false : !!filters.allStates };
  return api.search({ ...body, groupId: groupId ?? undefined, page, size });
}
```

## Helpers

### Roles

```ts
export const can = (d: { roles: DeviceRole[]; devState: DeviceState }) => ({
  view: d.roles.length > 0,
  seeHidden: d.roles.includes('WRITE'),
  edit: d.roles.includes('ADMIN') && d.devState !== 'DELETED',
  delete: d.roles.includes('ADMIN') && d.devState !== 'DELETED',
});

export const ROLE_LABELS: Record<DeviceRole, string> = {
  READ: 'dev-role-read',
  WRITE: 'dev-role-write',
  ADMIN: 'dev-role-admin',
  CONFIG: 'dev-role-config',
};
```

### Lifecycle

```ts
export type LifecyclePhase = 'preparation' | 'deployment' | 'operation' | 'incident' | 'end';

export const LIFECYCLE_PHASES: { phase: LifecyclePhase; label: string; color: string; states: DeviceState[] }[] = [
  { phase: 'preparation', label: 'dev-device-ui-phase-preparation', color: 'neutral', states: ['IDENTIFIED', 'ASSOCIATED', 'STORED', 'COMMISSIONED'] },
  { phase: 'deployment',  label: 'dev-device-ui-phase-deployment',  color: 'info',    states: ['AFFECTABLE', 'AFFECTED', 'ACTIVATED'] },
  { phase: 'operation',   label: 'dev-device-ui-phase-operation',   color: 'success', states: ['OPEN', 'ACTION_PENDING', 'ACTION_DONE', 'OUT_OF_SUBSCRIPTION'] },
  { phase: 'incident',    label: 'dev-device-ui-phase-incident',    color: 'warning', states: ['DEFECTIVE', 'LOST'] },
  { phase: 'end',         label: 'dev-device-ui-phase-end',         color: 'error',   states: ['RETURNABLE', 'RETURNED', 'TRASHED', 'RECYCLED', 'DELETED'] },
];

// Main flow: the states before the current one are drawn as done
export const MAIN_FLOW: DeviceState[] = ['IDENTIFIED', 'ASSOCIATED', 'STORED', 'COMMISSIONED', 'AFFECTABLE', 'AFFECTED', 'ACTIVATED', 'OPEN'];

// States where the data received from the networks are accepted and routed
export const DATA_FLOW_STATES: DeviceState[] = ['ACTIVATED', 'OPEN', 'ACTION_PENDING', 'ACTION_DONE'];
export const isDataFlowing = (s: DeviceState) => DATA_FLOW_STATES.includes(s);
export const dataFlowLabel = (s: DeviceState) => (isDataFlowing(s) ? 'dev-device-ui-data-flowing' : 'dev-device-ui-data-blocked');

export const phaseOf = (s: DeviceState) => LIFECYCLE_PHASES.find((p) => p.states.includes(s))!;
export const stateLabel = (s: DeviceState) => `dev-state-${s.toLowerCase()}`;
export const stateNote = (s: DeviceState) => `dev-state-${s.toLowerCase()}-note`;

export function isStateReached(current: DeviceState, step: DeviceState): boolean {
  if (current === step) return true;
  const ci = MAIN_FLOW.indexOf(current);
  const si = MAIN_FLOW.indexOf(step);
  // Operation states (pending / done / out of subscription) imply the whole main flow
  const effective = ci >= 0 ? ci : (phaseOf(current).phase === 'operation' ? MAIN_FLOW.length - 1 : -1);
  return si >= 0 && effective >= 0 && si <= effective;
}
```

### Sub-states

```ts
export const SUB_STATES = [
  { bit: 0x01, name: 'UPGRADABLE',       label: 'dev-substate-upgradable' },
  { bit: 0x02, name: 'UPGRADED',         label: 'dev-substate-upgraded' },
  { bit: 0x04, name: 'CONFIGURABLE',     label: 'dev-substate-configurable' },
  { bit: 0x08, name: 'CONFIGURED',       label: 'dev-substate-configured' },
  { bit: 0x10, name: 'NWK_SUBSCRIPTION', label: 'dev-substate-nwk_subscription' },
  { bit: 0x20, name: 'USR_SUBSCRIPTION', label: 'dev-substate-usr_subscription' },
] as const;

export const decodeSubState = (v: number) => SUB_STATES.filter((s) => (v & s.bit) !== 0);
```

### Battery

```ts
export const BATTERY_TYPE_LABELS: Record<DeviceBatType, string> = {
  LITHIUM_POLYMER_3V7: 'dev-family-ui-bat-type-lithium_polymer_3v7',
  LITHIUM_POLYMER_7V4: 'dev-family-ui-bat-type-lithium_polymer_7v4',
  LITHIUM_ION_3V0: 'dev-family-ui-bat-type-lithium_ion_3v0',
  LITHIUM_ION_3V6: 'dev-family-ui-bat-type-lithium_ion_3v6',
  NIMH_1V2: 'dev-family-ui-bat-type-nimh_1v2',
  NIMH_2V4: 'dev-family-ui-bat-type-nimh_2v4',
  NIMH_3V6: 'dev-family-ui-bat-type-nimh_3v6',
  NIMH_4V8: 'dev-family-ui-bat-type-nimh_4v8',
  UNKNOWN_BATTERY_TYPE: 'dev-family-ui-bat-type-unknown_battery_type',
  MAINS_POWERED: 'dev-family-ui-bat-type-mains_powered',
};

export const isMainsPowered = (t: DeviceBatType | null | undefined) => t === 'MAINS_POWERED';

// Color from the known low level of the device: red <= low, orange <= low + 10 %, green above;
// without low level the percentage decides (red <= 10 %, orange <= 20 %); grey without measure.
// A mains powered device has no battery: plug icon and "mains" label, never low.
export type BatteryLevel = 'unknown' | 'low' | 'warning' | 'ok' | 'mains';
export function batteryStatus(d: { batteryType?: DeviceBatType; batteryLevel: number; batteryPercent: number; batteryLowLevel: number }) {
  if (isMainsPowered(d.batteryType)) return { text: 'dev-device-ui-bat-mains', level: 'mains' as BatteryLevel, low: false, i18n: true };
  const hasMv = d.batteryLevel > 0;
  const hasPct = d.batteryPercent >= 0;
  let level: BatteryLevel = 'unknown';
  if (hasMv && d.batteryLowLevel > 0) {
    level = d.batteryLevel <= d.batteryLowLevel ? 'low' : d.batteryLevel <= d.batteryLowLevel * 1.1 ? 'warning' : 'ok';
  } else if (hasPct) {
    level = d.batteryPercent <= 10 ? 'low' : d.batteryPercent <= 20 ? 'warning' : 'ok';
  } else if (hasMv) {
    level = 'ok';
  }
  const text = hasPct ? `${d.batteryPercent} %` : hasMv ? `${d.batteryLevel} mV` : '-';
  return { text, level, low: level === 'low', i18n: false };
}
export const BATTERY_COLOR: Record<BatteryLevel, string> = { unknown: 'neutral', low: 'error', warning: 'warning', ok: 'success', mains: 'info' };
// text is an i18n key when i18n is true (mains powered), a value otherwise
export const BATTERY_ICON = (level: BatteryLevel) => level === 'mains' ? 'i-lucide-plug' : 'i-lucide-battery';
```

### Attributes

```ts
export const HIDDEN_VALUE = '********';
export const ENCRYPTED_PREFIX = '$ENC$';

// Rules given by the key prefix, same as the user custom fields
export function attributeKeyRules(key: string) {
  const clear = key.startsWith('clear_') || key.startsWith('chide_');
  const hidden = key.startsWith('hide_') || key.startsWith('chide_');
  return {
    encryptedWhenDeviceEncrypted: !clear, // lock icon
    searchable: clear,                    // magnifier icon
    hiddenWithoutWrite: hidden,           // eye-off icon
  };
}

// A hidden value the user can't read: keep it locked in the editor and send it back unchanged
export const isObfuscated = (kv: KeyValues) => kv.values.length === 1 && kv.values[0] === HIDDEN_VALUE;

// Communication ids displayed in the group table / overview: only the values stored in clear
export const isProtectedValue = (v: string) => v === HIDDEN_VALUE || v.startsWith(ENCRYPTED_PREFIX);
export function clearCommunicationIds(ids: DevAttribute[] | undefined) {
  return (ids ?? []).flatMap((a) => a.params.flatMap((kv) => kv.values
    .filter((v) => v && !isProtectedValue(v))
    .map((value) => ({ label: `${a.type}/${kv.key}`, value }))));
}
```

### Location

```ts
export const GEOCODING_TYPE_LABELS: Record<GeocodingLocationType, string> = {
  ROOFTOP: 'dev-device-ui-geoc-type-rooftop',
  RANGE_INTERPOLATED: 'dev-device-ui-geoc-type-range_interpolated',
  GEOMETRIC_CENTER: 'dev-device-ui-geoc-type-geometric_center',
  APPROXIMATE: 'dev-device-ui-geoc-type-approximate',
};

export const MANUAL_PLACEMENT_ACCURACY_M = 10;

// Editable form of the location block, initialized from the device
export interface LocationForm extends DeviceLocationBody { address: string }

export function locationForm(d: DeviceResponse): LocationForm {
  const l = d.location;
  const has = !!l && l.locationMs > 0;
  return {
    address: '',
    latitude: has ? l!.latitude : NaN,
    longitude: has ? l!.longitude : NaN,
    altitude: has ? l!.altitude : 0,
    accuracy: has ? l!.accuracy : 0,
    floor: l?.floor ?? '',
    referential: l?.referential ?? '',
  };
}

// A candidate chosen in the address search fills the coordinates and the accuracy
export function applyCandidate(f: LocationForm, c: AddressCandidate): LocationForm {
  return { ...f, address: c.formattedAddress, latitude: c.latitude, longitude: c.longitude, accuracy: c.accuracy };
}

// A click / drag on the map sets the coordinates with a default accuracy
export function applyMapPlacement(f: LocationForm, lat: number, lng: number): LocationForm {
  return { ...f, latitude: lat, longitude: lng, accuracy: MANUAL_PLACEMENT_ACCURACY_M };
}

// The address is a search helper, it is not sent nor stored
export function buildLocationBody(f: LocationForm): DeviceLocationBody {
  return {
    latitude: f.latitude,
    longitude: f.longitude,
    altitude: f.altitude ?? 0,
    accuracy: f.accuracy ?? 0,
    floor: (f.floor ?? '').trim(),
    referential: (f.referential ?? '').trim(),
  };
}

// Address search with the cooldown after a 429
export async function searchAddress(address: string, language: string, state: { busy: boolean; blockedUntil: number }) {
  if (!address.trim() || state.busy || Date.now() < state.blockedUntil) return null;
  state.busy = true;
  try {
    return (await useDeviceApi().geocode(address.trim(), language)).results;
  } catch (err: any) {
    if (err?.status === 429) state.blockedUntil = Date.now() + 60_000;
    throw err; // the message slug (common-geoc-*) is displayed translated
  } finally {
    state.busy = false;
  }
}
```

### Map (Leaflet, configurable tiles)

Leaflet with a tile provider chosen in the front-end configuration: OpenStreetMap (default, no key), Google through
the Map Tiles API (key restricted to the site domain), or a custom tile URL. The key is used only for the display; the
address resolution always goes through `POST /common/1.0/geocoding/address`.

```ts
// nuxt.config.ts runtimeConfig.public (env NUXT_PUBLIC_MAP_*):
//   MAP_PROVIDER: 'osm' | 'google' | 'custom', MAP_API_KEY: '', MAP_TILE_URL: '', MAP_ATTRIBUTION: ''
import L from 'leaflet';
import 'leaflet/dist/leaflet.css';

export async function tileLayer(cfg: { MAP_PROVIDER: string; MAP_API_KEY: string; MAP_TILE_URL: string; MAP_ATTRIBUTION: string }, lang = 'en-US') {
  const key = encodeURIComponent(cfg.MAP_API_KEY || '');
  if (cfg.MAP_PROVIDER === 'google' && key) {
    try {
      // Map Tiles API: a session, then the 2D tiles
      const s = await $fetch<{ session: string }>(`https://tile.googleapis.com/v1/createSession?key=${key}`, {
        method: 'POST', body: { mapType: 'roadmap', language: lang, region: lang.slice(3) },
      });
      return L.tileLayer(`https://tile.googleapis.com/v1/2dtiles/{z}/{x}/{y}?session=${s.session}&key=${key}`,
        { maxZoom: 22, attribution: 'Map data &copy; Google' });
    } catch { /* fallback on OpenStreetMap */ }
  }
  if (cfg.MAP_PROVIDER === 'custom' && cfg.MAP_TILE_URL) {
    return L.tileLayer(cfg.MAP_TILE_URL.replace('{key}', key), { maxZoom: 22, attribution: cfg.MAP_ATTRIBUTION });
  }
  return L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png',
    { maxZoom: 19, attribution: '&copy; <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a>' });
}

// Group map: circle markers (fast with 500 points), click selects, the selected one is enlarged and panned to.
// Device location editor: one draggable marker (divIcon), click on the map or drag = manual placement
// (accuracy set to MANUAL_PLACEMENT_ACCURACY_M by applyMapPlacement), accuracy circle drawn with L.circle.
// Resolve the theme colors with getComputedStyle (SVG attributes don't accept CSS var()).
```

### Group page loading

```ts
const MAP_MAX = 500;          // devices drawn on the group map
const MAP_PAGE_SIZE = 200;    // backend max page size (devices.device.search.max.page.size)

// Number of devices of the group
const total = (await api.listGroupNames(groupId, 1)).total;

// Recently active devices: most recent first, never seen devices are at the end
const recent = (await api.search({ groupId, sort: 'lastSeen', page: 0, size: 5 }))
  .devices.filter((d) => d.lastSeenDateMs > 0);

// Map: first 500 devices of the group by pages of 200
const all: DeviceListElement[] = [];
for (let page = 0; all.length < MAP_MAX; page++) {
  const r = await api.listGroup(groupId, page, MAP_PAGE_SIZE);
  all.push(...r.devices);
  if (r.devices.length === 0 || all.length >= r.total) break;
}
const markers = all.slice(0, MAP_MAX).filter((d) => d.location && d.location.locationMs > 0);
```

### Sort of the group table

```ts
// Sortable headers of the group table and the sort they request
export const SORTABLE_COLUMNS: Record<string, DeviceSort> = {
  name: 'name', lastSeen: 'lastSeen', battery: 'batteryLevel', firmware: 'firmwareVersion',
};

// Click on a header: same column toggles the order, another column starts with its default order
export function nextSort(current: ListSort, clicked: DeviceSort): ListSort {
  const def: SortOrder = clicked === 'lastSeen' ? 'desc' : 'asc';
  if ((current.sort ?? 'name') !== clicked) return { sort: clicked, order: def };
  const cur = current.order ?? def;
  return { sort: clicked, order: cur === 'asc' ? 'desc' : 'asc' };
}
```

### History

```ts
export const historyReasonLabel = (r: DeviceHistoryReason) => `dev-history-reason-${r.toLowerCase()}`;

// Label key and tooltip of the "By" column, the login hash of another user is never displayed
export function historyAuthor(e: DeviceHistoryEntry): { label: string; tooltip?: string } {
  if (e.self) return { label: 'dev-device-ui-history-you' };
  if (e.system) return { label: 'dev-device-ui-history-system', tooltip: e.updatedBy.replace(/^system:/, '') };
  return { label: 'dev-device-ui-history-user' };
}
```

### Groups changes

```ts
// The API receives additions and removals, never the full list
export function groupsDiff(before: string[], after: string[]): DeviceGroupsUpdateBody {
  return {
    add: after.filter((g) => !before.includes(g)),
    remove: before.filter((g) => !after.includes(g)),
  };
}
```

## Client-side validation

```ts
const ICON = /^[A-Za-z0-9_:.\/-]*$/;
const VERSION = /^[A-Za-z0-9_.+: -]{0,64}$/;
const ATTR_ID = /^[A-Za-z0-9_.-]{1,64}$/;
const CONTROL = /[\u0000-\u0008\u000B\u000C\u000E-\u001F\u007F]/;

export const FIELD_ERRORS: Record<string, keyof DeviceUpdateBody> = {
  'dev-device-name-required': 'name',
  'dev-device-name-too-long': 'name',
  'dev-device-name-invalid': 'name',
  'dev-device-desc-too-long': 'description',
  'dev-device-desc-invalid': 'description',
  'dev-device-icon-invalid': 'icon',
  'dev-device-nfid-invalid': 'nearFieldId',
  'dev-device-custid-invalid': 'customerId',
  'dev-device-onbid-invalid': 'onboardingId',
  'dev-device-hwid-invalid': 'hardwareIds',
  'dev-device-hwid-dup': 'hardwareIds',
  'dev-device-hwid-too-many': 'hardwareIds',
  'dev-device-fw-invalid': 'firmwareVersion',
  'dev-device-hw-invalid': 'hardwareVersion',
  'dev-device-fuota-invalid': 'fuotaProtocolId',
  'dev-device-bat-capa-invalid': 'batteryCapacity',
  'dev-device-bat-low-invalid': 'batteryLowLevel',
  'dev-device-timezone-invalid': 'timezone',
  'dev-device-location-invalid': 'location',
  'dev-device-location-dynamic': 'location',
  'dev-device-floor-invalid': 'location',
  'dev-device-referential-invalid': 'location',
  'dev-device-billing-forbidden': 'billingGroupId',
  'dev-family-assign-forbidden': 'familyId',
  'dev-device-encrypt-no-key': 'dataEncrypted',
  'dev-device-attr-value-invalid': 'attributes',
  'dev-device-comid-used': 'communicationIds',
};

const validIdentifier = (v?: string) => !v || (v.trim().length <= 128 && !CONTROL.test(v) && !/[\n\t]/.test(v));

export function validateDevice(d: DeviceUpdateBody): Record<string, string> {
  const e: Record<string, string> = {};
  if (d.name !== undefined) {
    const n = d.name.trim();
    if (!n) e.name = 'dev-device-name-required';
    else if (n.length > 100) e.name = 'dev-device-name-too-long';
    else if (CONTROL.test(n) || n.includes('\n')) e.name = 'dev-device-name-invalid';
  }
  if (d.description !== undefined && d.description.trim().length > 2000) e.description = 'dev-device-desc-too-long';
  if (d.icon !== undefined && (d.icon.length > 64 || !ICON.test(d.icon))) e.icon = 'dev-device-icon-invalid';
  if (!validIdentifier(d.nearFieldId)) e.nearFieldId = 'dev-device-nfid-invalid';
  if (!validIdentifier(d.customerId)) e.customerId = 'dev-device-custid-invalid';
  if (!validIdentifier(d.onboardingId)) e.onboardingId = 'dev-device-onbid-invalid';
  if (d.hardwareIds?.some((h) => !ATTR_ID.test(h.type.trim()) || !h.id.trim() || !validIdentifier(h.id))) e.hardwareIds = 'dev-device-hwid-invalid';
  if (d.firmwareVersion !== undefined && !VERSION.test(d.firmwareVersion.trim())) e.firmwareVersion = 'dev-device-fw-invalid';
  if (d.hardwareVersion !== undefined && !VERSION.test(d.hardwareVersion.trim())) e.hardwareVersion = 'dev-device-hw-invalid';
  if (d.batteryCapacity !== undefined && (!Number.isInteger(d.batteryCapacity) || d.batteryCapacity < 0)) e.batteryCapacity = 'dev-device-bat-capa-invalid';
  if (d.batteryLowLevel !== undefined && (!Number.isInteger(d.batteryLowLevel) || d.batteryLowLevel < 0)) e.batteryLowLevel = 'dev-device-bat-low-invalid';
  if (d.timezone !== undefined && d.timezone !== 'UTC' && !Intl.supportedValuesOf('timeZone').includes(d.timezone)) e.timezone = 'dev-device-timezone-invalid';
  if (d.location) {
    const l = d.location;
    const nearZero = Math.abs(l.latitude) < 0.01 && Math.abs(l.longitude) < 0.01;
    if (l.latitude < -90 || l.latitude > 90 || l.longitude < -180 || l.longitude > 180 || nearZero
      || (l.altitude ?? 0) < -1000 || (l.altitude ?? 0) > 100000 || (l.accuracy ?? 0) < 0 || (l.accuracy ?? 0) > 1000000) {
      e.location = 'dev-device-location-invalid';
    }
    if ((l.floor ?? '').trim().length > 64 || CONTROL.test(l.floor ?? '')) e.location = 'dev-device-floor-invalid';
    if ((l.referential ?? '').trim().length > 128 || CONTROL.test(l.referential ?? '')) e.location = 'dev-device-referential-invalid';
  }
  for (const a of d.attributes ?? []) {
    if (!ATTR_ID.test(a.type)) e.attributes = 'dev-device-attr-type-invalid';
    for (const kv of a.params) {
      if (!ATTR_ID.test(kv.key)) e.attributes = 'dev-device-attr-key-invalid';
      if (!isObfuscated(kv) && kv.values.some((v) => v.length > 256 || v.startsWith(ENCRYPTED_PREFIX))) e.attributes = 'dev-device-attr-value-invalid';
    }
  }
  return e;
}
```

## Building the update body

Send only what changed, per tab. Lists are compared as JSON and sent whole when different.

```ts
const SCALARS: (keyof DeviceUpdateBody & keyof DeviceResponse)[] = [
  'nearFieldId', 'customerId', 'onboardingId', 'familyId', 'name', 'description', 'icon',
  'firmwareVersion', 'hardwareVersion', 'batteryType', 'batteryCapacity', 'batteryLowLevel',
  'timezone', 'billingGroupId', 'dynamicLocation', 'dataEncrypted',
];
const LISTS: (keyof DeviceUpdateBody & keyof DeviceResponse)[] = ['hardwareIds', 'attributes', 'communicationIds'];

export function buildUpdateBody(original: DeviceResponse, edited: DeviceResponse, staticLocation?: DeviceLocationBody): DeviceUpdateBody {
  const body: DeviceUpdateBody = {};
  for (const k of SCALARS) {
    const a = original[k] ?? '';
    const b = edited[k] ?? '';
    if (a !== b) (body as any)[k] = typeof b === 'string' ? b.trim() : b;
  }
  for (const k of LISTS) {
    if (JSON.stringify(original[k] ?? []) !== JSON.stringify(edited[k] ?? [])) (body as any)[k] = edited[k];
  }
  // The static location is only sent when the location is not dynamic
  if (staticLocation && !edited.dynamicLocation) body.location = staticLocation;
  // fuotaProtocolId is displayed greyed: never sent from the page
  return body;
}
```

## Save flow

```ts
async function save(tabFields: (keyof DeviceUpdateBody)[]) {
  const full = buildUpdateBody(original.value, edited.value, staticLocation.value);
  const body = Object.fromEntries(Object.entries(full).filter(([k]) => tabFields.includes(k as keyof DeviceUpdateBody)));
  if (Object.keys(body).length === 0) return;
  const errors = validateDevice(body);
  if (Object.keys(errors).length) { fieldErrors.value = errors; return; }
  if (body.dataEncrypted !== undefined && !(await confirm(t('dev-device-ui-encryption-confirm')))) return;
  try {
    const r = await useDeviceApi().update(original.value.id, body);
    original.value = structuredClone(r);
    edited.value = structuredClone(r);
    toast.add({ title: t('dev-device-ui-saved'), color: 'success' });
  } catch (err: any) {
    const slug = err?.data?.message ?? 'dev-device-ui-error-unknown';
    const field = FIELD_ERRORS[slug];
    if (field) fieldErrors.value = { [field]: slug };
    else toast.add({ title: t(slug), color: 'error' });
  }
}

async function removeDevice() {
  // Confirmation: the user types the device name
const typed = await promptText(t('dev-device-ui-delete-confirm', { name: original.value.name }));
if (typed !== original.value.name) return;
const r = await useDeviceApi().remove(original.value.id);
toast.add({ title: t(r.message), color: 'success' });
await navigateTo('/devices');
}
```
