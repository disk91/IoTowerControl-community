## Implementation guide for the group management feature

## Data structures

```typescript
/** Error structure returned by every API */
export interface ActionResult {
    status: string;
    message: string;          // i18n slug
}

/** One node of GET /users/1.0/groups */
export interface GroupHierarchy {
    shortId: string;          // 'user_<login>' for the personal (virtual) group
    name: string;             // i18n key for the personal group, ACL local name for an ACL head
    description: string;      // i18n key for the personal group
    alertGroup: boolean;
    defaultFamily?: string;   // '' or absent when not set
    roles: string[];          // ACL roles, only on ACL heads
    children: GroupHierarchy[];
}

/** ACL of the user profile (GET /users/1.0/profile/basic → acls) */
export interface UserAcl {
    group: string;            // group shortId
    localName: string;        // private alias of the group
    roles: string[];
}

/** Part of the user profile used by this page */
export interface UserProfileRights {
    login: string;
    roles: string[];          // global roles
    acls: UserAcl[];
}

/** POST /groups/1.0/creation */
export interface GroupCreationBody {
    name: string;
    description: string;
    parentId?: string;        // absent or '' for a root group
    alertGroup: boolean;
    defaultFamily?: string;   // absent or '' for none
}

/** PUT /groups/1.0/update/{shortId} - null / absent fields are not changed */
export interface GroupUpdateBody {
    name?: string | null;
    description?: string | null;
    alertGroup?: boolean | null;
    defaultFamily?: string | null;   // '' removes the default family
}

export type GroupOrigin = 'personal' | 'own' | 'acl';

/** Flattened node used by the page */
export interface GroupNode {
    key: string;              // path 'head/…/shortId', unique in the page
    path: string[];           // shortIds from the head to this node
    parentKey: string | null;
    depth: number;
    origin: GroupOrigin;      // origin of the head of the tree
    group: GroupHierarchy;
    canCreateSub: boolean;
    canEdit: boolean;
}

/** Device family elements used by the default family picker (device family module) */
export interface DeviceFamilyListElement {
    id: string;
    scope: 'personal' | 'shared' | 'public';
    editable: boolean;
    name: string;
    description: string;
    icon: string;
    tags: string[];
    hierarchy: { vendor: string; type: string[]; model: string; version: string };
    updateOnMs: number;
}

export interface DeviceFamilyList {
    families: DeviceFamilyListElement[];
    page: number;
    size: number;
    total: number;
}
```

## Constants

```typescript
export const ROLE_GROUP_ADMIN = 'ROLE_GROUP_ADMIN';
export const ROLE_GROUP_LADMIN = 'ROLE_GROUP_LADMIN';
export const VIRTUAL_PREFIX = 'user_';
export const NAME_MAX = 100;          // front-end limit
export const DESCRIPTION_MAX = 500;   // front-end limit
export const FAMILY_ID = /^[0-9a-fA-F]{24}$/;
```

## API client

The example uses `$fetch` (Nuxt / ofetch). `apiBase` and `authHeaders()` come from the application's existing API
plugin. `204` responses have no body: `$fetch.raw` is used to tell them apart.

```typescript
export const groupApi = {

    /** Trees of the groups accessible to the user (personal, own, ACL) */
    tree: () =>
        $fetch<GroupHierarchy[]>(apiBase + '/users/1.0/groups', { method: 'GET', headers: authHeaders() }),

    /** User profile, for the global roles and the ACLs */
    profile: () =>
        $fetch<UserProfileRights>(apiBase + '/users/1.0/profile/basic', { method: 'GET', headers: authHeaders() }),

    /** 201 on success, the response does not carry the new shortId */
    create: (body: GroupCreationBody) =>
        $fetch<ActionResult>(apiBase + '/groups/1.0/creation', { method: 'POST', body, headers: authHeaders() }),

    update: (shortId: string, body: GroupUpdateBody) =>
        $fetch<ActionResult>(apiBase + '/groups/1.0/update/' + encodeURIComponent(shortId),
            { method: 'PUT', body, headers: authHeaders() }),

    /** Default family picker: 204 is converted into an empty page */
    async searchFamilies(name: string, size = 20): Promise<DeviceFamilyList> {
        const body = { name: name.trim(), page: 0, size };
        const res = await $fetch.raw<DeviceFamilyList>(apiBase + '/devices/1.0/family/search',
            { method: 'POST', body, headers: authHeaders() });
        if (res.status === 204 || res._data == null) return { families: [], page: 0, size, total: 0 };
        return res._data;
    },

    getFamily: (id: string) =>
        $fetch<DeviceFamilyListElement>(apiBase + '/devices/1.0/family/' + encodeURIComponent(id),
            { method: 'GET', headers: authHeaders() }),
};

/** i18n slug of an API error, 'groups-ui-error-generic' when there is none */
export function apiErrorSlug(e: any): string {
    return e?.data?.message ?? 'groups-ui-error-generic';
}

/** HTTP status of an API error, 0 for a network error */
export function apiErrorStatus(e: any): number {
    return e?.response?.status ?? e?.statusCode ?? 0;
}
```

## Helpers

### Origin of a tree and rights

```typescript
/** Origin of a head: personal (virtual group), ACL (in profile.acls) or own group */
export function headOrigin(head: GroupHierarchy, profile: UserProfileRights): GroupOrigin {
    if (head.shortId.startsWith(VIRTUAL_PREFIX)) return 'personal';
    if (profile.acls?.some(a => a.group === head.shortId)) return 'acl';
    return 'own';
}

/**
 * Roles giving the right to manage the groups of a tree:
 * - own group: the global roles of the user
 * - ACL: the roles of the ACL only
 * - personal group: none (not modifiable, sub-groups refused by default)
 */
export function headRoles(head: GroupHierarchy, origin: GroupOrigin, profile: UserProfileRights): string[] {
    switch (origin) {
        case 'own': return profile.roles ?? [];
        case 'acl': return profile.acls.find(a => a.group === head.shortId)?.roles ?? head.roles ?? [];
        default: return [];
    }
}

export function isGroupManager(roles: string[]): boolean {
    return roles.includes(ROLE_GROUP_ADMIN) || roles.includes(ROLE_GROUP_LADMIN);
}

/** Root group creation is reserved to the global ROLE_GROUP_ADMIN */
export function canCreateRoot(profile: UserProfileRights): boolean {
    return (profile.roles ?? []).includes(ROLE_GROUP_ADMIN);
}
```

### Flatten the trees and compute the rights

A `shortId` can appear several times: the key is the path. The rights of a `shortId` are the union of the rights of all
its occurrences, so they are computed in a second pass.

```typescript
export function flattenTrees(trees: GroupHierarchy[], profile: UserProfileRights): GroupNode[] {
    const nodes: GroupNode[] = [];
    const manageable = new Set<string>();     // shortIds manageable through at least one head

    const visit = (g: GroupHierarchy, path: string[], parentKey: string | null, origin: GroupOrigin, manager: boolean) => {
        // Protection against a loop in corrupted data
        if (path.includes(g.shortId)) return;
        const p = [...path, g.shortId];
        const key = p.join('/');
        if (manager) manageable.add(g.shortId);
        nodes.push({ key, path: p, parentKey, depth: p.length - 1, origin, group: g, canCreateSub: false, canEdit: false });
        for (const c of g.children ?? []) visit(c, p, key, origin, manager);
    };

    for (const head of trees) {
        const origin = headOrigin(head, profile);
        visit(head, [], null, origin, isGroupManager(headRoles(head, origin, profile)));
    }

    // Second pass: a group manageable through one head is manageable everywhere it appears
    for (const n of nodes) {
        const virtual = n.group.shortId.startsWith(VIRTUAL_PREFIX);
        n.canEdit = !virtual && manageable.has(n.group.shortId);
        n.canCreateSub = !virtual && manageable.has(n.group.shortId);
    }
    return nodes;
}

/** Display name: translate the personal group keys */
export function groupLabel(g: GroupHierarchy, t: (k: string) => string): string {
    return g.shortId.startsWith(VIRTUAL_PREFIX) ? t('groups.' + g.name) : g.name;
}

export function groupDescription(g: GroupHierarchy, t: (k: string) => string): string {
    return g.shortId.startsWith(VIRTUAL_PREFIX) ? t('groups.' + g.description) : (g.description ?? '');
}

/** Human readable path of a node, used as parent label in the creation form */
export function nodePathLabel(node: GroupNode, byKey: Map<string, GroupNode>, t: (k: string) => string): string {
    const labels: string[] = [];
    let cur: GroupNode | undefined = node;
    while (cur) {
        labels.unshift(groupLabel(cur.group, t));
        cur = cur.parentKey ? byKey.get(cur.parentKey) : undefined;
    }
    return labels.join(' / ');
}

/** Client-side filter: matching nodes and their ancestors stay visible */
export function filterKeys(nodes: GroupNode[], text: string, t: (k: string) => string): Set<string> {
    const q = text.trim().toLowerCase();
    const visible = new Set<string>();
    if (!q) { nodes.forEach(n => visible.add(n.key)); return visible; }
    const byKey = new Map(nodes.map(n => [n.key, n]));
    for (const n of nodes) {
        if (!groupLabel(n.group, t).toLowerCase().includes(q)) continue;
        let cur: GroupNode | undefined = n;
        while (cur) { visible.add(cur.key); cur = cur.parentKey ? byKey.get(cur.parentKey) : undefined; }
    }
    return visible;
}
```

## Client-side validation

```typescript
export interface GroupForm {
    name: string;
    description: string;
    alertGroup: boolean;
    defaultFamily: string;    // '' for none
}

/** Return a map field → i18n slug, empty when valid */
export function validateForm(f: GroupForm, nameRequired = true): Record<string, string> {
    const errors: Record<string, string> = {};
    const name = f.name.trim();
    if (nameRequired && name.length === 0) errors.name = 'groups-ui-error-name-required';
    if (name.length > NAME_MAX) errors.name = 'groups-ui-error-name-too-long';
    if ((f.description ?? '').length > DESCRIPTION_MAX) errors.description = 'groups-ui-error-description-too-long';
    if (f.defaultFamily && !FAMILY_ID.test(f.defaultFamily)) errors.defaultFamily = 'groups-default-family-invalid';
    return errors;
}
```

## Building the bodies

```typescript
export function buildCreationBody(f: GroupForm, parent: GroupNode | null): GroupCreationBody {
    return {
        name: f.name.trim(),
        description: (f.description ?? '').trim(),
        parentId: parent ? parent.group.shortId : '',
        alertGroup: f.alertGroup,
        defaultFamily: f.defaultFamily || '',
    };
}

/** Initial form values of a node; an ACL head starts with an empty name (its node name is the user's alias) */
export function formFromNode(n: GroupNode, isAclHead: boolean): GroupForm {
    return {
        name: isAclHead ? '' : n.group.name,
        description: n.group.description ?? '',
        alertGroup: n.group.alertGroup,
        defaultFamily: n.group.defaultFamily ?? '',
    };
}

/** Only the changed fields, null when nothing changed */
export function buildUpdateBody(initial: GroupForm, f: GroupForm, isAclHead: boolean): GroupUpdateBody | null {
    const body: GroupUpdateBody = {};
    const name = f.name.trim();
    if (isAclHead ? name.length > 0 : name !== initial.name) body.name = name;
    if (f.description !== initial.description) body.description = f.description.trim();
    if (f.alertGroup !== initial.alertGroup) body.alertGroup = f.alertGroup;
    if (f.defaultFamily !== initial.defaultFamily) body.defaultFamily = f.defaultFamily || '';
    return Object.keys(body).length === 0 ? null : body;
}
```

## Save flow

```typescript
const FAMILY_SLUGS = ['groups-default-family-invalid', 'groups-default-family-unknown', 'groups-default-family-refused'];
const RELOAD_SLUGS = ['groups-group-creation-right-refused', 'groups-group-update-refused', 'groups-get-not-found'];

const saving = ref(false);
const fieldErrors = ref<Record<string, string>>({});

async function save() {
    if (saving.value) return;                                   // never send twice
    fieldErrors.value = validateForm(form.value, !(mode.value === 'edit' && isAclHead.value));
    if (Object.keys(fieldErrors.value).length) return;
    saving.value = true;
    try {
        if (mode.value === 'create') {
            const r = await groupApi.create(buildCreationBody(form.value, parentNode.value));
            toast.add({ title: t('groups.' + r.message), color: 'success' });
            await reloadTree();
            // No shortId returned: select the first child of the parent with this name
            selectByName(parentNode.value?.key ?? null, form.value.name.trim());
        } else {
            const body = buildUpdateBody(initialForm.value, form.value, isAclHead.value);
            if (!body) return;
            const r = await groupApi.update(selected.value!.group.shortId, body);
            toast.add({ title: t('groups.' + r.message), color: 'success' });
            await reloadTree();
            reselect(selected.value!.key);                     // same path
        }
    } catch (e: any) {
        const slug = apiErrorSlug(e);
        if (FAMILY_SLUGS.includes(slug)) fieldErrors.value = { defaultFamily: slug };
        else if (slug === 'groups-update-invalid-name') fieldErrors.value = { name: slug };
        else {
            toast.add({ title: t('groups.' + slug), color: 'error' });
            if (RELOAD_SLUGS.includes(slug)) await reloadTree();
        }
    } finally {
        saving.value = false;
    }
}
```

## Loading the page

```typescript
const nodes = ref<GroupNode[]>([]);
const profile = ref<UserProfileRights | null>(null);
const treeError = ref<string | null>(null);

async function reloadTree() {
    treeError.value = null;
    try {
        const [p, trees] = await Promise.all([groupApi.profile(), groupApi.tree()]);
        profile.value = p;
        nodes.value = flattenTrees(trees, p);
    } catch (e: any) {
        // 403 user-group-missing-elements: one of the user groups is missing in database
        treeError.value = apiErrorSlug(e);
        nodes.value = [];
    }
}
```

## Default family picker

```typescript
const familyNames = new Map<string, string>();      // id → name, or a ui slug for inaccessible / missing families

/** Label of the current default family of a group */
async function familyLabel(id: string): Promise<string> {
    if (!id) return '';
    if (familyNames.has(id)) return familyNames.get(id)!;
    let label: string;
    try {
        label = (await groupApi.getFamily(id)).name;
    } catch (e: any) {
        const status = apiErrorStatus(e);
        label = t('groups.' + (status === 404 ? 'groups-ui-family-unavailable' : 'groups-ui-family-not-accessible'));
    }
    familyNames.set(id, label);
    return label;
}

/** Autocompletion items, debounced 300 ms on the typed text */
const familyItems = ref<{ label: string; value: string; scope: string; hierarchy: string }[]>([]);
const searchFamilies = useDebounceFn(async (text: string) => {
    const page = await groupApi.searchFamilies(text);
    familyItems.value = page.families.map(f => ({
        label: f.name,
        value: f.id,
        scope: f.scope,                                          // badge: t('groups.groups-ui-scope-' + f.scope)
        hierarchy: [f.hierarchy?.vendor, f.hierarchy?.model].filter(Boolean).join(' / '),
    }));
    page.families.forEach(f => familyNames.set(f.id, f.name));
}, 300);
```
