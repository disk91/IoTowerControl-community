---
name: skill_device_family_management
description: A skill to build the device family management pages (list, search, create, edit, delete) with the data model editor, the unit and aggregation catalogs and the hierarchical group sharing. Based on IoT Tower Control backend.
license: GPL-3.0
metadata:
  author: "disk91"
  version: "1.7.0"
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

### Integration checklist (read first)

Follow the conventions of the host application (its `CLAUDE.md` / development guide) and reuse what exists: one
type file, one API plugin, one i18n file pair and one components folder for the module, pages built like the
other list / form pages (e.g. files or alert management). Points that broke a first implementation:

1. **Translation files before configuration.** Create the module's translation file for **every** locale (e.g.
   `i18n/en/devices.json` and `i18n/fr/devices.json`) **before** registering it in the i18n configuration
   (`nuxt.config.ts` `fileNames`). A running dev server reloads on the configuration change and crashes with
   `ENOENT` on a missing locale file; it then stays stuck on that error (keeping its port) until restarted.
2. **Same key set in every locale.** Every key exists in every language; check it with a script after editing.
   Keys contain dashes: build them as `t('<module>.' + slug)`, never `$t('module.dev-family-x')` written by hand
   with a typo. Keys built dynamically (`dev-family-ui-type-<type>`, `dev-family-ui-scope-<scope>`,
   `dev-family-ui-decoder-<decoder>`, `dev-family-type-std-<type>`…) must all exist too.
3. **Missing keys of reused components.** A reused component may reference a key that was never defined (the group
   picker used `common.noGroups`): grep the `t('…')` keys of every component you reuse and add the missing ones in
   all locales.
4. **Role flags.** The menu and the scope options need two flags in the application store: *device admin*
   (`ROLE_DEVICE_ADMIN` or `ROLE_GOD_ADMIN`) and *god admin* (`ROLE_GOD_ADMIN`), plus the existing *group admin*.
   Set them from the JWT roles **everywhere** the other role flags are set (login **and** session upgrade / token
   renewal), add them to the store reset. When the store is not persisted, the flags only exist after a fresh
   login: to test, log in again rather than reloading a page.
5. **Menu entry.** Add it in the main layout next to the other device / alert entries, guarded by the device admin
   flag, with an icon (e.g. `i-lucide-cpu`) and the menu label in the common translation file of every locale.
6. **Group picker reuse.** Reuse the existing hierarchical group multi-select. It typically needs two backward
   compatible additions: a `disabled` prop (read-only mode) and a way to keep **selected groups missing from the
   user's tree** (shared by someone else) instead of dropping them, named from `sharedGroups` (`extraGroups` prop).
   Check that the other pages using the component still behave the same.
7. **Same page for `/new` and `/{id}`.** After a creation, `router.replace` to the new id: the component is reused,
   so watch the id param and reload the family.
8. **Wording.** French UI uses "famille d'objets" for device family and "objets" for devices.
9. **Type check** the new files (e.g. `npx vue-tsc --noEmit`) after the dev server regenerated its auto-import
   types; grouped select items with label rows usually need a loose type (`any[]`) for `value-key`.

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
- The tag list is limited in size by the backend; always rely on the prefix to refine. The backend already filters
  by prefix: disable the component's own filtering (Nuxt UI `ignore-filter`) and keep the selected tags in the
  items so their badges stay displayed.
- Each hierarchy dropdown has a clear button and an "All" placeholder; it shows only the values (no free text): the
  list page searches existing values, unlike the form which accepts new ones.

### Search call and pagination

`POST /devices/1.0/family/search` with the criteria, `page` (0-based) and `size` (20 is a good default; the server
caps it, 200 by default).

- Response `200` contains `families`, `page`, `size` and `total`. Number of pages = `ceil(total / size)`.
- Response **`204`** (no body) means no family matches: show an empty state ("No device family matches your
  criteria") with the **New device family** button.
- Any criterion change resets `page` to `0`. Keep the criteria and the page in the URL query so the browser back
  button and page reload restore the same view (`router.replace` with the query; read it back on mount, tags as a
  repeated parameter `?tags=a&tags=b`, a single value comes back as a string).
- The pagination component is usually 1-based while the API is 0-based: convert both ways.

### Table columns

| Column | Content |
|---|---|
| Name | `name` in bold, `description` truncated on a second line, `icon` before the name when set |
| Hierarchy | `vendor` / `type` (comma separated) / `model` / `version`, skipping empty values, e.g. `milesight / temperature, humidity / em300-th / v1` |
| Tags | one badge per tag |
| Visibility | badge with the scope: `personal`, `shared`, `public` |
| Groups | names of `sharedGroups` (badges), only for `shared` families; empty otherwise |
| Actions | **Delete** button (trash icon) when `editable` |

- The family `id` is **never displayed**; it is only used for navigation and API calls (and as the table row id).
- The Delete button stops the click propagation, otherwise it also opens the row.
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

- Creation: empty form, scope `personal`, decoder `object`, no field, battery type `UNKNOWN_BATTERY_TYPE`, no attribute,
  timezone of the browser.
- Edition / presentation: load with `GET /devices/1.0/family/{id}`. When the response `editable` is `false`,
  render the same layout **read-only** (inputs disabled, no Save button, no add / remove / reorder controls) with a
  notice at the top ("you can't edit this family"). Every reusable component of the form (icon picker, badge
  inputs, group picker, data model editor) takes a `disabled` / `readonly` prop; help texts and the data model
  explanation are hidden in this mode.
- A 404 shows a "not found" view with a button back to the list; a load error shows the message with **Retry**.
- On page load, also load the catalogs once (they can be cached for the whole session):
  `GET /devices/1.0/family/units`, `GET /devices/1.0/family/aggregations`, and, when the user can share,
  `GET /users/1.0/groups`.

The form is organized in cards:

### Card 1: general information

| Field | Input | Rules |
|---|---|---|
| Name | text | required, max 100 characters, single line |
| Description | textarea | optional, max 2000 characters |
| Icon | **icon grid picker** (never a text input) | optional, max 64 characters, letters, digits and `_ : . / -` only |

#### Icon picker

- Render a **12 columns × 5 rows grid** of 60 clickable icons (square buttons, the selected one highlighted, a
  tooltip / `aria-label` with the icon name). Clicking the selected icon again removes it; show "No icon selected"
  or the selected name with a "Remove" link under the grid. An existing value missing from the grid is still shown
  under it ("not in the list").
- Store the icon framework name (with Nuxt UI: `i-lucide-<name>`), so the list page displays it as is.
- Icon set, one Lucide icon per cell, same style for all, grouped by theme one row each. It must cover: light bulb,
  thermometer, power outlet, wind, light, pressure (gauge), battery (voltage), measuring device, radio / Wi-Fi,
  house, siren, alarm, beacon, water, sun, key, **watch** and **one small person** (presence / people counting).
  Complete with icons in the same spirit (energy, climate, environment, connectivity, building, security).
  **No sport icons, no characters or animals** (the small standing person is the only human figure).
  Reference set (verified Lucide names):

  | Row | Icons |
  |---|---|
  | Light & energy | `lightbulb` `lamp-ceiling` `sun` `moon` `plug` `power` `zap` `battery-medium` `battery-charging` `cable` `solar-panel` `fuel` |
  | Climate & water | `thermometer` `thermometer-snowflake` `gauge` `wind` `fan` `air-vent` `heater` `snowflake` `flame` `cloud-sun` `droplet` `droplets` |
  | Environment & measure | `waves` `cloud` `cloud-rain` `leaf` `sprout` `trees` `map-pin` `ruler` `scale` `activity` `timer` `clock` |
  | Connectivity | `wifi` `radio` (beacon) `radio-tower` `antenna` `bluetooth` `nfc` `signal` `satellite-dish` `router` `cpu` `server` `smartphone` |
  | Building & security | `house` `building-2` `factory` `door-open` `person-standing` `key` `lock` `shield-check` `siren` `bell-ring` (alarm) `cctv` `watch` |

### Card 2: classification and tags

| Field | Input | Rules |
|---|---|---|
| Vendor | **free text** input with suggestions from `hierarchy/vendors` (autocomplete) | **required**, max 64 characters |
| Types | **badge input** with suggestions from `hierarchy/types?vendor=` | 0 to 10 values, max 64 characters each |
| Model | **free text** input with suggestions from `hierarchy/models?vendor=` (autocomplete) | optional, max 64 characters |
| Version | **free text** input with suggestions from `hierarchy/versions?vendor=&model=` (autocomplete) | optional, max 64 characters |
| Tags | **badge input** with suggestions from `tags?prefix=` | 0 to 20 tags, max 32 characters each |

- Suggestions reuse the existing values so the catalog stays consistent (`milesight` rather than `Milesight Inc`),
  but **any new value is accepted**: the user must always be able to type a value that is not in the list.
  - Vendor / model / version: the typed text **is** the value (with Nuxt UI: `UInputMenu mode="autocomplete"`), a
    suggestion only fills the input. Never use a select-only combobox where an unknown value needs an extra
    "Create …" click or is lost when the input loses focus. Normalize on blur (trim, lower case, single spaces).
    Reload the dependent suggestions (types / models / versions / tags) debounced when the vendor or model changes.
  - Types and tags: the values are displayed as **badges** in the input. A **comma** ends a value (pasting
    `a, b, c` adds three values); Enter on the "Create …" item or leaving the input adds the typed text too. A value
    **may contain spaces**. Matching existing values are suggested **while typing** (tags: `tags?prefix=` debounced
    300 ms). Values are normalized and **never duplicated**. Explain the comma rule with a hint under the input.
    Implement it once as a reusable component used by both inputs.
  - **Standard sensor types**: the types input proposes, after the types returned by `hierarchy/types`, a list of
    standard sensor types grouped by usage (one labelled group each). A standard type already returned by the
    backend or already selected is listed only once. The type stays free text, so the **translation itself is the
    stored value** (a French user picks `humidite`, an English one `humidity`): each translation must be a valid
    token (lower case ASCII, no accent, no apostrophe). Keys `dev-family-type-grp-<group>` and
    `dev-family-type-std-<type>`:

    | Group | Types |
    |---|---|
    | `climate` | `temperature` `humidity` `pressure` `air-quality` `co2` `particulate` |
    | `presence` | `presence` `people-counting` `door-window` `smoke` `water-leak` `panic-button` |
    | `location` | `gps` `indoor-location` `accelerometer` |
    | `energy` | `electricity-meter` `water-meter` `gas-meter` `current` |
    | `environment` | `luminosity` `sound-level` `soil-moisture` `tank-level` `rain-gauge` |
- Allowed characters for vendor / type / model / version / tag: **ASCII** letters, digits, space and `_ . + / -`,
  starting with a letter or a digit (backend pattern `^[a-z0-9][a-z0-9 _.+/-]*$`, accents are rejected). The client
  normalization removes the accents and turns apostrophes into spaces (`Température` → `temperature`) before
  sending. The backend converts them to lower case, trims them and removes duplicates; after save, refresh the form
  with the returned values.

### Card 3: visibility and sharing

- Scope radio group: `personal` / `shared` / `public`, options hidden according to the roles (see above).
- When `shared` is selected, show the **group selector**:
  - Reuse the application's existing hierarchical group picker component, fed by `GET /users/1.0/groups` (tree of
    `{ shortId, name, children[] }`). Display it as a tree with checkboxes; multiple selection.
  - Hide the personal virtual groups (`shortId` starting with `user_`): a family can't be shared with them. A user
    whose only group is the personal one therefore sees an empty picker: display a translated "No group
    available" message (`common.noGroups` in this application) rather than an empty box.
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

Show an **explanation at the top of the card** (info alert, hidden in read-only mode):
- create **one entry for each field (or field type) received from the device**;
- the field **name is the technical name** found in the received structure;
- it is recommended to also add the **calculated fields** that will be offered later, since they are structured in
  this section as well.

| Column | Input | Rules |
|---|---|---|
| Name | text | required, unique in the family, max 64 characters, `^[A-Za-z0-9_-]+$` (no dot, no space). Must match the field name in the decoded data |
| Description | text | optional, max 500 characters |
| Type | select: `string`, `integer`, `double`, `boolean` | required |
| Array | toggle | the field contains a list of values of this type |
| Unit | grouped select (see below) | optional, default `none` |
| Aggregation | select (see below) | optional, default `none` |
| Mandatory | toggle | the decoder rejects frames without this field |
| Device characteristic | toggle (icon given by the characteristic) | the last value of the field is kept in the device; the unit gives the characteristic (battery or position); available only for a non-array `integer` / `double` field with a characteristic unit, not encrypted |
| Encrypted | toggle (lock icon) | the values are stored encrypted with the device key; editable only on **new rows** (creation mode, or rows added during the edition), disabled for the `boolean` type |
| Actions | move up, move down, remove | |

At most 200 fields. Prefill a new row with type `double`, unit `none`, aggregation `none`, not encrypted.

#### Device characteristic

A field can be marked as a **device characteristic** (`isDeviceCharacteristic`): each value received for it updates the
last known value stored in the device. The characteristic is **given by the unit** of the field, there is no other
choice to make:

| Unit | Characteristic | Icon | Label key |
|---|---|---|---|
| `mV`, `V` | battery voltage | `i-lucide-battery-medium` | `dev-family-ui-char-battery-voltage` |
| `percent` | battery level | `i-lucide-battery-medium` | `dev-family-ui-char-battery-level` |
| `latitude` | position latitude | `i-lucide-map-pin` | `dev-family-ui-char-latitude` |
| `longitude` | position longitude | `i-lucide-map-pin` | `dev-family-ui-char-longitude` |
| `altitude` | position altitude | `i-lucide-mountain` | `dev-family-ui-char-altitude` |
| `accuracy_meter` | position accuracy | `i-lucide-locate` | `dev-family-ui-char-accuracy` |

- The toggle is enabled only when the row is a single (`isArray` off) `integer` or `double`, with one of the units
  above, and not encrypted. Otherwise it is disabled with the tooltip `dev-family-ui-field-char-help`. When enabled,
  the tooltip is the label of the characteristic (e.g. "Battery voltage of the device").
- When the row changes (type, array, unit, encryption) and no longer meets these conditions, switch the toggle off and
  show `dev-family-ui-field-char-reset`. A unit change from `mV` to `percent` keeps the toggle but changes the
  characteristic (apply the uniqueness rule below).
- At most **one field per characteristic** (one voltage, one level, one latitude...): when the user turns the toggle on,
  turn off the other row with the same characteristic and show `dev-family-ui-field-char-moved`.
- **Position**: latitude and longitude go together. When a latitude (or altitude / accuracy) characteristic exists
  without its longitude (or the reverse), show `dev-family-field-char-position` under the card and block the save.
- Suggest the flag: when a row with a characteristic unit has a name like `bat*`, `vbat*`, `battery*`, `lat*`, `lon*`,
  `lng*`, `alt*`, show the toggle highlighted (do not set it automatically).
- Unlike the encryption, the flag can be changed at any time (creation and edition).
- Display the characteristic icon next to the name of characteristic fields in read-only mode.
- Server errors: `dev-family-field-char-type`, `dev-family-field-char-unit`, `dev-family-field-char-crypt`,
  `dev-family-field-char-dup`, `dev-family-field-char-position`.

#### Field encryption

A field flagged **Encrypted** has its values stored encrypted with a key specific to each device (the key itself is
never exposed by the backend; the front-end only manages the flag). The choice is made when the field is created and is
then **final**:

- **New rows** (every row in creation mode, rows added during an edition): the toggle is available when the type is
  not `boolean` and the row is not a device characteristic. When the type of an encrypted row is changed to `boolean`, switch the toggle off and show
  `dev-family-ui-field-encrypted-reset`.
- **Rows loaded from the saved family** (edition mode): the toggle is **read-only**, show
  `dev-family-ui-field-encrypted-locked` as tooltip. Removing an encrypted row is still possible.
- A row is identified as saved by its name in the loaded family: renaming a saved row creates a new field for the
  backend (the old one is removed), so a renamed row becomes editable again. Keep the original name of each loaded row
  (`savedNames` in the assets) to decide.
- Display a lock icon next to the name of encrypted fields in read-only mode.
- Show the help `dev-family-ui-field-encrypted-help` near the column header.
- Server errors: `dev-family-field-encrypt-type` (boolean field encrypted), `dev-family-field-encrypt-lock` (the
  encryption of a saved field was changed).
- Aggregations stay available on encrypted fields (the backend decrypts, aggregates and encrypts the result).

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
- The `generic` category contains `none` (no unit), `percent` and `count` (always rely on the catalog returned by
  the API, not on this list).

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
- **`none` or `compact`** for a value that can't be aggregated (state, mode, text, boolean, position): `none` means the
  value is not worth keeping, it is removed after the retention; `compact` keeps a compact history (only the value
  changes) so it remains available after the detail is removed. Show both notes (`t(note-detail)`) side by side in the
  select so the user makes an explicit choice; do not change `none` into `compact` automatically.
- **Positions**: a field with the unit `latitude` or `longitude` set to `compact` is compacted with its pair as a
  position (area, track). When one of the pair is `compact` and the other is not, show a non blocking warning on the
  rows (`dev-family-ui-position-compact-pair`) and offer to set both (and the `accuracy_meter` field, if any) to
  `compact`. The backend accepts it, but the fields are then compacted as two independent values.

### Card 5: decoder

- Select with `object`, `javascript`, `yaml_std`. Only **`object`** is implemented today (the data is already decoded
  in the device frame): show the others disabled with a "coming soon" label. Default `object`.

### Card 6: device defaults

Values copied into each device **only when the device is created** with this family (device auto-creation with the
group default family). They are not synchronized afterward: changing them in the family does not modify the existing
devices, and any later change for a device must be made **on the device itself**, not in the device family.

The front-end must make this explicit:
- an info alert at the top of the card, always visible (also in read-only mode): `dev-family-ui-defaults-info`;
- in edition mode, when one of these values is changed, a warning under the card before saving:
  `dev-family-ui-defaults-changed` (the change only applies to the devices created from now on);
- the hint of each input repeats it in short form when relevant (attributes: `dev-family-ui-attr-help`).

| Input | Type | Rules |
|---|---|---|
| Battery type | select | values of `BATTERY_TYPES` (assets), labels from `BATTERY_TYPE_LABELS`, default `UNKNOWN_BATTERY_TYPE` |
| Battery capacity | number, suffix **mAh** | integer 0 to 10000000, 0 = unknown (hint `dev-family-ui-bat-capacity-help`). Hidden when the type is `MAINS_POWERED` |
| Battery low level | number, suffix **mV** | integer 0 to 100000, 0 = default of the battery type (hint `dev-family-ui-bat-low-help`). Hidden when the type is `MAINS_POWERED` |
| Dynamic location | toggle | the device location follows the received positions, see below |
| Data encrypted | toggle | the device data are encrypted |
| Timezone | searchable select | IANA timezone of the devices (`timezoneOptions()` in the assets), see below |
| Attributes | editable list | optional, see below |

**Dynamic location is set by the front-end, not by the backend**: as soon as the data model (card 4) contains a
position device characteristic (a field flagged `isDeviceCharacteristic` with the unit `latitude` or `longitude`),
set `dynamicLocation` to `true` and make the toggle read-only with the tooltip `dev-family-ui-dyn-location-auto`. Call
`syncDynamicLocation(form)` after every change of the data model and before saving. When the position fields are
removed, the toggle becomes editable again and keeps its value.

**Timezone**: the hourly, daily... aggregates of the device data are computed on the local time of the device; the
timezone tells which one. Searchable select (`USelectMenu` with search) built from `timezoneOptions()`: the IANA names
supported by the browser plus `UTC`, each shown with its current offset (e.g. `Europe/Paris (UTC+01:00)`), grouped by
region. Default for a new family: the browser timezone (`defaultTimezone()`); a family loaded without timezone shows
`UTC`. Hint `dev-family-ui-timezone-help`. Never offer fixed offsets (`+02:00`): they are refused by the backend
(`dev-family-timezone-invalid`) because they do not follow the daylight saving time. Like the other defaults, it is
copied into the device at its creation only.

**Attributes**: added to every device of the family. A list of attribute cards, each with a **type** (text) and a list
of **key / values** rows (key: text; values: chips input, Enter or comma to add). Buttons: add attribute, remove
attribute, add key, remove key. Empty state `dev-family-ui-attr-empty`. Rules: type and key `^[A-Za-z0-9_.-]{1,64}$`,
unique types, unique keys in a type, at least one key per type, at most 20 types, 20 keys per type, 10 values per key,
256 characters per value. When a device already has an attribute of the same type, the family keys are merged into it
(the family values of a key replace the device ones); explain it in the hint `dev-family-ui-attr-help`.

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
| 400 / 403 | `dev-family-scope-*`, `dev-family-shared-*`, `dev-family-group-*`, `dev-family-public-*` (including the `*-forbidden` sharing rights errors) | in card 3: the user fixes the sharing without losing the other edits |
| 400 | `dev-family-field-*`, `dev-family-too-many-fields` | in card 4 (the server does not say which row: keep the client validation precise) |
| 400 | `dev-family-field-encrypt-lock` | in card 4: the encryption of a saved field was modified, reload the family to restore it |
| 400 | `dev-family-decoder-*` | in card 5 |
| 400 | `dev-family-bat-*`, `dev-family-attr-*`, `dev-family-timezone-invalid` | in card 6, under the related input |
| 400 | `dev-family-update-conflict` | modal: the family was modified meanwhile, offer to reload it (local changes are lost) |
| 400 | `dev-family-in-use` | toast (delete only) |
| 403 | other `dev-family-*-forbidden`, `dev-family-user-not-found` (e.g. loading or editing a family not allowed) | toast, then back to the list |
| 404 | `dev-family-not-found` | "not found" page with a link to the list |
| 418 | `dev-family-suspicious-input` | toast; the input contains forbidden content (script, operators) |

Any other status or a network error: generic error toast; a timeout shows a "server does not answer" message. The
error body does not always carry the HTTP status: keep the response status in the normalized error so the pages can
tell 403 and 404 apart. On the list page, a search error is displayed over the table with a **Retry** button.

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
  "icon": "i-lucide-thermometer",
  "dataStruct": [
    { "name": "temperature", "description": "Ambient temperature", "type": "double", "isArray": false,
      "unit": "celsius", "isMandatory": true, "aggregation": "avg_min_max", "encrypted": true, "isDeviceCharacteristic": false },
    { "name": "humidity", "description": "", "type": "double", "isArray": false,
      "unit": "%RH", "isMandatory": false, "aggregation": "avg_min_max", "encrypted": false, "isDeviceCharacteristic": false },
    { "name": "battery", "description": "", "type": "integer", "isArray": false,
      "unit": "percent", "isMandatory": false, "aggregation": "min", "encrypted": false, "isDeviceCharacteristic": true }
  ],
  "decoder": { "type": "object" },
  "tags": ["indoor", "lorawan"],
  "hierarchy": { "vendor": "Milesight", "type": ["temperature", "humidity"], "model": "EM300-TH", "version": "v1" },
  "batteryType": "LITHIUM_ION_3V6",
  "batteryCapacity": 2600,
  "batteryLowLevel": 3300,
  "dynamicLocation": false,
  "dataEncrypted": false,
  "attributes": [ { "type": "site", "params": [ { "key": "building", "values": ["B1"] } ] } ],
  "timezone": "Europe/Paris"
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
  "icon": "i-lucide-thermometer",
  "dataStruct": [ "... as sent, with defaults applied ..." ],
  "decoder": { "type": "object" },
  "tags": ["indoor", "lorawan"],
  "hierarchy": { "vendor": "milesight", "type": ["temperature", "humidity"], "model": "em300-th", "version": "v1" },
  "batteryType": "LITHIUM_ION_3V6",
  "batteryCapacity": 2600,
  "batteryLowLevel": 3300,
  "dynamicLocation": false,
  "dataEncrypted": false,
  "attributes": [ { "type": "site", "params": [ { "key": "building", "values": ["B1"] } ] } ],
  "timezone": "Europe/Paris",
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
      "name": "Milesight EM300-TH", "description": "Temperature and humidity sensor", "icon": "i-lucide-thermometer",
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
| Aggregation | `none`, `sum`, `avg_min_max`, `min`, `max`, `count`, `count_distinct`, `first`, `last`, `increase`, `counter`, `compact` — always use the `/aggregations` API for constraints and labels |
| Unit | about 190 values — always use the `/units` API, never hard-code the list |
| Battery type | `LITHIUM_POLYMER_3V7`, `LITHIUM_POLYMER_7V4`, `LITHIUM_ION_3V0`, `LITHIUM_ION_3V6`, `NIMH_1V2`, `NIMH_2V4`, `NIMH_3V6`, `NIMH_4V8`, `UNKNOWN_BATTERY_TYPE`, `MAINS_POWERED` (upper case, as is). `MAINS_POWERED` = no battery, powered by the mains: capacity and low level are forced to 0 by the backend |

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
| isDeviceCharacteristic | non-array `integer` / `double`, unit `mV`, `V`, `percent`, `latitude`, `longitude`, `altitude` or `accuracy_meter`, not encrypted; at most one field per characteristic; latitude and longitude together |
| batteryCapacity / batteryLowLevel | integers, 0 to 10000000 mAh / 0 to 100000 mV |
| timezone | IANA region name or `UTC` (no fixed offset), empty means `UTC` |
| dynamicLocation | forced to `true` by the front-end when a latitude / longitude device characteristic exists |
| attributes | ≤ 20 types, unique; ≤ 20 unique keys per type, at least one; type and key `^[A-Za-z0-9_.-]{1,64}$`; ≤ 10 values per key, each ≤ 256 characters |
| encrypted | not on `boolean` fields, not on device characteristic fields; chosen when the field is created (with the family or added by an update), unchanged afterward |
| decoder | `object` |

## i18n

Use a dedicated translation file for this feature, one per locale (in this application `i18n/<locale>/devices.json`
with the top-level key `devices`), registered in the i18n configuration next to the other feature files **after**
the files exist (see the integration checklist). Provide **every locale** of the application: the asset gives
English only, write the other languages yourself (about 600 keys, including the ~190 units; keep the unit symbols
untouched, translate the labels and notes). The menu label goes in the common translation file. Every key is listed in [assets/i18n.md](assets/i18n.md): the UI labels proposed for
these pages (`dev-family-ui-*`), the error and success slugs returned by the API (`dev-family-*`), the unit
categories (`dev-unit-cat-*`), the units (`dev-unit-*` and `dev-unit-*-note`) and the aggregations (`dev-aggr-*`
and `dev-aggr-*-note`).

UI keys added by the implementation feedback (all listed in the asset): `dev-family-ui-icon-none`,
`dev-family-ui-icon-clear`, `dev-family-ui-icon-custom`, `dev-family-ui-token-help` (comma rule of the badge inputs),
`dev-family-ui-model-help` (data model explanation), the standard sensor types `dev-family-type-grp-*` /
`dev-family-type-std-*` (values must be valid ASCII tokens in every language), plus `dev-family-ui-loading`,
`dev-family-ui-description-list`, `dev-family-ui-backend-timeout`, `dev-family-ui-retry` and
`dev-family-ui-field-unit-none`.

## Acceptance checklist

Before reporting the feature as done, check with a user having `ROLE_DEVICE_ADMIN` (fresh login):

- the aggregation select lists `compact` (label and note from the catalog) for every type, arrays included, next to
  `none` with both notes visible; a family with `latitude` in `compact` and `longitude` in `none` shows the pairing
  warning and its fix sets both to `compact`;
- the menu entry is visible, and hidden for a user without the role;
- the list loads, an empty result shows the empty state with **New device family**; cascading filters, tags (AND),
  name (debounced) and Reset work; reload and back keep the criteria;
- creation with a **new** vendor / model / version typed by hand, types and tags entered with commas and spaces, an
  icon picked in the grid, a standard sensor type picked in the user's language, a few data model fields;
- after save the URL holds the id and the form shows the normalized values; edit and save again;
- `shared` scope with a group (group admin), `public` only for a god admin;
- device defaults: the "applied at device creation only" alert is visible, and the warning appears in edition when a
  default is changed; battery type, capacity, low level and timezone (default: browser timezone) saved and reloaded; flagging a latitude / longitude device
  characteristic switches **Dynamic location** on and locks it; attributes added, edited and removed;
- a family of another user opens read-only; delete asks for a confirmation; a family in use can't be deleted;
- the pages are fully translated in every locale (no raw key displayed, including the reused components).
