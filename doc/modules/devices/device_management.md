## Device management API

Base path: `/devices/1.0/device`. All the endpoints require a complete login (`ROLE_LOGIN_COMPLETE`); the device rights
are verified by the service on the groups of the device. Errors use the `ActionResult` structure, messages are i18n
slugs listed in [i18n.md](./i18n.md#device-management).

### Rights

A device is associated with one or more groups (`associatedGroups`). A device role obtained on a group applies to the
group and all its sub-groups; it comes from the user global roles on the user groups, from the user ACLs, or from the
ACLs of an API key.

**Every right decision is made by the users module**, the devices module never computes a right from the user roles,
groups or ACLs (`DeviceAccessService` only wraps the users module functions):

- role on a group: `UserCommon.getUserWithRolesAndGroups(login, role, null, group, true)`, one call per device role
  and group; the roles on a device are the union of the roles on each of its groups;
- group displayed in a response (`associatedGroups`, billing group): the same function without role (the group
  belongs to the requester, directly, through a parent group or an ACL);
- groups searched by the cross-group search: the groups available to the requester given by
  `UserGroupRolesService.getAvailableGroups` (sub-groups included), each one verified with
  `getUserWithRolesAndGroups`;
- sub-groups (`subGroups` / `includeSubGroups`): each sub-group is verified, the role on the head group does not
  imply it (the users module rules may exclude a sub-group);
- the answers are memorized during a request only (`UserDeviceAccess`), never between requests.

**Virtual (personal) group**: every group parameter (`groupId` of the lists and of the search, groups added / removed,
billing group) accepts the virtual group of a user, `user_` followed by the user login (64 hexadecimal characters,
69 characters in all, longer than a standard group shortId). It is resolved by the groups module and the rights are
decided by the users module like any group: the owner of the virtual group gets its global device roles on it.

| Role | Allows |
|---|---|
| `ROLE_DEVICE_READ` | View the device. Required to list the devices of a group. |
| `ROLE_DEVICE_WRITE` | Load data for the device, view the hidden attributes (`hide_` / `chide_`), no configuration change. |
| `ROLE_DEVICE_ADMIN` | Create devices and modify their technical configuration (update, public id, groups, deletion). |
| `ROLE_DEVICE_CONFIG` | Send functional configuration change requests to the device (not yet exposed). |

- Any of the four roles on one of the device groups gives the read access to the device detail and the device
  appears in the cross-group search.
- A master device (target of the `instanceOfId` of other devices) is readable (READ only) when one of its instances is
  readable; actions on it always require a direct role.
- Changing the associated groups also requires `ROLE_GROUP_ADMIN` or `ROLE_GROUP_LADMIN` on each group added or removed;
  changing the billing group requires it on the new billing group.
- `ROLE_GOD_ADMIN` has all the rights on all the devices.
- The responses give the roles of the requester on each device (`roles`) so the front-end displays the matching actions.

### Endpoints

| Method | Path | Role | Description |
|---|---|---|---|
| GET | `/group/{groupId}?page=&size=&subGroups=` | READ on the group | Page of the devices of a group (default view) |
| GET | `/group/{groupId}/names?max=` | READ on the group | Id and name of the first `max` devices of a group, sorted by name, with the total |
| POST | `/search` | any device role | Search in all the accessible groups or in one group |
| GET | `/{id}` | any device role | Device detail |
| GET | `/{id}/history?page=&size=` | any device role | Modification history: who, when, why (most recent first) |
| PUT | `/{id}` | ADMIN | Technical configuration update |
| PUT | `/{id}/publicid` | ADMIN | Generate a new public id |
| PUT | `/{id}/groups` | ADMIN + group admin | Add / remove associated groups |
| DELETE | `/{id}` | ADMIN | Logical deletion |

### List and search

- Results are paginated (`page` from 0, `size` default `devices.device.search.default.page.size`, max
  `devices.device.search.max.page.size`), `total` counts all the pages.
- Sort (`DeviceSort`), query parameters `sort` / `order` of the group list and of the light name list, body fields
  `sort` / `order` of the search:
  - `sort`: `name` (default), `lastSeen` (`lastSeenDateMs`), `batteryLevel`, `firmwareVersion`; `order`: `asc` /
    `desc` (case insensitive). Without `order`, `lastSeen` is sorted most recent first, the others ascending;
  - the sort applies on the displayed device: the values of the master device for an entry coming from instances;
  - the devices without value (never seen, battery level 0 = unknown, no firmware version, no name) are always at the
    end, whatever the order; equal values are sorted by name then id;
  - `firmwareVersion` is compared as a text; errors `dev-device-sort-invalid`, `dev-device-order-invalid`.
- A device with an `instanceOfId` is replaced by its master device, listed once even when several instances match
  (`matchingInstances` gives the number of matching devices collapsed in the entry). The collapse is done by a MongoDB
  aggregation so the pagination stays exact.
- Default views hide the `LOST`, `TRASHED` and `DELETED` devices (`DeviceState.HIDDEN_BY_DEFAULT`): the group list
  always, the search when no state is given. Any device can be found with the advanced filters of the search:
  - `states` given: exactly these states are searched, hidden ones included (e.g. `["LOST"]`);
  - no `states` and `allStates: true`: all the states.
- Light name list (`/group/{groupId}/names?max=`), to compose a list (selector, picker): `{ total, devices: [ { id,
  name } ] }`. Same content as the group list (default view, sub-groups not included): instances replaced by their
  master device (id and name of the master device), hidden states excluded, sorted by name or by the requested `sort` / `order`. `max` is required, from 1
  to `devices.device.names.max.size` (`dev-device-max-invalid`); `total` is the number of devices of the group and can
  be greater than the list size. Only the id and the name are read from the database.
- Search criteria (combined with AND): `groupId` (+ `includeSubGroups`), part of the `name` (case insensitive),
  `anyId` (exact value of the id, public id, hardware id, near field id, customer id, onboarding id, data stream id or
  communication id), `attributeKey` + optional `attributeValue` (exact, clear values only: use `clear_` / `chide_`
  keys for searchable values), `states` (one of), `tags` (all).
- The list entries contain the summary of the device (including `firmwareVersion`), the family name, the
  communication ids (`communicationIds`, never encrypted), the location (`location`, decrypted, see below), the
  associated groups limited to the groups of the requester and the requester roles.

### Detail

Never returned: `dataEncryptionKey`, `billingPeriodStartMs`, `billingPeriodEndMs`, `lastMetadataVerificationMs`.
Encrypted data (location, attributes) are returned decrypted, the `hide_` / `chide_` attribute values are obfuscated
(`********`) without the WRITE role. The associated groups and the billing group are limited to the groups the
requester belongs to (directly or through a parent group). The family name is returned with the family id.

The communication ids (`communicationIds`) are returned in the detail and in the list entries; they are never
encrypted (they identify the device at the data reception and can be searched).

**Location (`location`, detail and list entries)**:

- the field is always present: a device that has never been located has a `location` object with `locationMs` 0,
  latitude / longitude 0 and `hexLocation` null; a client must test `locationMs > 0`, never the coordinates;
- it is returned decrypted (`Device.getLocation(devicesKey)`): for an encrypted device the coordinates come from the
  encrypted H3 cell (resolution 15, center of the cell), the floor and the referential are decrypted;
- it is `null` only when the decryption fails (encrypted device with a missing or changed server key, wrong device
  key): an error `[devices] Unable to decrypt the location of device ...` is logged and the rest of the device is
  returned;
- with `dynamicLocation` the location is updated from the device data (`locationMs` = date of the last position),
  otherwise it is the static location set by the update.

### Update (device admin)

Every null field of `DeviceUpdateBody` is left unchanged, lists replace the existing value. All the fields are verified
before any change; nothing is saved when one is invalid.

- Not modifiable: `instanceOfId`, `dataStreamId`, `devState`, `subState`, `devStateDateMs`, `lastSeenDateMs`,
  `lastRestartDateMs`, `lastMetadataVerificationMs`, `tags`, battery measures (`batteryLevel`, `batteryPercent`,
  `batteryUpdateMs`), creation / update traces, billing periods, `dataEncryptionKey`.
- `publicId`: only generated by `PUT /{id}/publicid` (8 random bytes in hex, unique, the previous id is revoked).
- Identifiers: `hardwareIds` (type + id, max `devices.device.hardwareids.max`), `nearFieldId`, `customerId`,
  `onboardingId` (max `devices.device.id.max.length`, no control characters).
- `familyId`: must be accessible to the requester (public, owned, or shared with one of its groups). The family
  defaults are applied at the device creation only, they are not applied again on a family change.
- `name` (required when given, same length as the family names), `description`, `icon` (same catalog as the families, only the format and the XSS
  protection are verified), `firmwareVersion`, `hardwareVersion`, `fuotaProtocolId`.
- `batteryType`, `batteryCapacity` (mAh), `batteryLowLevel` (mV), `timezone`: same rules as the device family.
  `MAINS_POWERED` (no battery, powered by the mains): `batteryPercent` is set to 100, `batteryLevel`,
  `batteryCapacity` and `batteryLowLevel` to 0, the capacity and low level sent are ignored and the battery measures
  received are ignored. Changing to another type resets the battery state to unknown (`batteryPercent` -1,
  `batteryLevel` 0). The list elements also return `batteryType`.
- `billingGroupId`: empty to remove; a new value requires the group admin role on this group.
- `dynamicLocation`; `location` only when the location is not dynamic (the value of the request is considered when
  both are sent). The location body completes the whole `DevLocation` structure:
  - `latitude`, `longitude` (WGS84, required), `altitude` (m), `accuracy` (m): typed, picked on a map, or coming from
    an address resolved by `POST /common/1.0/geocoding/address` (Google Geocoding, never cached, see the common
    services);
  - `floor`: floor number or name (`2`, `B1`, `roof`...), 64 characters max;
  - `referential`: location context like a building or site name, or the id of a custom map, 128 characters max;
    empty for a global location;
  - the date (`locationMs`) is the update date, the H3 cell is computed by the server.
  When the device data are encrypted, the coordinates (H3 cell), the floor and the referential are encrypted with the
  device key; the altitude and the accuracy are stored in clear. A dynamic location update (device data) keeps the
  floor and the referential.
- `dataEncrypted`: converts the device structure (attributes, location), the data already stored in the data module
  are not converted. Requires the devices key (`dev-device-encrypt-no-key`).
- `attributes`: clear values, encrypted according to the key prefixes (see [device structure](./device_structure.md#attributes-encryption-and-visibility)).
- `communicationIds` (danger zone): each value must not be used by another device which is not deleted, trashed or
  recycled (`dev-device-comid-used`); the network id cache is flushed.

The history keeps a copy of the device for each change (`DEVICE_UPDATE`, `DEVICE_COMMUNICATION_CHANGE`,
`DEVICE_GROUP_CHANGE`, `DEVICE_DELETION`), the audit log traces the changed field names, never the values.

### Associated groups (danger zone)

`DeviceGroupsUpdateBody` lists the groups to `add` and to `remove` (not the full list). A group can't be in both lists,
a device keeps at least one group (`dev-device-groups-last`), at most `devices.device.groups.max` groups. The requester
can lose its access to the device with a removal: the response then contains no role.

### Modification history

`GET /{id}/history?page=&size=` returns the modifications of the device, the most recent first, paginated like the
lists (`size` 0 = default, max `devices.device.search.max.page.size`): `{ entries, page, size, total }`, each entry
being `{ dateMs, updatedBy, self, system, reason }`.

- Rights: the device read rights (any device role on one of the device groups, or a readable instance for a master
  device), decided by the users module. The history of a deleted device stays readable.
- `updatedBy` is the login of the user who made the change, or `system:<source>` for an automatic update (the
  LoRaWAN Chirpstack drivers write `system:chirpstack-v4` / `system:helium-chirpstack-v4` when they synchronize the
  device information); `self` is true when the requester made the change, `system` for an automatic update. The
  identity (email) of the other users is not returned.
- `reason` is a `DeviceHistoryReason`: `DEVICE_UPDATE` (update, public id), `DEVICE_COMMUNICATION_CHANGE`,
  `DEVICE_GROUP_CHANGE`, `DEVICE_DELETION`, `DEVICE_DISASSOCIATION`, `NO_REASON`.
- An entry is written by each modification saved with a reason (`DeviceCache.saveDevice(device, reason)`); it is a
  full snapshot of the device after the change, only who / when / why are read and returned. Index
  `devid_date` (`devId`, `dateMs` desc) on `devices_history`; the old `id_date` index, defined on a wrong field, can
  be dropped.

### Logical deletion (danger zone)

The device gets the `DELETED` state (`devStateDateMs` updated). It is hidden from the default lists, it is no more
found by its communication ids (data not routed), and it can't be modified. The device and its history are kept.

### Concurrency

The modifications of a device are serialized inside an instance (lock per device). Two instances, or a network driver
updating the device at the same time, can still overwrite each other (the device has no version field, like the rest
of the device cache).

### Configuration (`devices.properties`)

```
devices.device.search.default.page.size=${DEVICES_DEVICE_SEARCH_DEFAULT_PAGE_SIZE:50}
devices.device.search.max.page.size=${DEVICES_DEVICE_SEARCH_MAX_PAGE_SIZE:200}
devices.device.names.max.size=${DEVICES_DEVICE_NAMES_MAX_SIZE:1000}
devices.device.groups.max=${DEVICES_DEVICE_GROUPS_MAX:32}
devices.device.hardwareids.max=${DEVICES_DEVICE_HARDWAREIDS_MAX:16}
devices.device.id.max.length=${DEVICES_DEVICE_ID_MAX_LENGTH:128}
```
