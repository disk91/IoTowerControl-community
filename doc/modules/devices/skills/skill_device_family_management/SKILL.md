---
name: skill_device_family_management
description: A skill to build the device family management pages (list, search, create, edit, delete) with the data model editor, the unit and aggregation catalogs and the hierarchical group sharing. Based on IoT Tower Control backend.
license: GPL-3.0
metadata:
  author: "disk91"
  version: "1.0.0"
---

# Device Family Management

## Overview

A **device family** describes a kind of device: its classification (vendor / type / model / version), its search
tags, the **data model** produced by its decoder (a flat list of typed fields with unit and aggregation), its decoder
and its visibility (personal, shared with groups, public). Devices refer to a family to know how to interpret their data.

This skill builds two front-end pages:

1. **Device family list**: paginated, searchable by hierarchy (cascading dropdowns), tags and name; delete action.
2. **Device family form**: creation, edition, and read-only presentation of a family, including the data model editor
   and the group sharing selector.

Data structures, an API client and helper functions are given in [assets/device_family.md](assets/device_family.md).
All translation keys (UI labels, error messages, units, unit categories, aggregations) are given in
[assets/i18n.md](assets/i18n.md).

## When to use this skill

When you need the screens allowing device administrators to manage the catalog of device families, or when another
screen needs to let the user pick a family (the list page search mechanisms can be reused as a picker).

## How to use this skill

Examples are written in TypeScript for Nuxt 4 / Nuxt UI but can be adapted to any framework. Every API returns an
error with the `ActionResult` structure `{ "status": "...", "message": "<i18n slug>" }`; the `message` is always an
i18n key of [assets/i18n.md](assets/i18n.md) and must be displayed translated.

---

## Roles and visibility

| Role | What the user can do |
|---|---|
| `ROLE_DEVICE_ADMIN` | See the menu, list the accessible families, create `personal` families, edit / delete **the families they own** |
| `ROLE_DEVICE_ADMIN` + `ROLE_GROUP_ADMIN` | In addition, create / edit `shared` families, shared with groups they administer |
| `ROLE_GOD_ADMIN` | See the menu, list **all** families, create `public` families, edit / delete **any** family |

- The **Device Family menu entry** is displayed only when the user profile contains `ROLE_DEVICE_ADMIN` or
  `ROLE_GOD_ADMIN`. The roles come from the user profile already loaded by the application (users module).
  The menu is a UI convenience: the backend enforces the rights on every call.
- A user **sees** in the list: the public families, the families they own, the families shared with one of their
  groups **or any sub-group of their groups** (groups are hierarchical, the backend computes it), and everything
  for a god admin. The front-end never filters the list itself.
- Every family returned has an `editable` flag: `true` when the user is the owner or a god admin. Use it to show
  or hide **Edit** and **Delete**; never compute it on the front-end.
- Scope choices in the form:
  - `personal`: always available.
  - `shared`: only when the user has `ROLE_GROUP_ADMIN` or `ROLE_GOD_ADMIN`.
  - `public`: only when the user has `ROLE_GOD_ADMIN`.

---

## Page 1: device family list

**Route**: e.g. `{base}/devices/families`. **Access**: `ROLE_DEVICE_ADMIN` or `ROLE_GOD_ADMIN`.

### Layout

1. Header: title and a **New device family** button (navigates to the form in creation mode).
2. Search bar (one row, wraps on small screens):
   - **Vendor** dropdown, then **Type**, **Model** and **Version** dropdowns: cascading (see below).
   - **Tags**: multi-select with autocompletion.
   - **Name**: text input, case-insensitive partial match, debounced (300 ms).
   - A **Reset** button clearing every criterion.
3. Results table, then the pagination control.

### Hierarchical search (cascading dropdowns)

The hierarchy is vendor → type → model → version. Each dropdown lists only the values existing in the families
accessible to the user, restricted by the levels selected above it:

| Dropdown | API | Restricted by |
|---|---|---|
| Vendor | `GET /devices/1.0/family/hierarchy/vendors` | — |
| Type | `GET /devices/1.0/family/hierarchy/types?vendor=` | vendor |
| Model | `GET /devices/1.0/family/hierarchy/models?vendor=&type=` | vendor, type |
| Version | `GET /devices/1.0/family/hierarchy/versions?vendor=&type=&model=` | vendor, type, model |

- Load the vendor list on page load. A dropdown below an empty selection is still usable (all values of the
  accessible families), e.g. a user can search by model only.
- When a level changes: clear every level **below** it, reload their option lists, then rerun the search.
- These APIs return **`204` with no body** when there is no value: show an empty dropdown, not an error.
- Values are lower case (the backend normalizes them); display them as returned.
- A family can have **several types** (e.g. temperature and humidity): the type filter matches any of them.

### Tag search

- Multi-select with autocompletion fed by `GET /devices/1.0/family/tags?prefix=&vendor=&type=&model=`: pass what the
  user typed as `prefix` (lower case, debounced 300 ms) and the current hierarchy selection so only relevant tags
  are suggested. `204` means no suggestion.
- The search requires **all** the selected tags (AND).
- The tag list is limited in size by the backend; always rely on the prefix to refine.

### Search call and pagination

`POST /devices/1.0/family/search` with the criteria, `page` (0-based) and `size` (20 is a good default; the server
caps it, 200 by default).

- Response `200` contains `families`, `page`, `size` and `total`. Number of pages = `ceil(total / size)`.
- Response **`204`** (no body) means no family matches: show an empty state ("No device family matches your
  criteria") with the **New device family** button.
- Any criterion change resets `page` to `0`. Keep the criteria and the page in the URL query so the browser back
  button and page reload restore the same view.

### Table columns

| Column | Content |
|---|---|
| Name | `name` in bold, `description` truncated on a second line, `icon` before the name when set |
| Hierarchy | `vendor` / `type` (comma separated) / `model` / `version`, skipping empty values, e.g. `milesight / temperature, humidity / em300-th / v1` |
| Tags | one badge per tag |
| Visibility | badge with the scope: `personal`, `shared`, `public` |
| Groups | names of `sharedGroups` (badges), only for `shared` families; empty otherwise |
| Actions | **Delete** button (trash icon) when `editable` |

- The family `id` is **never displayed**; it is only used for navigation and API calls.
- Clicking a row opens the form: in **edition** mode when `editable`, in **read-only presentation** mode otherwise.
- `sharedGroups` only contains the groups the user is allowed to see (all of them for the owner and god admins).

### Delete

- Ask for confirmation in a modal showing the family name.
- `DELETE /devices/1.0/family/{id}` → `200`: toast with the translated `message` (`dev-family-deleted`) and reload
  the current page (go back one page if it becomes empty).
- Errors: show the translated `message` in a toast. `dev-family-in-use` (400) is expected: a family used by devices
  can't be deleted.

---

## Page 2: device family form (create / edit / presentation)

**Routes**: e.g. `{base}/devices/families/new` (creation) and `{base}/devices/families/{id}` (edition or presentation).

- Creation: empty form, scope `personal`, decoder `object`, no field.
- Edition / presentation: load with `GET /devices/1.0/family/{id}`. When the response `editable` is `false`,
  render the same layout **read-only** (inputs disabled, no Save button, no add / remove / reorder controls).
- On page load, also load the catalogs once (they can be cached for the whole session):
  `GET /devices/1.0/family/units`, `GET /devices/1.0/family/aggregations`, and, when the user can share,
  `GET /users/1.0/groups`.

The form is organized in cards:

### Card 1: general information

| Field | Input | Rules |
|---|---|---|
| Name | text | required, max 100 characters, single line |
| Description | textarea | optional, max 2000 characters |
| Icon | icon picker or text | optional, max 64 characters, letters, digits and `_ : . / -` only |

### Card 2: classification and tags

| Field | Input | Rules |
|---|---|---|
| Vendor | combobox: free text with suggestions from `hierarchy/vendors` | **required**, max 64 characters |
| Types | chip input with suggestions from `hierarchy/types?vendor=` | 0 to 10 values, max 64 characters each |
| Model | combobox with suggestions from `hierarchy/models?vendor=` | optional, max 64 characters |
| Version | combobox with suggestions from `hierarchy/versions?vendor=&model=` | optional, max 64 characters |
| Tags | chip input with suggestions from `tags?prefix=` | 0 to 20 tags, max 32 characters each |

- Suggestions reuse the existing values so the catalog stays consistent (`milesight` rather than `Milesight Inc`),
  but **any new value is accepted**.
- Allowed characters for vendor / type / model / version / tag: letters, digits, space and `_ . + / -`, starting with
  a letter or a digit. The backend converts them to lower case, trims them and removes duplicates; after save,
  refresh the form with the returned values.

### Card 3: visibility and sharing

- Scope radio group: `personal` / `shared` / `public`, options hidden according to the roles (see above).
- When `shared` is selected, show the **group selector**:
  - Reuse the application's existing hierarchical group picker component, fed by `GET /users/1.0/groups` (tree of
    `{ shortId, name, children[] }`). Display it as a tree with checkboxes; multiple selection.
  - Hide the personal virtual groups (`shortId` starting with `user_`): a family can't be shared with them.
  - Selecting a group shares the family with the members of this group **and of its parent groups**: there is no
    need to select the sub-groups, explain it with a hint under the picker.
  - At least one group, at most 20.
  - The backend verifies that the user administers each **newly added** group (`dev-family-group-forbidden`
    otherwise). Groups already shared are not re-verified, so the owner can always remove one.
  - In edition, preselect `sharedWith`. Display names come from the tree; for a selected group missing from the tree
    (shared by someone else), use the name given in `sharedGroups`.
- When switching from `shared` to another scope, send `sharedWith: []`.

### Card 4: data model

The data model is the **ordered** list of the fields produced by the decoder. Render it as an editable table, one row
per field, with an **Add field** button below it and an empty state when there is no field yet.

| Column | Input | Rules |
|---|---|---|
| Name | text | required, unique in the family, max 64 characters, `^[A-Za-z0-9_-]+$` (no dot, no space). Must match the field name in the decoded data |
| Description | text | optional, max 500 characters |
| Type | select: `string`, `integer`, `double`, `boolean` | required |
| Array | toggle | the field contains a list of values of this type |
| Unit | grouped select (see below) | optional, default `none` |
| Aggregation | select (see below) | optional, default `none` |
| Mandatory | toggle | the decoder rejects frames without this field |
| Actions | move up, move down, remove | |

At most 200 fields. Prefill a new row with type `double`, unit `none`, aggregation `none`.

#### Unit selection, organized by category

`GET /devices/1.0/family/units` returns the units grouped by category, in display order:

```json
[
  { "category": "temperature", "slug": "dev-unit-cat-temperature",
    "units": [ { "value": "celsius", "slug": "dev-unit-celsius", "note-detail": "dev-unit-celsius-note" } ] }
]
```

- Render a **searchable select with groups**: one group per category labelled `t(category.slug)`, one option per
  unit labelled `t(unit.slug)`. The search must match the translated label.
- Show `t(unit['note-detail'])` as the option description or tooltip, and under the select for the selected unit.
- Alternative layout for small screens: a first select for the category, a second for its units (use
  `GET /devices/1.0/family/units?category=<category>` or filter the cached catalog).
- Store and send **`unit.value`** (e.g. `celsius`, `%RH`, `m/s²`). Values are **case-sensitive** (`mb` is
  megabit, `MB` is megabyte): never change their case.
- The `generic` category contains `none` (no unit), `percent`, `ratio`, `count`, `state`, `index`.

#### Aggregation selection

`GET /devices/1.0/family/aggregations` returns:

```json
[ { "value": "avg_min_max", "slug": "dev-aggr-avg-min-max", "note-detail": "dev-aggr-avg-min-max-note",
    "numericOnly": true, "arrayCompatible": false } ]
```

- Label `t(slug)`, description / tooltip `t(note-detail)`.
- **Filter the options** with the row being edited:
  - `numericOnly: true` → only when the type is `integer` or `double`;
  - `arrayCompatible: false` → not available when Array is on.
- When the type or Array changes and the selected aggregation is no longer allowed, reset it to `none` and show a
  short warning on the row.

### Card 5: decoder

- Select with `object`, `javascript`, `yaml_std`. Only **`object`** is implemented today (the data is already decoded
  in the device frame): show the others disabled with a "coming soon" label. Default `object`.

### Save

- Validate on the client first (rules above); show errors under the related inputs and keep the Save button enabled.
- **Creation**: `POST /devices/1.0/family` → `201` with the created family. Toast "Device family created" and
  navigate to the edition route of the returned `id`.
- **Edition**: `PUT /devices/1.0/family/{id}` → `200` with the updated family. Send every field of the form; a field
  sent as `null` is left unchanged by the server, a list sent replaces the stored one entirely. Refresh the form with
  the response (normalized values).
- Disable the Save button while the request is running.

### Error handling

Every error body is `{ "status": "...", "message": "<slug>" }`. Always display `t(message)`.

| HTTP | Typical slugs | Display |
|---|---|---|
| 400 | `dev-family-name-*`, `dev-family-desc-*`, `dev-family-icon-invalid` | under the related input of card 1 |
| 400 | `dev-family-vendor-required`, `dev-family-hierarchy-*`, `dev-family-too-many-types`, `dev-family-tag-*`, `dev-family-too-many-tags` | under the related input of card 2 |
| 400 | `dev-family-scope-*`, `dev-family-shared-*`, `dev-family-group-*` | in card 3 |
| 400 | `dev-family-field-*`, `dev-family-too-many-fields` | in card 4 (the server does not say which row: keep the client validation precise) |
| 400 | `dev-family-decoder-*` | in card 5 |
| 400 | `dev-family-update-conflict` | modal: the family was modified meanwhile, offer to reload it (local changes are lost) |
| 400 | `dev-family-in-use` | toast (delete only) |
| 403 | `dev-family-*-forbidden`, `dev-family-user-not-found` | toast, then back to the list |
| 404 | `dev-family-not-found` | "not found" page with a link to the list |
| 418 | `dev-family-suspicious-input` | toast; the input contains forbidden content (script, operators) |

Any other status or a network error: generic error toast.

---

## API endpoints

Base path `/devices/1.0/family`. All endpoints require `Authorization: Bearer <jwt>` and a completed login
(`ROLE_LOGIN_COMPLETE`). Types are described in [assets/device_family.md](assets/device_family.md).

| Method | Path | Extra role | Success | Body / query | Response |
|---|---|---|---|---|---|
| `POST` | `` | `ROLE_DEVICE_ADMIN` or `ROLE_GOD_ADMIN` | `201` | `DeviceFamilyCreateBody` | `DeviceFamily` |
| `PUT` | `/{id}` | `ROLE_DEVICE_ADMIN` or `ROLE_GOD_ADMIN` | `200` | `DeviceFamilyUpdateBody` | `DeviceFamily` |
| `DELETE` | `/{id}` | `ROLE_DEVICE_ADMIN` or `ROLE_GOD_ADMIN` | `200` | — | `ActionResult` (`dev-family-deleted`) |
| `GET` | `/{id}` | — | `200` | — | `DeviceFamily` |
| `POST` | `/search` | — | `200` / `204` | `DeviceFamilySearchBody` | `DeviceFamilyList` |
| `GET` | `/hierarchy/vendors` | — | `200` / `204` | — | `string[]` |
| `GET` | `/hierarchy/types` | — | `200` / `204` | `vendor?` | `string[]` |
| `GET` | `/hierarchy/models` | — | `200` / `204` | `vendor?`, `type?` | `string[]` |
| `GET` | `/hierarchy/versions` | — | `200` / `204` | `vendor?`, `type?`, `model?` | `string[]` |
| `GET` | `/tags` | — | `200` / `204` | `prefix?`, `vendor?`, `type?`, `model?` | `string[]` |
| `GET` | `/units` | — | `200` | `category?` | `UnitCategory[]` |
| `GET` | `/aggregations` | — | `200` | — | `Aggregation[]` |

Group tree (users module): `GET /users/1.0/groups` → `200` with `GroupHierarchy[]`.

### Example: creation

```http
POST /devices/1.0/family
Content-Type: application/json
Authorization: Bearer {{jwt}}

{
  "scope": "shared",
  "sharedWith": ["aBcD12"],
  "name": "Milesight EM300-TH",
  "description": "Temperature and humidity sensor",
  "icon": "thermometer",
  "dataStruct": [
    { "name": "temperature", "description": "Ambient temperature", "type": "double", "isArray": false,
      "unit": "celsius", "isMandatory": true, "aggregation": "avg_min_max" },
    { "name": "humidity", "description": "", "type": "double", "isArray": false,
      "unit": "%RH", "isMandatory": false, "aggregation": "avg_min_max" },
    { "name": "battery", "description": "", "type": "integer", "isArray": false,
      "unit": "percent", "isMandatory": false, "aggregation": "min" }
  ],
  "decoder": { "type": "object" },
  "tags": ["indoor", "lorawan"],
  "hierarchy": { "vendor": "Milesight", "type": ["temperature", "humidity"], "model": "EM300-TH", "version": "v1" }
}
```

Response `201`:

```json
{
  "id": "665f1c2e8b3a4d0012345678",
  "version": 1,
  "scope": "shared",
  "sharedWith": ["aBcD12"],
  "owner": "3C31BC287CAB57C2...",
  "sharedGroups": [ { "shortId": "aBcD12", "name": "Field team North" } ],
  "editable": true,
  "name": "Milesight EM300-TH",
  "description": "Temperature and humidity sensor",
  "icon": "thermometer",
  "dataStruct": [ "... as sent, with defaults applied ..." ],
  "decoder": { "type": "object" },
  "tags": ["indoor", "lorawan"],
  "hierarchy": { "vendor": "milesight", "type": ["temperature", "humidity"], "model": "em300-th", "version": "v1" },
  "creationOnMs": 1733400000000,
  "updateOnMs": 1733400000000
}
```

### Example: search

```http
POST /devices/1.0/family/search
Content-Type: application/json
Authorization: Bearer {{jwt}}

{ "vendor": "milesight", "type": "temperature", "model": null, "version": null,
  "tags": ["indoor"], "name": "em300", "page": 0, "size": 20 }
```

Response `200`:

```json
{
  "families": [
    { "id": "665f1c2e8b3a4d0012345678", "scope": "shared", "editable": true,
      "name": "Milesight EM300-TH", "description": "Temperature and humidity sensor", "icon": "thermometer",
      "tags": ["indoor", "lorawan"],
      "hierarchy": { "vendor": "milesight", "type": ["temperature", "humidity"], "model": "em300-th", "version": "v1" },
      "sharedGroups": [ { "shortId": "aBcD12", "name": "Field team North" } ],
      "updateOnMs": 1733400000000 }
  ],
  "page": 0,
  "size": 20,
  "total": 1
}
```

Empty or omitted criteria are ignored. `scope` can also be passed to list only `personal`, `shared` or `public`
families.

---

## Reference: enum values

| Enum | Values (JSON) |
|---|---|
| Scope | `personal`, `shared`, `public` |
| Field type | `string`, `integer`, `double`, `boolean` (`integer` and `double` are numeric) |
| Decoder type | `object` (implemented), `javascript`, `yaml_std` (not yet implemented) |
| Aggregation | `none`, `sum`, `avg_min_max`, `min`, `max`, `count`, `count_distinct`, `first`, `last`, `increase`, `counter` — always use the `/aggregations` API for constraints and labels |
| Unit | about 190 values — always use the `/units` API, never hard-code the list |

## Validation rules (client-side summary)

These are the default server limits; the server stays the authority and returns a slug when a rule is broken.

| Item | Rule |
|---|---|
| name | required, ≤ 100 characters, no line break |
| description | ≤ 2000 characters |
| icon | ≤ 64 characters, `^[A-Za-z0-9_:./-]*$` |
| vendor | required; vendor, each type, model, version ≤ 64 characters, `^[a-z0-9][a-z0-9 _.+/-]*$` once lower-cased and trimmed |
| types | ≤ 10 |
| tags | ≤ 20, each ≤ 32 characters, same pattern as the hierarchy |
| sharedWith | `shared` scope: 1 to 20 groups, no `user_` group; other scopes: empty |
| fields | ≤ 200; name required, unique, ≤ 64 characters, `^[A-Za-z0-9_-]+$`; description ≤ 500 characters; type required |
| aggregation | numeric-only aggregations need `integer` / `double`; arrays need an array-compatible aggregation |
| decoder | `object` |

## i18n

Use a dedicated translation file for this feature (e.g. `devices-family.json`), registered in the i18n configuration
next to the other feature files. Every key is listed in [assets/i18n.md](assets/i18n.md): the UI labels proposed for
these pages (`dev-family-ui-*`), the error and success slugs returned by the API (`dev-family-*`), the unit
categories (`dev-unit-cat-*`), the units (`dev-unit-*` and `dev-unit-*-note`) and the aggregations (`dev-aggr-*`
and `dev-aggr-*-note`).
