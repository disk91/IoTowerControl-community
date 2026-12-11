---
name: skill_device_management
description: A skill to build the device management pages (devices in the side menu under their group, group page with device summary, map and searchable table, cross-group search, device detail in tabs with the lifecycle display, technical data, device update, associated groups, public id and logical deletion). Based on IoT Tower Control backend.
license: GPL-3.0
metadata:
  author: "disk91"
  version: "1.1.0"
---

# Device Management

## Overview

A **device** is a physical or logical object associated with one or more groups. It refers to a device family (data
model, defaults), carries identifiers (hardware ids, communication ids, customer id...), a lifecycle state, a battery
and location status, free attributes, and an optional data encryption.

This skill builds the following front-end parts:

1. **Side menu**: under each group, its sub-groups then its first devices (light name list).
2. **Group page**: number of devices, recently active devices, map of the devices and the device table of the group
   (paginated, quick search and advanced filters); selecting a row highlights the device on the map.
3. **Device list / cross-group search** (optional): devices of all the groups of the user with filters.
4. **Device detail**: the device in five tabs (overview, technical data, history, alerts, edit), the edit tab being reserved to
   the `ADMIN` role on the device, with the full lifecycle and the current position of the device in it.
   A **Statistics** tab (frames received / lost, radio quality, real time frames) can be added with the skill
   `skill_device_statistics` of the capture module. A **Data** tab (history charts of the decoded values: measures,
   states, texts) can be added with the skill `skill_device_data` of the data module.

The user needs at least a device role (`ROLE_DEVICE_READ`, through its global roles or the ACL of a group) to reach
these parts; the backend decides for each group and each device.

Data structures, an API client and helper functions are given in [assets/device_management.md](assets/device_management.md).
All translation keys (UI labels, error messages, states, sub-states, roles) are given in [assets/i18n.md](assets/i18n.md).

## When to use this skill

When you need the screens to browse, search, view and administrate the devices, or when another screen needs to link
to a device detail or to pick a device (the search can be reused as a picker).

## How to use this skill

Examples are written in TypeScript for Nuxt 4 / Nuxt UI but can be adapted to any framework. Every API returns an
error with the `ActionResult` structure `{ "status": "...", "message": "<i18n slug>" }`; the `message` is always an
i18n key of [assets/i18n.md](assets/i18n.md) and must be displayed translated.

### Integration checklist (read first)

- Never compute the rights in the front-end (global roles, ACLs, group hierarchy): all the device rights are decided
  by the backend through the users module. Use the `roles` array returned **for each device** (`READ`, `WRITE`,
  `ADMIN`, `CONFIG`) to show the actions, and rely on the API errors (`403`) for the rest.
- The default views (group list, search without state) never show the `LOST`, `TRASHED` and `DELETED` devices
  (`HIDDEN_STATES` of the assets). They are only reachable through the advanced filters: select their state in the
  states filter, or switch on "All states" (`allStates: true`).
- A device having an `instanceOfId` is never listed: its master device is listed instead, once. Show the
  `matchingInstances` counter when it is greater than 1 ("3 matching instances").
- The update is partial: send **only the modified fields** (`null` / absent = unchanged). Lists (hardware ids,
  attributes, communication ids) replace the whole list, send the full edited list.
- Values `********` in the attributes are hidden values the user can't read (no WRITE role). Leave them as they are:
  sent back unchanged, the stored value is kept. Never offer to edit them.
- The family defaults (battery, timezone, encryption, attributes) are applied **only when a device is created**.
  Changing the family of a device does not change its battery, timezone or attributes: say it near the family picker.
- Changing `dataEncrypted` converts the device structure but **not the data already stored**: show a confirmation.
- Associated groups are changed with **additions and removals** (`PUT /{id}/groups`), never by sending the list.
- The danger zone actions (communication ids, groups, deletion) always require an explicit confirmation dialog.

## Roles and actions

| Role on the device | What the user can do in the pages |
|---|---|
| `READ` | View the list entry and the detail (all tabs read-only). |
| `WRITE` | Same as READ, plus the hidden attributes values (`hide_`, `chide_`) are visible. |
| `ADMIN` | Use the edit tab: update blocks, generate the public id, danger zone. |
| `CONFIG` | Send functional configuration requests (not available yet, show nothing). |

- The list of a given group requires `READ` on the group: when the API returns `dev-device-group-forbidden`, show the
  message and propose the cross-group search instead.
- With the sub-groups option, the backend verifies each sub-group: a sub-group where the user has no role (`READ` for
  the group list, any device role for the search) is skipped silently, its devices are not listed. Do not expect the
  result to cover the whole hierarchy displayed in the group selector.
- Adding / removing a group, or setting a billing group, also requires the user to be group admin or local group
  admin of that group: propose only the groups where the user has this role (see the groups API of the users module);
  the backend verifies it again.
- `ROLE_GOD_ADMIN` sees every device with all the roles.

## Device lifecycle

The lifecycle state (`devState`) and the sub-state (`subState`, bitfield) must be displayed everywhere the device
appears: a colored badge in the list, the full lifecycle in the detail.

### States (`DeviceState`)

`devState` holds **one single value** of the enum below; `devStateDateMs` gives the date of the last change. The
phase is only a display grouping.

| State | Phase | Meaning |
|---|---|---|
| `IDENTIFIED` | Preparation | The device IDs have been created into the platform (state of a new device). |
| `ASSOCIATED` | Preparation | The device is associated to a physical device, the physical device exists. |
| `STORED` | Preparation | The device is stored into an inventory. |
| `COMMISSIONED` | Preparation | Declared on the telco networks, telco IDs are associated. |
| `AFFECTABLE` | Deployment | The device can be affected to a user or a group. |
| `AFFECTED` | Deployment | The device is affected to a user or a group. |
| `ACTIVATED` | Deployment | Activated on the communication networks and able to send data. |
| `OPEN` | Operation | The device data can flow into the platform. |
| `ACTION_PENDING` | Operation | An upgrade or a new configuration is pending (see the sub-state). |
| `ACTION_DONE` | Operation | The pending action has been executed, to be acknowledged (see the sub-state). |
| `OUT_OF_SUBSCRIPTION` | Operation | User or network subscription expired, no data flow (see the sub-state). |
| `DEFECTIVE` | Incident | The device is defective and needs to be replaced. |
| `LOST` | Incident | The device is lost. Hidden from the default views. |
| `RETURNABLE` | End of life | Can be returned to the manufacturer or the solution provider. |
| `RETURNED` | End of life | Returned to the manufacturer or the solution provider. |
| `TRASHED` | End of life | Trashed, can be removed from the platform. Hidden from the default views. |
| `RECYCLED` | End of life | Recycled (destroyed, not for reuse), can be removed from the platform. |
| `DELETED` | End of life | Logically deleted: hidden from the default searches, kept for history, not modifiable. |

Only the devices in `ACTIVATED`, `OPEN`, `ACTION_PENDING` or `ACTION_DONE` have their data received: show a
"data flowing" indicator (`dev-device-ui-data-flowing`) for these states and a "data blocked" one
(`dev-device-ui-data-blocked`) for the others (`isDataFlowing()` of the assets).

### Sub-states (`DevSubState`, bitfield, cumulative)

`subState` is an integer where several bits can be set at the same time; it completes the state.

| Constant | Bit | Related state | Meaning |
|---|---|---|---|
| `DEV_SUBSTATE_NONE` | `0x00` | any | No sub-state. |
| `DEV_SUBSTATE_UPGRADABLE` | `0x01` | `ACTION_PENDING` | A new firmware version can be installed. |
| `DEV_SUBSTATE_UPGRADED` | `0x02` | `ACTION_DONE` | Upgraded, to be acknowledged. |
| `DEV_SUBSTATE_CONFIGURABLE` | `0x04` | `ACTION_PENDING` | A new configuration is pending. |
| `DEV_SUBSTATE_CONFIGURED` | `0x08` | `ACTION_DONE` | Configuration applied, to be acknowledged. |
| `DEV_SUBSTATE_NWK_SUBSCRIPTION` | `0x10` | `OUT_OF_SUBSCRIPTION` | Network subscription expired: no data received from the network. |
| `DEV_SUBSTATE_USR_SUBSCRIPTION` | `0x20` | `OUT_OF_SUBSCRIPTION` | User subscription expired: no data sent to the platform. |

Example: `ACTION_PENDING` with `subState = 5` (`0x01 | 0x04`) shows the two chips "Upgradable" and "Configurable".

`0` means no sub-state. Decode it with `decodeSubState()` of the assets and show one chip per bit set.

### Lifecycle display (detail page)

- Show the **whole lifecycle** as a horizontal stepper grouped by phase (Preparation, Deployment, Operation, Incident,
  End of life) using `LIFECYCLE_PHASES` of the assets. Every state is visible, the current one is highlighted with the
  phase color, with the date of the last change (`devStateDateMs`, relative time + tooltip with the full date).
- For a state of the main flow (`IDENTIFIED` to `OPEN`), the previous states of the main flow are drawn as done
  (`isStateReached()`); incident and end-of-life states are drawn apart, never as "done".
- Show the sub-state chips under the stepper, and the translated note of the current state (`dev-state-<state>-note`).
- The state can't be changed in these pages (lifecycle transitions are made by business processes), except the
  logical deletion of the danger zone.

## Side menu

Under each group of the groups menu, show in this order: the sub-groups (hierarchy), then the devices of the group,
then the usual "create a sub-group" entry.

- The personal (virtual) group of the user, `user_<login>`, is a group like the others for all the device APIs: use its
  shortId as is.
- Load the devices with `GET /group/{groupId}/names?max=50` (one call per group of a tree where the user may have a
  device role: global device role for its own groups, a `ROLE_DEVICE_*` role in the ACL `roles` of a shared tree
  head). A refused group (403) simply shows no device.
- Show the first **5** devices (icon + name, link to the device page).
- When `total > 5`: add an entry **`[...]`**. If `total <= 50` it expands the list in place to all the devices
  (`[...] {count} more` / `Show less`); otherwise it opens the group page (`[...] All the {total} devices`).
- Reload the menu after a device rename, a group change or a deletion (event emitted by the device pages).

## Group page (devices of a group)

Opened by a click on a group of the side menu. When the user may read the devices of the group, the first tab of the
group page shows:

- **Summary** at the top:
  - number of devices of the group: `total` of `GET /group/{groupId}/names?max=1` (default view);
  - the **5 devices that sent data most recently**: `POST /search` with `{ groupId, sort: "lastSeen", size: 5 }`
    (most recent first, never seen devices at the end: keep those with `lastSeenDateMs > 0`), relative date;
  - **map** of the devices of the group: the first **500** devices loaded with `GET /group/{groupId}` by pages of 200
    (backend max page size), one marker per device having a location (`location.locationMs > 0`), red when the
    battery is low; `dev-device-ui-map-limit` when the group has more than 500 devices, `dev-device-ui-map-none` when
    no device is located.
- **Device table** below:
  - columns: device (icon, name linking to the device page, device `id`, instances counter), **communication ids in
    clear** (values not starting with `$ENC$` and not `********`), **battery** (colored badge, see the battery rule),
    firmware version, state badge + sub-state chips, last seen, a "view" button;
  - **server-side sort** by clicking the headers name, last seen, battery and firmware (`sort` / `order` of the list
    requests, see "List sorting"); default: name ascending; reset to page 0 when the sort changes;
  - **10 devices per page by default**, page size selector 10 / 25 / 50 / 100, `total` displayed, pagination;
  - quick search on the name (debounced) and a "Filters" panel with the advanced filters of the device list below
    (identifier, attribute key / value, states with the hidden section, all states, tags, sub-groups);
  - a click on a row **selects** the device and highlights it on the map (bigger marker, tooltip, pan); when the
    device is not on the map show `dev-device-ui-map-not-located`.

### Battery color rule

The battery level is colored by comparing it with the known low level of the device (`batteryLowLevel`, mV):
red when `batteryLevel <= batteryLowLevel`, orange when `batteryLevel <= batteryLowLevel × 1.1`, green above. Without
a low level the percentage is used (red ≤ 10 %, orange ≤ 20 %), grey without any measure (`deviceBatteryStatus()`
of the assets).

## Page 1: device list (cross-group search)

### Layout

- Header: title, a **group selector** (groups of the user, with "All my groups" as first entry), a search field and a
  "Filters" button opening the advanced filters.
- "All my groups" or any filter → `POST /search`; a group without filter → `GET /group/{groupId}`. Keep the filters in
  the URL query so a link / back navigation restores the search.
- Advanced filters: name (free text), identifier (`anyId`: exact id, public id, hardware id, near field id, customer
  id, onboarding id, data stream id or communication id like a DevEUI), attribute key + value (only clear values are
  searchable: show the help `dev-device-ui-search-attr-help`), states (multi-select with the state labels, **all**
  the states, the hidden ones in a separate "Hidden by default" section `dev-device-ui-states-hidden`), the "All
  states" switch (`dev-device-ui-all-states`, help `dev-device-ui-all-states-help`, disabled when states are
  selected), tags (chips), include the sub-groups (when a group is selected).
- When the hidden states are not searched, show under the list the hint `dev-device-ui-hidden-hint` with a link
  opening the advanced filters.
- Pagination: page size selector (25 / 50 / 100), `total` results; reset to page 0 when a filter changes.

### Light device list (selectors)

To compose a list of devices of a group (select box, picker, side menu), use `GET /group/{groupId}/names?max=x`
instead of the full list: it returns only `{ id, name }`, sorted by name, and `total`, the number of devices of the
group (same content as the group list: instances replaced by their master device, hidden states excluded, no
sub-groups). When `total` is greater than the number of entries, show the hint `dev-device-ui-names-more` ("{shown}
of {total} devices") and offer the full device list / search to reach the others.

### Table columns

| Column | Content |
|---|---|
| Icon + name | Icon of the device (fallback: icon of the family, then a generic chip icon), name, description on hover. |
| Family | `familyName` (link to the family page when the user can see it). |
| State | Badge `dev-state-<state>` with the phase color + sub-state chips. Deleted devices are greyed. |
| Last seen | `lastSeenDateMs` relative ("5 min ago"), "never" when 0. |
| Battery | `batteryType` `MAINS_POWERED`: plug icon + `dev-device-ui-bat-mains`, no gauge (no battery). Otherwise `batteryPercent` gauge when ≥ 0, else `batteryLevel` mV when > 0, red when `batteryLevel <= batteryLowLevel` (and low level > 0). Use `batteryStatus()` (assets). |
| Customer id | `customerId`. |
| Groups | `associatedGroups` names as chips (only the groups of the user are returned). |
| Actions | View (always), Edit (`ADMIN`), Delete (`ADMIN`, not for deleted devices). |

A row with `matchingInstances > 1` shows a small counter next to the name (`dev-device-ui-instances`).
Click on a row → device detail page.

## Page 2: device detail (tabs)

Load the device with `GET /{id}`. The header shows the icon, the name, the description, the state badge, the family
name (link to the family page for the device administrators), and the roles of the user as small chips
(`dev-role-<role>`). A deleted device shows the banner `dev-device-ui-deleted-banner` and is never editable.

| Tab | Content | Access |
|---|---|---|
| Overview | Location map, battery, identifiers, lifecycle, attributes, tags, associated groups | `READ` |
| Technical data | Every field of the device, read-only | `READ` |
| History | Modifications of the device: who, when, why (most recent first) | `READ` |
| Alerts | Placeholder (`dev-device-ui-alerts-coming`), alerts to come | `READ` |
| Edit | Update blocks and danger zone | `ADMIN` (tab disabled with a lock icon otherwise) |

### Tab 1: overview

- **Location**: map with the marker and the accuracy circle (read-only), floor, referential, accuracy, altitude and
  date; badge "Dynamic location" when `dynamicLocation`; `dev-device-ui-location-none` without location.
- **Battery**: level in large colored digits (battery color rule), percentage bar, "low battery" badge, low level and
  date of the last measure.
- **Identifiers**: device id (copy button), public id, customer id, communication ids in clear, hardware ids.
- **Lifecycle**: the lifecycle display described above.
- **Attributes** (read-only, rule icons, hidden values locked), **tags**, **associated groups** (links to the group
  pages).

### Tab 2: technical data

All the fields, read-only, in sections: identification (id, public id, customer id, near field id, onboarding id,
data stream id, master device, hardware ids), configuration (family, firmware, hardware version, FUOTA, battery type,
capacity, low level, timezone, billing group, dynamic location, encryption), activity (last seen, last restart, last
battery measure, state date, last modification, creation), location (latitude, longitude, altitude, accuracy, floor,
referential, H3 cell, date), then the full communication ids and attributes (protected values shown locked).

### Tab 3: history

Read-only, available with any device role, also for a deleted device. Loaded when the tab is opened (not with the
device) with `GET /{id}/history?page=&size=`, the most recent first.

- Table columns: date (`dateMs`, user timezone, relative time in a tooltip), by, reason
  (`dev-history-reason-<reason lower case>`, `historyReasonLabel()` of the assets).
- "By" column (`historyAuthor()` of the assets): `self` → `dev-device-ui-history-you`; `system` →
  `dev-device-ui-history-system` with the source after `system:` in a tooltip (e.g. `chirpstack-v4`); otherwise
  `dev-device-ui-history-user`. The API does not expose the identity of the other users: never display the raw
  login hash.
- Pagination as the device table, `total` entries; empty → `dev-device-ui-history-empty`.
- Reload the first page after a save made from the edit tab.

### Tab 4: alerts

Empty for now.

### Tab 5: edit (`ADMIN`)

One card per block, each with its own "Save" / "Cancel" buttons sending only the fields of that block which changed
(`buildUpdateBody(original, edited)` of the assets). After a save, replace the page data with the returned device.

| Block | Fields |
|---|---|
| General information | name (required), description, icon (60 icons picker of the device family skill), customer id, firmware version |
| Location | the location block below |
| Attributes | editable type / key / values, rule icons, rules help `dev-device-ui-attr-rules`, hidden values locked |
| Identification | public id (generate / regenerate), hardware ids, near field id, onboarding id |
| Configuration | family, hardware version, FUOTA (greyed), battery, timezone, billing group, dynamic location, data encryption |
| Danger zone | communication ids, associated groups, deletion |

The detailed rules of each field follow (unchanged from the previous organization in tabs).

#### General information

- **Name** (required), **description** (multi-line), **icon** (same 60 icons picker as the device family skill,
  `i-lucide-<name>`; an unknown value is shown as "not in the list").
- **Customer id**, **firmware version** (editable).
- The measures (battery, activity dates) are read-only, they come from the device data: they are in the overview and
  technical data tabs.
- **Attributes**: an editable table type / key / values (one or more values per key). Show the rules of the key
  prefixes (`dev-device-ui-attr-rules`) with an icon per row: lock (encrypted when the device is encrypted: no prefix,
  `hide_`), magnifier (searchable, never encrypted: `clear_`, `chide_`), eye-off (hidden for the users without WRITE:
  `hide_`, `chide_`). Rows with `********` values are shown locked and not editable.

#### Location block

The location fills the whole `DevLocation` structure, not only a GPS position: coordinates, altitude, accuracy, a
**floor** and a **referential** (building, site name or custom map id). The location returned by the API is always
decrypted.

- **A map is always displayed** with **Leaflet**, whose tiles come from a configurable provider: OpenStreetMap by
  default (no key), Google through the official **Map Tiles API** (session + 2D tiles, key required), or any custom
  tile URL (Mapbox, MapTiler…). The front-end configuration holds the provider and its key (`MAP_PROVIDER`,
  `MAP_API_KEY`, `MAP_TILE_URL`, `MAP_ATTRIBUTION`, env `NUXT_PUBLIC_MAP_*`); the key is used only for the map display
  and must be restricted to the site domain (HTTP referrer restriction). When the Google session can't be created the
  map falls back to OpenStreetMap. The address resolution never uses this key: it always goes through the backend API
  (the backend key is never exposed). It shows the marker and the accuracy circle when a location exists
  (`location.locationMs > 0`), otherwise the map is centered on a default area with the message
  `dev-device-ui-location-none`. Under the map: floor, referential, altitude, accuracy and date
  (`dev-device-ui-location-date`).
- **Dynamic location** (`dynamicLocation` true): everything is read-only, with the note `dev-device-ui-location-dynamic`.
- **Static location** (`dynamicLocation` false) and `ADMIN` role: the edition is available.
  1. **Address search**: an input `dev-device-ui-address` with a "Search" button calls
     `POST /common/1.0/geocoding/address` with `{ address, language }` (language of the user interface). Show the
     candidates (`formattedAddress` + precision `dev-device-ui-geoc-type-<locationType>`) in a list; the first one is
     preselected. Choosing a candidate moves the marker and fills latitude, longitude and accuracy. An empty list shows
     `dev-device-ui-address-not-found`. Never call the search on each key stroke (the calls are billed and limited per
     user): only on the button / Enter key, and disable the button while a call is running. On 429, show the message
     and disable the button for 60 seconds.
  2. **Map adjustment**: click on the map or drag the marker to correct the position (accuracy set to 10 m by
     default after a manual placement, editable).
  3. **Manual input**: latitude, longitude, altitude (m), accuracy (m).
  4. **Floor** (`dev-device-ui-floor`, free text, e.g. `2`, `B1`, `roof`) and **referential**
     (`dev-device-ui-referential`, e.g. a building name; help `dev-device-ui-referential-help`).
  5. "Save the location" sends `location` with all these fields (`buildLocationBody()` of the assets); the server sets
     the date and computes the H3 cell. The address itself is not stored.
- When the device data are encrypted, show the note `dev-device-ui-location-encrypted` (the position, the floor and
  the referential are stored encrypted, the altitude and the accuracy in clear; the API always returns them decrypted).

#### Identification

- **Device id** (read-only, copy button).
- **Public id**: value or "not generated", a button **Generate** (`ADMIN`) calling `PUT /{id}/publicid`; when a public
  id exists the button becomes **Regenerate** with a confirmation (`dev-device-ui-publicid-regenerate-confirm`: the
  previous id stops working).
- **Hardware ids**: editable list of type + id (e.g. `MAC` / `10:10:10:10:10:10`).
- **Near field id**, **onboarding id** (editable).
- **Data stream id** and **master device** (`instanceOfId`, link to the master device detail): read-only.

#### Configuration

- **Device family**: picker among the families accessible to the user (reuse the family search of the device family
  skill). Note under it: `dev-device-ui-family-defaults-note` (the family defaults are not applied again).
- **Hardware version** (editable), **FUOTA protocol** (displayed **greyed / disabled**, not editable for now).
- **Battery**: type (select with the battery type labels), capacity (mAh), low level (mV). With `MAINS_POWERED` (no
  battery, powered by the mains) hide capacity and low level, show `dev-device-ui-bat-mains-note`, do not send them
  (ignored by the backend); the battery measure shows the plug, never a 100 % gauge. Leaving `MAINS_POWERED` makes the
  battery level unknown until the next measure.
- **Timezone**: searchable select of the IANA zones (`Intl.supportedValuesOf('timeZone')` + `UTC`).
- **Billing group**: empty or one of the groups where the user is group admin / local group admin; "none" to remove
  (sends `""`). A billing group not visible to the user is returned empty: show "not visible" when the device had one.
- **Dynamic location** switch: when switched on, the static location block is disabled. Suggest switching it
  on when the device family has position characteristic fields (latitude + longitude).
- **Data encryption** switch with the warning `dev-device-ui-encryption-warning` (the stored data are not converted,
  only the new data and the device structure). Confirmation dialog before saving a change.

#### Danger zone

A red-bordered card at the bottom of the edit tab. Each block has its own action button and a confirmation dialog.

- **Communication ids**: editable list type / key / values (e.g. `lorawan` / `deveui` / `70B3D57ED0001234`). Warning
  `dev-device-ui-comid-warning`: the device will be identified by these values for the data reception. Error
  `dev-device-comid-used` when another device uses one of them.
- **Associated groups**: the current groups (only those visible to the user), a "Remove" button per group and an "Add a
  group" picker (groups where the user is group admin / local admin, not already associated). The call sends only the
  additions and the removals. Removing the last group is refused (`dev-device-groups-last`). When the user removes the
  group giving its access, the response contains no role: go back to the list.
- **Delete the device** (logical deletion): `DELETE /{id}` after a confirmation where the user types the device name.
  Then show the success message `dev-device-deleted-ok` and go back to the group page.

### Error handling

- 400: show the translated `message` near the field when it can be mapped (`FIELD_ERRORS` of the assets), otherwise
  in a toast.
- 403: toast with the translated message; for `dev-device-forbidden` on the detail, show an "access denied" page.
- 404: "device not found" page (`dev-device-not-found`) or group not found in the list.
- 418: toast `dev-device-suspicious-input`, do not retry automatically.

## API endpoints

| Method | Path | Body / query | Response |
|---|---|---|---|
| GET | `/devices/1.0/device/group/{groupId}` | `page`, `size`, `subGroups`, `sort`, `order` (default view, hidden states excluded) | `DeviceListResponse` |
| GET | `/devices/1.0/device/group/{groupId}/names` | `max` (required, 1..1000), `sort`, `order` | `DeviceNameListResponse` |
| POST | `/devices/1.0/device/search` | `DeviceSearchBody` | `DeviceListResponse` |
| GET | `/devices/1.0/device/{id}` | | `DeviceResponse` |
| PUT | `/devices/1.0/device/{id}` | `DeviceUpdateBody` | `DeviceResponse` |
| PUT | `/devices/1.0/device/{id}/publicid` | | `{ publicId }` |
| PUT | `/devices/1.0/device/{id}/groups` | `{ add: [], remove: [] }` | `DeviceResponse` |
| DELETE | `/devices/1.0/device/{id}` | | `ActionResult` (`dev-device-deleted-ok`) |
| GET | `/devices/1.0/device/{id}/history` | `page`, `size` | `DeviceHistoryResponse` |
| POST | `/common/1.0/geocoding/address` | `{ address, language }` | `{ results: AddressCandidate[] }` (empty when not found) |

### Example: search

```http
POST /devices/1.0/device/search
Authorization: Bearer <jwt>
Content-Type: application/json

{
  "name": "meeting",
  "states": ["OPEN", "ACTION_PENDING"],
  "attributeKey": "clear_site",
  "attributeValue": "paris",
  "allStates": false,
  "page": 0,
  "size": 50
}
```

```json
{
  "devices": [
    {
      "id": "6650f1c2a1b2c3d4e5f60718",
      "name": "Meeting room sensor",
      "icon": "i-lucide-thermometer",
      "familyId": "6650f1c2a1b2c3d4e5f60001",
      "familyName": "TH-100",
      "devState": "OPEN",
      "subState": 4,
      "devStateDateMs": 1765000000000,
      "lastSeenDateMs": 1765350000000,
      "batteryLevel": 3600,
      "batteryPercent": 80,
      "batteryLowLevel": 3300,
      "customerId": "CUST-0001",
      "tags": ["indoor"],
      "dataEncrypted": false,
      "matchingInstances": 1,
      "associatedGroups": [ { "groupId": "JHSLJKZHDJZL", "name": "Building A" } ],
      "roles": ["READ", "ADMIN"]
    }
  ],
  "page": 0,
  "size": 50,
  "total": 1
}
```

### Example: light name list

```http
GET /devices/1.0/device/group/JHSLJKZHDJZL/names?max=3
Authorization: Bearer <jwt>
```

```json
{
  "total": 124,
  "devices": [
    { "id": "6650f1c2a1b2c3d4e5f60718", "name": "Boiler room" },
    { "id": "6650f1c2a1b2c3d4e5f60720", "name": "Meeting room A" },
    { "id": "6650f1c2a1b2c3d4e5f60731", "name": "Meeting room B" }
  ]
}
```

Errors: `dev-device-max-invalid` (400, `max` missing or out of 1..1000), `dev-device-group-forbidden` (403, no `READ`
on the group), `dev-device-group-not-found` (404).

### Example: update

```http
PUT /devices/1.0/device/6650f1c2a1b2c3d4e5f60718
Content-Type: application/json

{
  "name": "Meeting room sensor - 2nd floor",
  "dynamicLocation": false,
  "location": { "latitude": 48.8566, "longitude": 2.3522, "altitude": 35, "accuracy": 10,
                "floor": "2", "referential": "Building A" },
  "attributes": [
    { "type": "site", "params": [
      { "key": "clear_site", "values": ["paris"] },
      { "key": "hide_code", "values": ["********"] }
    ] }
  ]
}
```

## List data and sorting

### Data of a list element

Each element of `GET /group/{groupId}` and `POST /search` contains, in addition to the summary of the device:

- `communicationIds`: the communication identifiers (`type` / `params`), **never encrypted** (they identify the
  device at the data reception), for the communication ids column;
- `location`: the last location, **always decrypted by the backend** (`DevLocation`, same structure as the detail),
  for the map markers;
- `firmwareVersion`.

### About `location` (detail and list)

- `location` is **always present** in the detail (`GET /{id}`) and in the list elements: a device without any location
  has a `location` object with `locationMs: 0`, latitude and longitude 0 and `hexLocation: null`. Always test
  `location && location.locationMs > 0` before drawing a marker, never test the coordinates.
- `location` is `null` only when the backend can't decrypt it (encrypted device and server key missing or changed,
  logged as an error on the server): show `dev-device-ui-location-none`.
- With a dynamic location (`dynamicLocation: true`) the location comes from the device data: `locationMs` is the date
  of the last position received.

### List sorting

The three list requests accept a sort:

| Request | Parameters |
|---|---|
| `GET /group/{groupId}` and `GET /group/{groupId}/names` | query `sort`, `order` |
| `POST /search` | body `sort`, `order` |

- `sort`: `name` (default), `lastSeen`, `batteryLevel`, `firmwareVersion`; `order`: `asc` / `desc`. Without `order`:
  `lastSeen` is most recent first (`desc`), the others ascending.
- The sort applies on the displayed device (the master device for an instance). The devices **without value** (never
  seen, unknown battery `0`, no firmware version) are **always at the end**, whatever the order; equal values are
  sorted by name.
- `firmwareVersion` is sorted as a text (`1.10` comes before `1.9`).
- Errors: `dev-device-sort-invalid`, `dev-device-order-invalid` (400).

## Validation rules (client-side summary)

The backend verifies everything again; these rules give an immediate feedback (see `validateDevice()` in the assets).

| Field | Rule | Error slug |
|---|---|---|
| max (name list) | required, 1..1000 | `dev-device-max-invalid` |
| name | required, ≤ 100, no control characters | `dev-device-name-required` / `-too-long` / `-invalid` |
| description | ≤ 2000 | `dev-device-desc-too-long` |
| icon | `^[A-Za-z0-9_:./-]*$`, ≤ 64 | `dev-device-icon-invalid` |
| identifiers | ≤ 128, no control characters | `dev-device-nfid-invalid`, `-custid-`, `-onbid-`, `-hwid-` |
| versions / FUOTA | `^[A-Za-z0-9_.+: -]{0,64}$` | `dev-device-fw-invalid` / `-hw-invalid` / `-fuota-invalid` |
| battery capacity / low level | integer ≥ 0 | `dev-device-bat-capa-invalid` / `-bat-low-invalid` |
| timezone | IANA zone or `UTC` | `dev-device-timezone-invalid` |
| location | lat −90..90, lng −180..180, not 0,0, altitude −1000..100000, accuracy 0..1000000 | `dev-device-location-invalid` |
| floor | ≤ 64, no control characters | `dev-device-floor-invalid` |
| referential | ≤ 128, no control characters | `dev-device-referential-invalid` |
| address (search) | required, ≤ 256 | `common-geoc-address-required` / `common-geoc-address-invalid` |
| attribute type / key | `^[A-Za-z0-9_.-]{1,64}$`, unique | `dev-device-attr-type-invalid` / `-key-invalid` / `-dup` |
| attribute value | ≤ 256, never starting with `$ENC$` | `dev-device-attr-value-invalid` |

The lengths depend on the backend configuration (`devices.properties`), the values above are the defaults.

## i18n

All the keys are in [assets/i18n.md](assets/i18n.md): UI labels (`dev-device-ui-*`), errors (`dev-device-*`), states
(`dev-state-*` and `-note`), sub-states (`dev-substate-*`), roles (`dev-role-*`), battery types and the family /
encryption errors returned by the update. A unit test of the backend verifies that the keys of the module and the UI
keys used in this skill are present.

## Acceptance checklist

- [ ] The side menu shows, under each group, its sub-groups then its 5 first devices; `[...]` expands up to 50 devices
      or opens the group page beyond.
- [ ] The group page shows the number of devices, the 5 recently active devices, the map (500 devices max) and the
      device table (10 per page by default, page size selectable, quick search and advanced filters).
- [ ] Selecting a row of the group table highlights the device on the map.
- [ ] The battery color compares the level with the low level of the device.
- [ ] The edit tab is only available with the `ADMIN` role on the device; the alerts tab is a placeholder.
- [ ] The history tab shows date / by / reason, "You" or "Automatic update" when relevant, never a login hash.
- [ ] The group table sorts on the server (name, last seen, battery, firmware); the 5 recent devices use `sort: "lastSeen"`.
- [ ] The list of a group and the cross-group search work; `LOST`, `TRASHED` and `DELETED` devices never appear in the
      default views and are found with the states filter or the "All states" switch.
- [ ] Device selectors use the light name list (`/group/{groupId}/names?max=`), not the full list, and show
      "{shown} of {total} devices" when `total` is greater than the entries.
- [ ] A master device is listed once, never its instances; the instances counter is shown when > 1.
- [ ] Actions are shown from the `roles` of each device, never from the global user roles.
- [ ] The state badge and the sub-state chips are translated; the detail shows the whole lifecycle with the current state.
- [ ] Each edit block sends only its modified fields; the edit tab is unavailable without `ADMIN` and for deleted devices.
- [ ] Hidden attribute values (`********`) are never editable and are sent back unchanged.
- [ ] The static location (address search, map placement, coordinates, floor, referential) is only editable when the
      location is not dynamic; the map is always displayed.
- [ ] The address search is only triggered by the button / Enter, its 429 / 404 errors are handled.
- [ ] The FUOTA protocol is displayed greyed.
- [ ] The family change shows that the family defaults are not applied again.
- [ ] The encryption switch shows the warning on the stored data and asks for a confirmation.
- [ ] The billing group and the groups to add are limited to the groups where the user is group admin.
- [ ] Every danger zone action asks for a confirmation; the deletion requires typing the device name.
- [ ] Every error message is translated from its slug.
