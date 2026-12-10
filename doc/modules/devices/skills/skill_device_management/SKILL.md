---
name: skill_device_management
description: A skill to build the device management pages (device list per group, cross-group search, device detail in tabs with the lifecycle display, technical configuration update, associated groups, public id and logical deletion). Based on IoT Tower Control backend.
license: GPL-3.0
metadata:
  author: "disk91"
  version: "1.0.0"
---

# Device Management

## Overview

A **device** is a physical or logical object associated with one or more groups. It refers to a device family (data
model, defaults), carries identifiers (hardware ids, communication ids, customer id...), a lifecycle state, a battery
and location status, free attributes, and an optional data encryption.

This skill builds two front-end pages:

1. **Device list**: devices of a group (paginated) and cross-group search with filters; each row shows the lifecycle
   state and the actions allowed by the user roles on the device.
2. **Device detail**: the device in four tabs (functional, identification, configuration, danger zone), read-only or
   editable according to the user roles, with the full lifecycle and the current position of the device in it.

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
| `ADMIN` | Edit tabs 1 to 3, generate the public id, use the danger zone. |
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

## Page 1: device list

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

### Table columns

| Column | Content |
|---|---|
| Icon + name | Icon of the device (fallback: icon of the family, then a generic chip icon), name, description on hover. |
| Family | `familyName` (link to the family page when the user can see it). |
| State | Badge `dev-state-<state>` with the phase color + sub-state chips. Deleted devices are greyed. |
| Last seen | `lastSeenDateMs` relative ("5 min ago"), "never" when 0. |
| Battery | `batteryPercent` gauge when ≥ 0, else `batteryLevel` mV when > 0, red when `batteryLevel <= batteryLowLevel` (and low level > 0). |
| Customer id | `customerId`. |
| Groups | `associatedGroups` names as chips (only the groups of the user are returned). |
| Actions | View (always), Edit (`ADMIN`), Delete (`ADMIN`, not for deleted devices). |

A row with `matchingInstances > 1` shows a small counter next to the name (`dev-device-ui-instances`).
Click on a row → device detail page.

## Page 2: device detail (tabs)

Load the device with `GET /{id}`. The header shows the icon, the name, the state badge, the family name, and the
roles of the user as small chips (`dev-role-<role>`). All the inputs are read-only without the `ADMIN` role, and for
a deleted device (show the banner `dev-device-ui-deleted-banner`).

Each tab 1 to 3 has its own "Save" button sending only the fields of that tab which changed
(`buildUpdateBody(original, edited)` of the assets). After a save, replace the page data with the returned device.

### Tab 1: functional information

- **Name** (required), **description** (multi-line), **icon** (same 60 icons picker as the device family skill,
  `i-lucide-<name>`; an unknown value is shown as "not in the list").
- **Battery**: current level (`batteryPercent` %, or `batteryLevel` mV), date of the last measure (`batteryUpdateMs`),
  the low level indicator; read-only (measures come from the device data).
- **Updates**: last seen (`lastSeenDateMs`), last restart (`lastRestartDateMs`), last modification (`updatedOnMs` by
  `updatedBy`), creation (`creationOnMs` by `creationBy`).
- **Customer id** (editable).
- **State**: the lifecycle display described above.
- **Firmware version** (editable).
- **Location**: see the dedicated section below.
- **Attributes**: an editable table type / key / values (one or more values per key). Show the rules of the key
  prefixes (`dev-device-ui-attr-rules`) with an icon per row: lock (encrypted when the device is encrypted: no prefix,
  `hide_`), magnifier (searchable, never encrypted: `clear_`, `chide_`), eye-off (hidden for the users without WRITE:
  `hide_`, `chide_`). Rows with `********` values are shown locked and not editable.

#### Location block

The location fills the whole `DevLocation` structure, not only a GPS position: coordinates, altitude, accuracy, a
**floor** and a **referential** (building, site name or custom map id). The location returned by the API is always
decrypted.

- **A map is always displayed** with the **Google Maps JavaScript API**. The front-end uses its own Google key, used
  only for the map display and restricted to the site domain (HTTP referrer restriction in the Google console); it is
  part of the front-end configuration (e.g. `NUXT_PUBLIC_GOOGLE_MAPS_KEY`). The address resolution never uses this key:
  it always goes through the backend API (the backend key is never exposed). It shows the marker and the accuracy circle when a location exists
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

### Tab 2: identification

- **Device id** (read-only, copy button).
- **Public id**: value or "not generated", a button **Generate** (`ADMIN`) calling `PUT /{id}/publicid`; when a public
  id exists the button becomes **Regenerate** with a confirmation (`dev-device-ui-publicid-regenerate-confirm`: the
  previous id stops working).
- **Hardware ids**: editable list of type + id (e.g. `MAC` / `10:10:10:10:10:10`).
- **Near field id**, **onboarding id** (editable).
- **Data stream id** and **master device** (`instanceOfId`, link to the master device detail): read-only.

### Tab 3: configuration

- **Device family**: picker among the families accessible to the user (reuse the family search of the device family
  skill). Note under it: `dev-device-ui-family-defaults-note` (the family defaults are not applied again).
- **Hardware version** (editable), **FUOTA protocol** (displayed **greyed / disabled**, not editable for now).
- **Battery**: type (select with the battery type labels), capacity (mAh), low level (mV).
- **Timezone**: searchable select of the IANA zones (`Intl.supportedValuesOf('timeZone')` + `UTC`).
- **Billing group**: empty or one of the groups where the user is group admin / local group admin; "none" to remove
  (sends `""`). A billing group not visible to the user is returned empty: show "not visible" when the device had one.
- **Dynamic location** switch: when switched on, the static location input of tab 1 is disabled. Suggest switching it
  on when the device family has position characteristic fields (latitude + longitude).
- **Data encryption** switch with the warning `dev-device-ui-encryption-warning` (the stored data are not converted,
  only the new data and the device structure). Confirmation dialog before saving a change.

### Tab 4: danger zone

A red-bordered tab, only enabled for `ADMIN` (read-only content otherwise). Each block has its own action button and
a confirmation dialog repeating the device name.

- **Communication ids**: editable list type / key / values (e.g. `lorawan` / `deveui` / `70B3D57ED0001234`). Warning
  `dev-device-ui-comid-warning`: the device will be identified by these values for the data reception. Error
  `dev-device-comid-used` when another device uses one of them.
- **Associated groups**: the current groups (only those visible to the user), a "Remove" button per group and an "Add a
  group" picker (groups where the user is group admin / local admin, not already associated). The call sends only the
  additions and the removals. Removing the last group is refused (`dev-device-groups-last`). When the user removes the
  group giving its access, the response contains no role: go back to the list.
- **Delete the device** (logical deletion): `DELETE /{id}` after a confirmation where the user types the device name.
  Then show the success message `dev-device-deleted-ok` and go back to the list.

### Error handling

- 400: show the translated `message` near the field when it can be mapped (`FIELD_ERRORS` of the assets), otherwise
  in a toast.
- 403: toast with the translated message; for `dev-device-forbidden` on the detail, show an "access denied" page.
- 404: "device not found" page (`dev-device-not-found`) or group not found in the list.
- 418: toast `dev-device-suspicious-input`, do not retry automatically.

## API endpoints

| Method | Path | Body / query | Response |
|---|---|---|---|
| GET | `/devices/1.0/device/group/{groupId}` | `page`, `size`, `subGroups` (default view, hidden states excluded) | `DeviceListResponse` |
| POST | `/devices/1.0/device/search` | `DeviceSearchBody` | `DeviceListResponse` |
| GET | `/devices/1.0/device/{id}` | | `DeviceResponse` |
| PUT | `/devices/1.0/device/{id}` | `DeviceUpdateBody` | `DeviceResponse` |
| PUT | `/devices/1.0/device/{id}/publicid` | | `{ publicId }` |
| PUT | `/devices/1.0/device/{id}/groups` | `{ add: [], remove: [] }` | `DeviceResponse` |
| DELETE | `/devices/1.0/device/{id}` | | `ActionResult` (`dev-device-deleted-ok`) |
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

## Validation rules (client-side summary)

The backend verifies everything again; these rules give an immediate feedback (see `validateDevice()` in the assets).

| Field | Rule | Error slug |
|---|---|---|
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

- [ ] The list of a group and the cross-group search work; `LOST`, `TRASHED` and `DELETED` devices never appear in the
      default views and are found with the states filter or the "All states" switch.
- [ ] A master device is listed once, never its instances; the instances counter is shown when > 1.
- [ ] Actions are shown from the `roles` of each device, never from the global user roles.
- [ ] The state badge and the sub-state chips are translated; the detail shows the whole lifecycle with the current state.
- [ ] Tabs 1-3 send only the modified fields; tab inputs are read-only without `ADMIN` and for deleted devices.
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
