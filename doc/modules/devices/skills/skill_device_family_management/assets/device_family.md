## Implementation guide for the device family management feature

## Data structures

```typescript
/** Visibility of a family */
export type DeviceFamilyScope = 'personal' | 'shared' | 'public';

/** Type of a data field, 'integer' and 'double' are numeric */
export type DeviceFamilyFieldType = 'string' | 'integer' | 'double' | 'boolean';

/** Decoder type, only 'object' is implemented */
export type DeviceFamilyDecoderType = 'object' | 'javascript' | 'yaml_std';

/** Aggregation value, see the /aggregations catalog for labels and constraints */
export type DeviceFamilyAggregationValue =
    'none' | 'sum' | 'avg_min_max' | 'min' | 'max' | 'count' | 'count_distinct'
    | 'first' | 'last' | 'increase' | 'counter' | 'compact';

/** One field of the data model */
export interface DevFamilyField {
    /** Field name in the decoded data, unique in the family, ^[A-Za-z0-9_-]+$ */
    name: string;
    /** Free text description */
    description: string;
    type: DeviceFamilyFieldType;
    /** True when the field is a list of values of this type */
    isArray: boolean;
    /** Unit value from the /units catalog (case-sensitive), 'none' when no unit */
    unit: string;
    /** When true, frames without this field are rejected */
    isMandatory: boolean;
    aggregation: DeviceFamilyAggregationValue;
    /** Values stored encrypted with the device key; chosen when the field is created, never on a boolean field */
    encrypted: boolean;
    /** Device characteristic: its last value is kept in the device, the unit gives the characteristic (battery, position) */
    isDeviceCharacteristic: boolean;
}

/** Decoder configuration */
export interface DevFamilyDecoder {
    type: DeviceFamilyDecoderType;
}

/** Classification, values are normalized to lower case by the backend */
export interface DevFamilyHierarchy {
    /** Required */
    vendor: string;
    /** Sensor types, 0 to 10 */
    type: string[];
    model: string;
    version: string;
}

/** A group the family is shared with, name resolved by the backend */
export interface DeviceFamilyGroup {
    shortId: string;
    name: string;
}

/** Full device family, returned by GET /{id}, POST and PUT */
/** Battery types, JSON values as is (upper case), labels in BATTERY_TYPE_LABELS */
export const BATTERY_TYPES = [
    'LITHIUM_POLYMER_3V7', 'LITHIUM_POLYMER_7V4', 'LITHIUM_ION_3V0', 'LITHIUM_ION_3V6',
    'NIMH_1V2', 'NIMH_2V4', 'NIMH_3V6', 'NIMH_4V8', 'UNKNOWN_BATTERY_TYPE', 'MAINS_POWERED',
] as const;
export type DeviceBatType = typeof BATTERY_TYPES[number];

/** i18n label key of each battery type */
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

/** No battery: the device is powered by the mains, capacity and low level are meaningless (forced to 0 by the backend) */
export const isMainsPowered = (t: DeviceBatType | null | undefined) => t === 'MAINS_POWERED';

/** Device attribute: a type with key / values parameters */
export interface DevAttribute {
    type: string;
    params: { key: string; values: string[] }[];
}

export interface DeviceFamily {
    /** Technical id, never displayed */
    id: string;
    /** Structure version */
    version: number;
    scope: DeviceFamilyScope;
    /** Group shortIds ('shared' only). For a non-editable family, only the groups the user can see */
    sharedWith: string[];
    /** Group shortIds with their names, same visibility rule as sharedWith */
    sharedGroups: DeviceFamilyGroup[];
    /** Owner login (hash), not to be displayed */
    owner: string;
    /** True when the user can modify / delete it (owner or god admin) */
    editable: boolean;
    name: string;
    description: string;
    icon: string;
    dataStruct: DevFamilyField[];
    decoder: DevFamilyDecoder;
    tags: string[];
    hierarchy: DevFamilyHierarchy;
    /** Device defaults, copied into the devices when the family is assigned */
    batteryType: DeviceBatType;
    /** mAh, 0 when unknown */
    batteryCapacity: number;
    /** mV, 0 for the default of the battery type */
    batteryLowLevel: number;
    /** Forced to true by the front-end when a position device characteristic exists (syncDynamicLocation) */
    dynamicLocation: boolean;
    dataEncrypted: boolean;
    /** Optional attributes added to every device of the family */
    attributes: DevAttribute[];
    /** IANA timezone of the devices (Europe/Paris, UTC), used for the aggregations on the local time */
    timezone: string;
    creationOnMs: number;
    updateOnMs: number;
}

/** Light family description, element of the search result */
export interface DeviceFamilyListElement {
    id: string;
    scope: DeviceFamilyScope;
    editable: boolean;
    name: string;
    description: string;
    icon: string;
    tags: string[];
    hierarchy: DevFamilyHierarchy;
    sharedGroups: DeviceFamilyGroup[];
    updateOnMs: number;
}

/** One page of search result */
export interface DeviceFamilyList {
    families: DeviceFamilyListElement[];
    /** 0-based page index */
    page: number;
    /** Page size actually applied (capped by the server) */
    size: number;
    /** Total number of matching families */
    total: number;
}

/** Creation body */
export interface DeviceFamilyCreateBody {
    scope: DeviceFamilyScope;
    /** Required for 'shared', must be empty otherwise */
    sharedWith: string[];
    name: string;
    description: string;
    icon: string;
    dataStruct: DevFamilyField[];
    decoder: DevFamilyDecoder;
    tags: string[];
    hierarchy: DevFamilyHierarchy;
    /** Device defaults, copied into the devices when the family is assigned */
    batteryType: DeviceBatType;
    /** mAh, 0 when unknown */
    batteryCapacity: number;
    /** mV, 0 for the default of the battery type */
    batteryLowLevel: number;
    /** Forced to true by the front-end when a position device characteristic exists (syncDynamicLocation) */
    dynamicLocation: boolean;
    dataEncrypted: boolean;
    /** Optional attributes added to every device of the family */
    attributes: DevAttribute[];
    /** IANA timezone of the devices (Europe/Paris, UTC), used for the aggregations on the local time */
    timezone: string;
}

/** Update body: a null / missing field is left unchanged, a list replaces the stored one */
export type DeviceFamilyUpdateBody = Partial<{ [K in keyof DeviceFamilyCreateBody]: DeviceFamilyCreateBody[K] | null }>;

/** Search body, empty / null criteria are ignored */
export interface DeviceFamilySearchBody {
    scope?: DeviceFamilyScope | null;
    vendor?: string | null;
    type?: string | null;
    model?: string | null;
    version?: string | null;
    /** All tags are required (AND) */
    tags?: string[];
    /** Case-insensitive partial match on the name */
    name?: string | null;
    page: number;
    size: number;
}

/** Unit catalog */
export interface DeviceFamilyUnit {
    /** Value to store in DevFamilyField.unit (case-sensitive) */
    value: string;
    /** i18n key of the unit name */
    slug: string;
    /** i18n key of the unit detailed description */
    'note-detail': string;
}

export interface DeviceFamilyUnitCategory {
    /** Category value, e.g. 'temperature', usable as ?category= filter */
    category: string;
    /** i18n key of the category name */
    slug: string;
    units: DeviceFamilyUnit[];
}

/** Aggregation catalog */
export interface DeviceFamilyAggregation {
    value: DeviceFamilyAggregationValue;
    slug: string;
    'note-detail': string;
    /** Only usable with 'integer' / 'double' fields */
    numericOnly: boolean;
    /** Usable on array fields */
    arrayCompatible: boolean;
}

/** Group tree returned by GET /users/1.0/groups */
export interface GroupHierarchy {
    shortId: string;
    name: string;
    description: string;
    children: GroupHierarchy[];
    /** Roles given by an ACL on this group, if any */
    roles: string[];
    alertGroup: boolean;
}

/** Error body of every API */
export interface ActionResult {
    status: string;
    /** i18n slug */
    message: string;
}
```

## API client

The example uses `$fetch` (Nuxt / ofetch). `apiBase` and `authHeaders()` come from the application's existing API
plugin. `204` responses have no body: `$fetch.raw` is used to tell them apart.

```typescript
const BASE = '/devices/1.0/family';

/** Return the body, or the given default when the server answers 204 No Content */
async function getOrEmpty<T>(url: string, query: Record<string, any>, empty: T): Promise<T> {
    const res = await $fetch.raw<T>(apiBase + url, { method: 'GET', query: cleanQuery(query), headers: authHeaders() });
    return res.status === 204 || res._data == null ? empty : res._data;
}

/** Remove empty values so they are not sent as criteria */
function cleanQuery(q: Record<string, any>): Record<string, any> {
    const r: Record<string, any> = {};
    for (const k of Object.keys(q)) {
        if (q[k] !== null && q[k] !== undefined && q[k] !== '') r[k] = q[k];
    }
    return r;
}

export const deviceFamilyApi = {

    create: (body: DeviceFamilyCreateBody) =>
        $fetch<DeviceFamily>(apiBase + BASE, { method: 'POST', body, headers: authHeaders() }),

    update: (id: string, body: DeviceFamilyUpdateBody) =>
        $fetch<DeviceFamily>(apiBase + BASE + '/' + encodeURIComponent(id), { method: 'PUT', body, headers: authHeaders() }),

    remove: (id: string) =>
        $fetch<ActionResult>(apiBase + BASE + '/' + encodeURIComponent(id), { method: 'DELETE', headers: authHeaders() }),

    get: (id: string) =>
        $fetch<DeviceFamily>(apiBase + BASE + '/' + encodeURIComponent(id), { method: 'GET', headers: authHeaders() }),

    /** 204 is converted into an empty page */
    async search(body: DeviceFamilySearchBody): Promise<DeviceFamilyList> {
        const res = await $fetch.raw<DeviceFamilyList>(apiBase + BASE + '/search', { method: 'POST', body, headers: authHeaders() });
        if (res.status === 204 || res._data == null) return { families: [], page: body.page, size: body.size, total: 0 };
        return res._data;
    },

    vendors: () => getOrEmpty<string[]>(BASE + '/hierarchy/vendors', {}, []),
    types: (vendor?: string) => getOrEmpty<string[]>(BASE + '/hierarchy/types', { vendor }, []),
    models: (vendor?: string, type?: string) => getOrEmpty<string[]>(BASE + '/hierarchy/models', { vendor, type }, []),
    versions: (vendor?: string, type?: string, model?: string) =>
        getOrEmpty<string[]>(BASE + '/hierarchy/versions', { vendor, type, model }, []),
    tags: (prefix?: string, vendor?: string, type?: string, model?: string) =>
        getOrEmpty<string[]>(BASE + '/tags', { prefix, vendor, type, model }, []),

    units: (category?: string) =>
        $fetch<DeviceFamilyUnitCategory[]>(apiBase + BASE + '/units', { method: 'GET', query: cleanQuery({ category }), headers: authHeaders() }),
    aggregations: () =>
        $fetch<DeviceFamilyAggregation[]>(apiBase + BASE + '/aggregations', { method: 'GET', headers: authHeaders() }),

    groups: () =>
        $fetch<GroupHierarchy[]>(apiBase + '/users/1.0/groups', { method: 'GET', headers: authHeaders() }),
};

/**
 * Extract the i18n slug of an API error, 'dev-family-ui-error-generic' when there is none.
 * Keep the HTTP status too (e.response.status): the error body does not always carry it and the pages need it
 * (403 → back to the list, 404 → "not found" view). A timeout (AbortController) maps to a "backend timeout" message.
 */
export function apiErrorSlug(e: any): string {
    return e?.data?.message ?? 'dev-family-ui-error-generic';
}
```

## Helpers

```typescript
const NUMERIC_TYPES: DeviceFamilyFieldType[] = ['integer', 'double'];

/** Aggregations usable for a field, according to its type and array flag */
export function allowedAggregations(
    catalog: DeviceFamilyAggregation[], type: DeviceFamilyFieldType, isArray: boolean
): DeviceFamilyAggregation[] {
    return catalog.filter(a =>
        (!a.numericOnly || NUMERIC_TYPES.includes(type)) && (!isArray || a.arrayCompatible));
}

/** Call after a type / array change: returns true when the aggregation had to be reset */
export function fixAggregation(field: DevFamilyField, catalog: DeviceFamilyAggregation[]): boolean {
    if (allowedAggregations(catalog, field.type, field.isArray).some(a => a.value === field.aggregation)) return false;
    field.aggregation = 'none';
    return true;
}

/** Position fields (unit latitude / longitude / accuracy_meter) whose compact aggregation is not paired:
 *  returns the fields to set to 'compact' to keep the position as one element (empty = nothing to warn).
 *  Warning only ('dev-family-ui-position-compact-pair', action 'dev-family-ui-position-compact-fix'), not blocking. */
export function positionCompactMismatch(fields: DevFamilyField[]): DevFamilyField[] {
    const pos = fields.filter(f => ['latitude', 'longitude', 'accuracy_meter'].includes(f.unit) && !f.isArray);
    const latLon = pos.filter(f => f.unit !== 'accuracy_meter');
    if (!latLon.some(f => f.aggregation === 'compact')) return [];
    return pos.filter(f => f.aggregation !== 'compact');
}

/** Find a unit and its category in the cached catalog (for the label of the selected value) */
export function findUnit(catalog: DeviceFamilyUnitCategory[], value: string) {
    for (const c of catalog) {
        const u = c.units.find(x => x.value === value);
        if (u) return { category: c, unit: u };
    }
    return null;
}

/** Options for a grouped select: one group per category, translated labels */
export function unitSelectGroups(catalog: DeviceFamilyUnitCategory[], t: (k: string) => string) {
    return catalog.map(c => ({
        label: t(c.slug),
        items: c.units.map(u => ({ value: u.value, label: t(u.slug), description: t(u['note-detail']) })),
    }));
}

/** One line hierarchy for the list table: vendor / types / model / version */
export function formatHierarchy(h: DevFamilyHierarchy): string {
    return [h.vendor, (h.type ?? []).join(', '), h.model, h.version].filter(v => v && v.length > 0).join(' / ');
}

/** Remove the personal virtual groups ('user_' prefix) from the group tree, keeping their children */
export function shareableGroups(tree: GroupHierarchy[]): GroupHierarchy[] {
    const res: GroupHierarchy[] = [];
    for (const g of tree) {
        const children = shareableGroups(g.children ?? []);
        if (g.shortId.startsWith('user_')) res.push(...children);
        else res.push({ ...g, children });
    }
    return res;
}

/** Display name of a shared group: tree first, then the name sent by the backend, then the id */
export function groupName(shortId: string, tree: GroupHierarchy[], sharedGroups: DeviceFamilyGroup[]): string {
    const walk = (nodes: GroupHierarchy[]): string | null => {
        for (const n of nodes) {
            if (n.shortId === shortId) return n.name;
            const c = walk(n.children ?? []);
            if (c) return c;
        }
        return null;
    };
    return walk(tree) ?? sharedGroups.find(g => g.shortId === shortId)?.name ?? shortId;
}

/** Card of the form where an API error slug must be displayed */
export function errorCard(slug: string): 'general' | 'classification' | 'sharing' | 'model' | 'decoder' | 'toast' {
    if (/^dev-family-(name|desc|icon)-/.test(slug)) return 'general';
    if (/^dev-family-(vendor|hierarchy|tag)-|^dev-family-too-many-(types|tags)$/.test(slug)) return 'classification';
    // Sharing rights errors (group / shared / public forbidden) stay in the card: leaving the page would lose the edits
    if (/^dev-family-(scope|shared|group|public)-/.test(slug)) return 'sharing';
    if (/^dev-family-field-|^dev-family-too-many-fields$/.test(slug)) return 'model';
    if (/^dev-family-decoder-/.test(slug)) return 'decoder';
    return 'toast';
}
```

## Client-side validation

```typescript
const TOKEN = /^[a-z0-9][a-z0-9 _.+\/-]*$/;
const FIELD_NAME = /^[A-Za-z0-9_-]+$/;
const ICON = /^[A-Za-z0-9_:.\/-]*$/;

/**
 * Normalize like the backend does for vendor / type / model / version / tag. The backend only accepts ASCII:
 * accents are removed and apostrophes become spaces so 'Température' or "qualité de l'air" are accepted.
 */
export const normalizeToken = (s: string | null | undefined) => (s ?? '')
    .normalize('NFD').replace(/[̀-ͯ]/g, '')
    .replace(/['’]/g, ' ')
    .trim().toLowerCase().replace(/\s+/g, ' ');

/** Normalized list, without empty values nor duplicates (types, tags) */
export const normalizeTokens = (list: (string | null | undefined)[] | null | undefined) =>
    [...new Set((list ?? []).map(normalizeToken).filter(x => x))];

/** Device attribute type and key */
const ATTRIBUTE_ID = /^[A-Za-z0-9_.-]{1,64}$/;

/** Returns a map input-key → i18n slug, empty when the form is valid */
export function validateFamily(f: DeviceFamilyCreateBody): Record<string, string> {
    const e: Record<string, string> = {};
    const name = (f.name ?? '').trim();
    if (!name) e.name = 'dev-family-name-required';
    else if (name.length > 100) e.name = 'dev-family-name-too-long';
    else if (/[\r\n]/.test(name)) e.name = 'dev-family-name-invalid';
    if ((f.description ?? '').length > 2000) e.description = 'dev-family-desc-too-long';
    if ((f.icon ?? '').length > 64 || !ICON.test(f.icon ?? '')) e.icon = 'dev-family-icon-invalid';

    const vendor = normalizeToken(f.hierarchy.vendor);
    if (!vendor) e.vendor = 'dev-family-vendor-required';
    for (const [k, v] of [['vendor', vendor], ['model', normalizeToken(f.hierarchy.model)], ['version', normalizeToken(f.hierarchy.version)]]) {
        if (v && v.length > 64) e[k] = 'dev-family-hierarchy-too-long';
        else if (v && !TOKEN.test(v)) e[k] = 'dev-family-hierarchy-invalid';
    }
    const types = [...new Set((f.hierarchy.type ?? []).map(normalizeToken).filter(t => t))];
    if (types.length > 10) e.types = 'dev-family-too-many-types';
    if (types.some(t => t.length > 64 || !TOKEN.test(t))) e.types = 'dev-family-hierarchy-invalid';

    const tags = [...new Set((f.tags ?? []).map(normalizeToken).filter(t => t))];
    if (tags.length > 20) e.tags = 'dev-family-too-many-tags';
    if (tags.some(t => t.length > 32)) e.tags = 'dev-family-tag-too-long';
    else if (tags.some(t => !TOKEN.test(t))) e.tags = 'dev-family-tag-invalid';

    if (f.scope === 'shared') {
        if (!f.sharedWith?.length) e.sharedWith = 'dev-family-shared-empty';
        else if (f.sharedWith.length > 20) e.sharedWith = 'dev-family-shared-too-many';
        else if (f.sharedWith.some(g => g.startsWith('user_'))) e.sharedWith = 'dev-family-group-virtual';
    }

    if ((f.dataStruct ?? []).length > 200) e.dataStruct = 'dev-family-too-many-fields';
    const seen = new Set<string>();
    f.dataStruct.forEach((d, i) => {
        const n = (d.name ?? '').trim();
        if (!n) e['field.' + i + '.name'] = 'dev-family-field-name-required';
        else if (n.length > 64) e['field.' + i + '.name'] = 'dev-family-field-name-long';
        else if (!FIELD_NAME.test(n)) e['field.' + i + '.name'] = 'dev-family-field-name-invalid';
        else if (seen.has(n)) e['field.' + i + '.name'] = 'dev-family-field-name-dup';
        seen.add(n);
        if ((d.description ?? '').length > 500) e['field.' + i + '.description'] = 'dev-family-field-desc-long';
        if (!d.type) e['field.' + i + '.type'] = 'dev-family-field-type-invalid';
        if (d.encrypted && d.type === 'boolean') e['field.' + i + '.encrypted'] = 'dev-family-field-encrypt-type';
        if (d.isDeviceCharacteristic) {
            const k = 'field.' + i + '.isDeviceCharacteristic';
            if (!NUMERIC_TYPES.includes(d.type) || d.isArray) e[k] = 'dev-family-field-char-type';
            else if (!characteristicOf(d.unit)) e[k] = 'dev-family-field-char-unit';
            else if (d.encrypted) e[k] = 'dev-family-field-char-crypt';
            else if (f.dataStruct.some((o, j) => j < i && o.isDeviceCharacteristic && characteristicOf(o.unit) === characteristicOf(d.unit)))
                e[k] = 'dev-family-field-char-dup';
        }
    });
    // A position needs both latitude and longitude
    const chars = new Set(f.dataStruct.filter(d => d.isDeviceCharacteristic).map(d => characteristicOf(d.unit)));
    if (!e.dataStruct && POSITION_CHARACTERISTICS.some(c => chars.has(c)) && !(chars.has('latitude') && chars.has('longitude')))
        e.dataStruct = 'dev-family-field-char-position';

    if (f.decoder?.type !== 'object') e.decoder = 'dev-family-decoder-not-impl';

    // Device defaults
    if (!Number.isInteger(f.batteryCapacity) || f.batteryCapacity < 0 || f.batteryCapacity > 10000000) e.batteryCapacity = 'dev-family-bat-capa-invalid';
    if (!Number.isInteger(f.batteryLowLevel) || f.batteryLowLevel < 0 || f.batteryLowLevel > 100000) e.batteryLowLevel = 'dev-family-bat-low-invalid';
    // Fixed offsets (+02:00) are refused by the backend, IANA names only
    if (f.timezone && !/^(UTC|[A-Za-z]+(\/[A-Za-z0-9_+-]+)+)$/.test(f.timezone.trim())) e.timezone = 'dev-family-timezone-invalid';
    if (f.attributes.length > 20) e.attributes = 'dev-family-attr-too-many';
    const types = new Set<string>();
    f.attributes.forEach((a, i) => {
        const type = a.type.trim();
        if (!ATTRIBUTE_ID.test(type)) e['attr.' + i + '.type'] = 'dev-family-attr-type-invalid';
        else if (types.has(type)) e['attr.' + i + '.type'] = 'dev-family-attr-type-dup';
        types.add(type);
        if (a.params.length === 0) e['attr.' + i + '.params'] = 'dev-family-attr-key-invalid';
        else if (a.params.length > 20) e['attr.' + i + '.params'] = 'dev-family-attr-params-many';
        const keys = new Set<string>();
        a.params.forEach((p, j) => {
            const key = p.key.trim();
            if (!ATTRIBUTE_ID.test(key)) e['attr.' + i + '.' + j + '.key'] = 'dev-family-attr-key-invalid';
            else if (keys.has(key)) e['attr.' + i + '.' + j + '.key'] = 'dev-family-attr-key-dup';
            keys.add(key);
            if (p.values.length > 10 || p.values.some(v => v.trim().length > 256)) e['attr.' + i + '.' + j + '.values'] = 'dev-family-attr-value-invalid';
        });
    });
    return e;
}
```

Aggregation coherence is guaranteed by `allowedAggregations` / `fixAggregation` in the editor, so no extra check is
needed before saving.

## Building the bodies

```typescript
/** Empty form for the creation mode */
export function newFamilyForm(): DeviceFamilyCreateBody {
    return {
        scope: 'personal', sharedWith: [], name: '', description: '', icon: '',
        dataStruct: [], decoder: { type: 'object' }, tags: [],
        hierarchy: { vendor: '', type: [], model: '', version: '' },
        batteryType: 'UNKNOWN_BATTERY_TYPE', batteryCapacity: 0, batteryLowLevel: 0,
        dynamicLocation: false, dataEncrypted: false, attributes: [], timezone: defaultTimezone(),
    };
}

/** Browser timezone, UTC when not available */
export function defaultTimezone(): string {
    try {
        return Intl.DateTimeFormat().resolvedOptions().timeZone || 'UTC';
    } catch {
        return 'UTC';
    }
}

/** Current offset of a timezone, like 'UTC+01:00' */
function timezoneOffset(tz: string): string {
    try {
        const part = new Intl.DateTimeFormat('en-US', { timeZone: tz, timeZoneName: 'longOffset' })
            .formatToParts(new Date()).find(p => p.type === 'timeZoneName')?.value ?? 'GMT';
        return part === 'GMT' ? 'UTC+00:00' : part.replace('GMT', 'UTC');
    } catch {
        return '';
    }
}

/** Timezone select options: IANA names supported by the browser plus UTC, grouped by region, with the current offset */
export function timezoneOptions(): { label: string; value: string; group: string }[] {
    const names: string[] = typeof Intl.supportedValuesOf === 'function' ? Intl.supportedValuesOf('timeZone') : [];
    return ['UTC', ...names.filter(n => n !== 'UTC')].map(n => ({
        value: n,
        label: `${n.replace(/_/g, ' ')} (${timezoneOffset(n)})`,
        group: n.includes('/') ? n.split('/')[0] : 'UTC',
    }));
}

/**
 * Device defaults are applied only when a device is created: in edition mode, show 'dev-family-ui-defaults-changed'
 * when one of them differs from the loaded family (existing devices keep their values).
 */
export function deviceDefaultsChanged(loaded: DeviceFamily, f: DeviceFamilyCreateBody): boolean {
    return loaded.batteryType !== f.batteryType
        || loaded.batteryCapacity !== f.batteryCapacity
        || loaded.batteryLowLevel !== f.batteryLowLevel
        || !!loaded.dynamicLocation !== f.dynamicLocation
        || !!loaded.dataEncrypted !== f.dataEncrypted
        || JSON.stringify(loaded.attributes ?? []) !== JSON.stringify(f.attributes)
        || (loaded.timezone || 'UTC') !== f.timezone;
}

/** True when the data model holds a position device characteristic (latitude or longitude) */
export function hasPositionCharacteristic(f: DeviceFamilyCreateBody): boolean {
    return f.dataStruct.some(d => d.isDeviceCharacteristic && (d.unit === 'latitude' || d.unit === 'longitude'));
}

/**
 * Dynamic location is set by the front-end: forced to true when the data model holds a position device characteristic.
 * Call after every data model change and before saving. Returns true when the toggle must be read-only.
 */
export function syncDynamicLocation(f: DeviceFamilyCreateBody): boolean {
    if (hasPositionCharacteristic(f)) {
        f.dynamicLocation = true;
        return true;
    }
    return false;
}

/** New data model row */
export function newField(): DevFamilyField {
    return { name: '', description: '', type: 'double', isArray: false, unit: 'none', isMandatory: false, aggregation: 'none', encrypted: false, isDeviceCharacteristic: false };
}

/** Device characteristic carried by a field, given by its unit */
export type DeviceCharacteristic = 'batteryVoltage' | 'batteryLevel' | 'latitude' | 'longitude' | 'altitude' | 'accuracy';

const CHARACTERISTIC_BY_UNIT: Record<string, DeviceCharacteristic> = {
    'mV': 'batteryVoltage', 'V': 'batteryVoltage', 'percent': 'batteryLevel',
    'latitude': 'latitude', 'longitude': 'longitude', 'altitude': 'altitude', 'accuracy_meter': 'accuracy',
};

const POSITION_CHARACTERISTICS: DeviceCharacteristic[] = ['latitude', 'longitude', 'altitude', 'accuracy'];

/** Display of each characteristic: label key (also the toggle tooltip) and icon */
export const CHARACTERISTIC_DISPLAY: Record<DeviceCharacteristic, { label: string; icon: string }> = {
    batteryVoltage: { label: 'dev-family-ui-char-battery-voltage', icon: 'i-lucide-battery-medium' },
    batteryLevel:   { label: 'dev-family-ui-char-battery-level',   icon: 'i-lucide-battery-medium' },
    latitude:       { label: 'dev-family-ui-char-latitude',        icon: 'i-lucide-map-pin' },
    longitude:      { label: 'dev-family-ui-char-longitude',       icon: 'i-lucide-map-pin' },
    altitude:       { label: 'dev-family-ui-char-altitude',        icon: 'i-lucide-mountain' },
    accuracy:       { label: 'dev-family-ui-char-accuracy',        icon: 'i-lucide-locate' },
};

/** Characteristic of a unit, null when the unit can't be a device characteristic */
export function characteristicOf(unit: string): DeviceCharacteristic | null {
    return CHARACTERISTIC_BY_UNIT[unit] ?? null;
}

/** The characteristic toggle is available on a single numeric field with a characteristic unit, not encrypted */
export function canBeCharacteristic(field: DevFamilyField): boolean {
    return NUMERIC_TYPES.includes(field.type) && !field.isArray && !field.encrypted && characteristicOf(field.unit) !== null;
}

/** Tooltip of the characteristic toggle */
export function characteristicTooltip(field: DevFamilyField): string {
    const c = characteristicOf(field.unit);
    return canBeCharacteristic(field) && c ? CHARACTERISTIC_DISPLAY[c].label : 'dev-family-ui-field-char-help';
}

/**
 * Call after any change of type, array, unit or encryption of a row: removes the flag when the row can no longer be
 * a characteristic, and applies the uniqueness rule when the unit changed the characteristic
 */
export function fixCharacteristic(rows: DevFamilyField[], field: DevFamilyField, notify: (slug: string) => void): void {
    if (!field.isDeviceCharacteristic) return;
    if (!canBeCharacteristic(field)) {
        field.isDeviceCharacteristic = false;
        notify('dev-family-ui-field-char-reset');
        return;
    }
    setCharacteristic(rows, field, notify);
}

/** Call when the toggle is turned on: only one field per characteristic in the family */
export function setCharacteristic(rows: DevFamilyField[], field: DevFamilyField, notify: (slug: string) => void): void {
    if (!canBeCharacteristic(field)) return;
    const c = characteristicOf(field.unit);
    for (const o of rows) {
        if (o !== field && o.isDeviceCharacteristic && characteristicOf(o.unit) === c) {
            o.isDeviceCharacteristic = false;
            notify('dev-family-ui-field-char-moved');
        }
    }
    field.isDeviceCharacteristic = true;
}

/** Suggest the flag on a row named like a battery or position value (highlight only, never set automatically) */
export function suggestCharacteristic(field: DevFamilyField): boolean {
    return !field.isDeviceCharacteristic && canBeCharacteristic(field)
        && /^(v?bat|battery|lat|lon|lng|alt)/i.test(field.name.trim());
}

/**
 * Names of the fields of the saved family (edition mode), computed once when the family is loaded:
 * savedNames = new Set(family.dataStruct.map(d => d.name)). Empty in creation mode.
 */
export type SavedNames = Set<string>;

/**
 * The encryption flag is chosen when the field is created (new family, or field added during an edition), never on
 * a boolean field. A field already saved keeps its flag: its toggle is read-only.
 */
export function canEditEncryption(mode: 'create' | 'edit' | 'view', field: DevFamilyField, savedNames: SavedNames): boolean {
    if (mode === 'view' || field.type === 'boolean' || field.isDeviceCharacteristic) return false;
    return !savedNames.has(field.name.trim());
}

/** Call when the type of a row changes: a boolean field can't be encrypted */
export function fixEncryption(field: DevFamilyField, notify: (slug: string) => void): void {
    if (field.encrypted && field.type === 'boolean') {
        field.encrypted = false;
        notify('dev-family-ui-field-encrypted-reset');
    }
}

/** Tooltip of the encryption toggle */
export function encryptionTooltip(mode: 'create' | 'edit' | 'view', field: DevFamilyField, savedNames: SavedNames): string {
    if (field.type === 'boolean') return 'dev-family-ui-field-encrypted-bool';
    if (field.isDeviceCharacteristic) return 'dev-family-ui-field-encrypted-char';
    return canEditEncryption(mode, field, savedNames) ? 'dev-family-ui-field-encrypted-help' : 'dev-family-ui-field-encrypted-locked';
}

/** A saved row renamed back to its saved name gets its saved flag back, the backend refuses any other value */
export function restoreSavedEncryption(field: DevFamilyField, saved: DevFamilyField[]): void {
    const s = saved.find(d => d.name === field.name.trim());
    if (s) field.encrypted = !!s.encrypted;
}

/** Form loaded from an existing family (edition) */
export function formFromFamily(f: DeviceFamily): DeviceFamilyCreateBody {
    return {
        scope: f.scope, sharedWith: [...(f.sharedWith ?? [])], name: f.name, description: f.description ?? '',
        icon: f.icon ?? '', dataStruct: f.dataStruct.map(d => ({ ...d, encrypted: !!d.encrypted, isDeviceCharacteristic: !!d.isDeviceCharacteristic })), decoder: { ...f.decoder },
        tags: [...(f.tags ?? [])],
        hierarchy: { ...f.hierarchy, type: [...(f.hierarchy.type ?? [])] },
        batteryType: f.batteryType ?? 'UNKNOWN_BATTERY_TYPE', batteryCapacity: f.batteryCapacity ?? 0,
        batteryLowLevel: f.batteryLowLevel ?? 0, dynamicLocation: !!f.dynamicLocation, dataEncrypted: !!f.dataEncrypted,
        attributes: (f.attributes ?? []).map(a => ({ type: a.type, params: a.params.map(p => ({ key: p.key, values: [...p.values] })) })),
        timezone: f.timezone || 'UTC',
    };
}

/**
 * Body of the create and update calls: every field is sent (the server checks the rights again only for what
 * changed), groups only for a shared family, trimmed field names, normalized classification.
 */
export function bodyFromForm(f: DeviceFamilyCreateBody): DeviceFamilyCreateBody & DeviceFamilyUpdateBody {
    return {
        ...f,
        name: f.name.trim(),
        hierarchy: {
            vendor: normalizeToken(f.hierarchy.vendor),
            type: normalizeTokens(f.hierarchy.type),
            model: normalizeToken(f.hierarchy.model),
            version: normalizeToken(f.hierarchy.version),
        },
        tags: normalizeTokens(f.tags),
        sharedWith: f.scope === 'shared' ? [...f.sharedWith] : [],
        dataStruct: f.dataStruct.map(d => ({ ...d, name: d.name.trim() })),
        dynamicLocation: hasPositionCharacteristic(f) || f.dynamicLocation,
        timezone: (f.timezone ?? '').trim() || 'UTC',
        attributes: f.attributes.map(a => ({
            type: a.type.trim(),
            params: a.params.map(p => ({ key: p.key.trim(), values: p.values.map(v => v.trim()) })),
        })),
    };
}
```

## Save flow

```typescript
async function save() {
    errors.value = validateFamily(form.value);
    if (Object.keys(errors.value).length > 0) return;
    saving.value = true;
    try {
        if (isCreation.value) {
            const created = await deviceFamilyApi.create(bodyFromForm(form.value));
            toast.add({ title: t('dev-family-ui-created') });
            // Same page component for /new and /{id}: the route param changes but the component is reused,
            // so the page must watch the id and reload the family (watch(familyId, loadFamily))
            await navigateTo('/devices/families/' + created.id, { replace: true });
        } else {
            const updated = await deviceFamilyApi.update(familyId.value, bodyFromForm(form.value));
            form.value = formFromFamily(updated);
            toast.add({ title: t('dev-family-ui-saved') });
        }
    } catch (e: any) {
        const slug = apiErrorSlug(e);
        if (slug === 'dev-family-update-conflict') conflictModal.value = true;            // offer to reload
        else if (e?.response?.status === 404) notFound.value = true;                     // "not found" view
        else {
            const card = errorCard(slug);
            if (card !== 'toast') cardErrors.value[card] = slug;                             // displayed in the card
            else if (e?.response?.status === 403) { toast.add({ title: t(slug), color: 'error' }); await navigateTo('/devices/families'); }
            else toast.add({ title: t(slug), color: 'error' });
        }
    } finally {
        saving.value = false;
    }
}
```

## Cascading hierarchy filters (list page)

```typescript
const criteria = reactive({ vendor: '', type: '', model: '', version: '', tags: [] as string[], name: '' });
const options = reactive({ vendors: [] as string[], types: [] as string[], models: [] as string[], versions: [] as string[] });

async function onLevelChange(level: 'vendor' | 'type' | 'model' | 'version') {
    // Clear the levels below the changed one, then reload their options
    const order = ['vendor', 'type', 'model', 'version'] as const;
    for (const l of order.slice(order.indexOf(level) + 1)) (criteria as any)[l] = '';
    const v = criteria.vendor || undefined, ty = criteria.type || undefined, m = criteria.model || undefined;
    if (level === 'vendor') options.types = await deviceFamilyApi.types(v);
    if (level === 'vendor' || level === 'type') options.models = await deviceFamilyApi.models(v, ty);
    if (level !== 'version') options.versions = await deviceFamilyApi.versions(v, ty, m);
    page.value = 0;
    await runSearch();
}
```
