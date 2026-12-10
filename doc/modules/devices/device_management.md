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
| POST | `/search` | any device role | Search in all the accessible groups or in one group |
| GET | `/{id}` | any device role | Device detail |
| PUT | `/{id}` | ADMIN | Technical configuration update |
| PUT | `/{id}/publicid` | ADMIN | Generate a new public id |
| PUT | `/{id}/groups` | ADMIN + group admin | Add / remove associated groups |
| DELETE | `/{id}` | ADMIN | Logical deletion |

### List and search

- Results are sorted by name, paginated (`page` from 0, `size` default `devices.device.search.default.page.size`, max
  `devices.device.search.max.page.size`), `total` counts all the pages.
- A device with an `instanceOfId` is replaced by its master device, listed once even when several instances match
  (`matchingInstances` gives the number of matching devices collapsed in the entry). The collapse is done by a MongoDB
  aggregation so the pagination stays exact.
- Default views hide the `LOST`, `TRASHED` and `DELETED` devices (`DeviceState.HIDDEN_BY_DEFAULT`): the group list
  always, the search when no state is given. Any device can be found with the advanced filters of the search:
  - `states` given: exactly these states are searched, hidden ones included (e.g. `["LOST"]`);
  - no `states` and `allStates: true`: all the states.
- Search criteria (combined with AND): `groupId` (+ `includeSubGroups`), part of the `name` (case insensitive),
  `anyId` (exact value of the id, public id, hardware id, near field id, customer id, onboarding id, data stream id or
  communication id), `attributeKey` + optional `attributeValue` (exact, clear values only: use `clear_` / `chide_`
  keys for searchable values), `states` (one of), `tags` (all).
- The list entries contain the summary of the device, the family name, the associated groups limited to the groups of
  the requester and the requester roles.

### Detail

Never returned: `dataEncryptionKey`, `billingPeriodStartMs`, `billingPeriodEndMs`, `lastMetadataVerificationMs`.
Encrypted data (location, attributes) are returned decrypted, the `hide_` / `chide_` attribute values are obfuscated
(`********`) without the WRITE role. The associated groups and the billing group are limited to the groups the
requester belongs to (directly or through a parent group). The family name is returned with the family id.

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
devices.device.groups.max=${DEVICES_DEVICE_GROUPS_MAX:32}
devices.device.hardwareids.max=${DEVICES_DEVICE_HARDWAREIDS_MAX:16}
devices.device.id.max.length=${DEVICES_DEVICE_ID_MAX_LENGTH:128}
```
