## Group data structure
The group data structure is defined as follows:

```json
{
  "id": "string",                 // technical uniq identifier
  "shortId": "string",            // short unique identifier, used for reference
  "version": "number",            // group structure version
  "name": "string",               // group name
  "description": "string",        // group description the user can setup
  "language": "string",           // group language (ISO country), defines the alert message languages, as an exemple
  
  "active": "boolean",            // group active flag, a non active group is like a deleted group but it keeps the references
  "createdBy": "string",          // user login of the creator
  "creationDateMs": "number",     // group creation date in MS since epoch
  "modificationDateMs": "number", // last group modification date in MS since epoch
  "deletionDateMs": "number",     // group planned deletion date in MS since epoch, 0 if not deleted, async deletion, later after beeing inactive
  
  "virtual": "boolean",           // virtual group flag, this group is a virtual group, it is not stored in the database
  "alertGroup" : "boolean",       // Alert Group - this group is suitable to report alerts
  "defaultFamily": "string",      // default device familyId for this group, if set, use it for device creation in this group.
  
  "attributes": [                 // list of attributes to be done on the group
    { "type": "string",           // An attribute can be registered to a group for being consumed by a different service
      "params": [ {               // Parameters associated to the attribute
        "key": "string",          // parameter key
        "values": [ "string" ]    // parameter value
        }
      ]
    }
  ],
  
  "referringGroups": [             // list of groups that are referring this group, this group will be part of the reffering Hierarchy
                                   // it means anyone having a right on the reffering group will have the same right on this group.
      "string"                     // group shortId
  ]
}
```
### Default device family

`defaultFamily` is optional, an empty value means no default family. Existing groups without the field are read as
empty, no migration is needed. When it is set on a group creation or update, the requester must be able to use the
[device family](../devices/device_family.md):

- `public` family: always accepted
- `shared` family: accepted when shared with one of the groups accessible to the requester (sub-groups included,
  as computed by `UserGroupRolesService.getAvailableGroups()`)
- `personal` family: accepted only when owned by the requester

The god admin role gives no exception to this rule. On update, the family is verified only when it changes, so a group
keeping a family the requester can't see anymore can still be updated. The reference is not cleaned when the family
is deleted, the consumer must handle a missing family.

### APIs

| Method | Endpoint                          | Body                | Description                                                  |
|--------|-----------------------------------|---------------------|--------------------------------------------------------------|
| POST   | `/groups/1.0/creation`            | `GroupCreationBody` | Create a group, `defaultFamily` optional                     |
| PUT    | `/groups/1.0/update/{shortId}`    | `GroupUpdateBody`   | Update `name`, `description`, `alertGroup`, `defaultFamily` |
| GET    | `/users/1.0/groups`               |                     | Group hierarchy accessible to the user, with `defaultFamily` |

`GroupUpdateBody` fields are all optional, `null` keeps the current value, an empty `defaultFamily` removes it.
The update requires `ROLE_GROUP_ADMIN` or `ROLE_GROUP_LADMIN` on the group or one of its parents; virtual (`user_`)
groups can't be updated.

```json
{
  "name": "My devices",
  "description": "My favorite devices",
  "alertGroup": true,
  "defaultFamily": "665f1c2e8a4b2a6d3c9e0f12"
}
```

Return codes: `200` updated, `400` invalid request or family id (`groups-default-family-invalid`), `403` rights on the
group (`groups-group-update-refused`) or on the family (`groups-default-family-refused`), `404` group or family not
found (`groups-default-family-unknown`). On creation, an unknown family returns `400`.
