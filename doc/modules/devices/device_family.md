## Device family

A device family is a structure that provides information common to a family of devices. For example, it enables device
auto-configuration, such as defining how information can be extracted from devices and the structure of the data associated 
with them.
Other elements common to devices can also be included in this device family. When creating a device, you can associate 
it with a specific device family. 

You can also associate a device family with a group so that, when a device is 
automatically created and added to a group by the autodiscovery system through integrations with telecom backends, 
that device is created with the attached device family. 

A device family can be: 
- `personal` In this case, it is associated with a user: it was created by that user, and only that user can modify it.

- `shared` at a group level. In this case, the device family is linked to a group, which defines the users who are 
allowed to access it.

- `public`, anyone can retrieve the device family. This enables the creation of a device family library.

In general, a device family is read-only for users who are not its creators. 

### Device family structure

```json
{
    "id": "string",                 // technical uniq identifier used inside the platform
    "version": "number",            // structure version
    
    "scope" : enum("personal", "shared", "public"), // scope of the device family, personal, shared or public
    "sharedWith" : ["string"],        // list of groups ids with whom the device family is shared, only for shared scope
  
    "name": "string",               // device family name, this is the name of the device family, given by device owner or manager
    "description": "string",        // device family description, this is a free text description of the device family, given by device owner or manager
    "icon" : "string",              // device family icon, is a icon name to be used in front-end to display the device family.
    
    "dataStruct" : [                // Structure of the output data associated with the device, all king of field the device can generate, identified by a 
                                    // unique name the decoder will provide. Different frame at different moments can produce these different data.
                                    // only flat structure is supported. Decoder must flatten the data structure.
        "field" : {
            "name" : "string",        // name of the field, this is the name of the field, used by the decoder, must match the name of the field in the decoder output
            "description" : "string", // description of the field, this is a free text description of the field, given by device owner or manager
            "type" : enum("string", "integer", "double", "boolean"), // type of the field, this is the type of the field, given by device owner or manager
            "encrypted" : "boolean",  // is the field encrypted, this is a boolean indicating if the field must be stored encrypted or not. default false.
            "isDeviceCharacteristic" : "boolean",  // the field is a device characteristic, its last known value is kept in the device.
                                      // The unit gives the characteristic: battery (mV, V, percent) or position (latitude,
                                      // longitude, altitude, accuracy_meter). default false.
            "isArray" : "boolean",     // is the field an array, this is a boolean indicating if the field is an array or not, given by device owner or manager
            "unit" : enum(            // unit of the field, this is the unit of the field, given by device owner or manager
                "none", 
                "celsius", "fahrenheit", "kelvin",                                                          // Temperature
                "%RH", "g/m3", "%VWC", "m3/m3", "mm/d",                                                     // Hygrometry
                "mT", "uT", "nT", "T", "Pa", "hPa", "kPa", "bar", "mbar", "psi", "atm", "mmHg",             // Pression
                "mV", "V", "A", "mA", "cos Phy", "mW", "W", "VA", "kVA", "J",                               // Tension / Courant / Power efficiency
                "V/m", "A/m",                                                                               // Electromagnetic field
                "mAh", "Wh", "mWh", "cal", "kcal", "BTU", "C", "Ah",                                        // Energy quantity
                "Ohm", "F", "mF", "H", "mH",                                                                // Other electrical units
                "Hz", "kHz", "MHz", "GHz", "ppm", "fps", "bpm",                                             // Frequency
                "s", "ms", "minute", "hours", "days", "timestampMs", "timestampS",                          // Time
                "lux", "lm", "cd", "W/m2", "UVI", "cd/m",                                                   // Light
                "ppm", "ppb", "dB", "dBm", "db(A)", "AQI", "kgCO2e", "gCOE2e",                              // Environmental - Sound / Pollution         
                "m/s2", "G", "mG", "rad/s", "deg/s",                                                        // Acceleration / Gyroscope
                "N", "N-m", "kg", "g", "lb", "oz", "tonne",                                                 // Mass & Forces
                "m", "cm", "mm", "um", "nm", "km", "in", "ft", "yd", "mi",                                  // Distance / length
                "m2", "cm2", "mm2", "km2", "in2", "ft2", "yd2", "mi2", "ha", "acres",                       // Area
                "m3", "cm3", "mm3", "km3", "in3", "ft3", "yd3", "mi3", "mL", "L", "gal US", "gal UK",       // Volume
                "L/s", "L/min", "m3/s", "m3/min", "m3/h", "gal US/s", "gal US/min", "gal UK/s", "gal UK/min",// Flow
                "b/s", "kb/s", "Mb/s", "Gb/s", "B/s", "kB/s", "MB/s", "GB/s", "Bd", "IOPS",                 // Data transfer
                "b", "kb", "mb", "gb", "tb", "B", "kB", "MB", "GB", "TB",                                   // Data size
                "m/s", "km/h", "mph", "knots","mm/h", "rps", "rpm",                                         // Speed
                "rad", "mrad", "deg",                                                                       // Angle
                "latitude", "longitude", "altitude", "hdop", "pdop", "vdopt", "satellites", "accuracy_meter",// GPS positioning
                "mg/L", "mol/L", "%vol", "pH",                                                              // Chemistry
                "Bq", "Gy", "Sv", "uSv", "CPM", "CPS",                                                      // Radioactivity
                "EUR", "USD", "GBP", "JPY", "CNY", "CHF", "CAD", "AUD", "NZD", "SEK", "NOK", "DKK", "ZAR", "INR",  // Currency
                "percent", "count",                                                                         // Generic          
          ),
          "isMandatory" : "boolean",  // is the field mandatory, this is a boolean indicating if the field is mandatory or not, if mandatory, the decoder will reject frame w/o this field
          "aggregation" : enum(
                 "none",        // No aggregation, this is best for string, date....
                 "sum",         // Aggregation by making a sum of the values during a period of time, ex people counter
                 "avg_min_max", // Aggregation by doing average, also keep min & max on period of time, ex temperature, humidity, pressure, light, sound...
                 "min",         // Aggregation only by keeping the min value, ex battery level.
                 "max",         // Aggregation only by keeping the max value, ex battery level.
                 "count",       // Aggregation by counting the number of events during a period of time, ex : button pressed
                 "count_distinct", // Aggregation by counting the number of distinct events during a period of time, ex : number of distinct devices seen
                 "first",       // Aggregation by keeping the first value during a period of time, ex : first GPS position
                 "last",        // Aggregation by keeping the last value during a period of time, ex : last GPS position
                 "increase",    // Aggregation by keeping the increase between the first and last values during a period of time, ex : increase of a counter, like water meter, gas meter, electricity meter...
                 "counter",     // Increase with possible reset.
                 "compact",     // Compact history: only the value changes (periods of the same value) are kept, for values that can't be
                                // aggregated (states, modes, texts, booleans); latitude / longitude fields are kept as an area and a track
        ) // aggregation of the field, this is an enum indicating how the field should be aggregated, if none, the field will not be aggregated
          // and its values are removed after the retention; compact keeps a compact history so the detail can be removed sooner
      }
    ],
  
    "decoder" : {
      "type" : enum("object", "javascript", "yaml_std" )  // type of decoder. Object means the data are decoded in an upper level and may be found in the device frame
                                                          // javascript (not yet implemented) - raw data will be parsed by a javascript function.
                                                          // parsing described in yaml documents (not yet implemented)
      
      // As currently only the object decoder is implemented, we do not need more information about the decoder.

    },
    
    "tags" : ["string"],            // List of associated tags. Used for search
    "hierarchy" : {                 // hierarchy, this is the hierarchy of the device family in the platform
        "vendor" : "string",        // vendor name 'milesight', 'seeed', 'rakwireless', 'laird', 'multitech', 'semtech', 'other'...
        "type" : ["string"],        // type of sensor 'devkit', 'temperature', 'humidity', 'pressure', 'gps', 'accelerometer', 'gyroscope', 'magnetometer', 'light', 'proximity', 'sound', 'gas', 'other'...
        "model" : "string"          // vendor reference of the device model, like 'mib520', 'foxtrackr', 'myteepi'
        "version" : "string"        // version of the device. V1, v2, v3...
    },

    // Device defaults: copied into the devices when the family is assigned (device auto-creation with the group
    // default family). Changing them does not modify the devices already assigned.
    "batteryType" : "batType",      // type of battery used by the devices (see device structure), default UNKNOWN_BATTERY_TYPE
                                    // MAINS_POWERED: no battery, capacity and low level forced to 0
    "batteryCapacity" : "number",   // battery capacity in mAh, 0 when unknown
    "batteryLowLevel" : "number",   // battery low level in mV, 0 to apply a default based on the battery type
    "dynamicLocation" : "boolean",  // the device location is updated dynamically from the received positions. Set by the
                                    // front-end when the data structure contains a position device characteristic.
    "dataEncrypted" : "boolean",    // the device data are encrypted
    "timezone" : "string",          // timezone of the devices, IANA id (Europe/Paris, America/New_York, UTC), default UTC.
                                    // Used to compute the aggregation time of the data (see the data module)
    "attributes" : [                // optional, attributes added to every device of the family (same structure as the device attributes)
      {
        "type" : "string",          // attribute type, unique in the family
        "params" : [
          { "key" : "string", "values" : ["string"] }   // key unique in the type
        ]
      }
    ]
}
```

### Fields

For fields, some are received directly from the devices. These fields have a description, but descriptions can also be 
provided for fields that are calculated. At this stage, there are no functions yet to perform these calculations automatically.

The goal is that, when representing information for a device, it will also be possible to query the database for 
calculated fields. This structure therefore defines all fields that can be calculated and displayed for a device.

The field name must be unique within the structure, as it will be the ID used to reference it. This field must not contain spaces. 

A field can be stored **encrypted** (`encrypted: true`) with the key of each device (see the device structure). The
choice is made when the field is created, with the family or when the field is added by an update (its data only start
arriving from that moment); afterward, an update can't change the encryption of an existing field, so the stored values
of a field are always in the same form. The boolean type can't be encrypted, string, integer and double fields can
(arrays are encrypted value by value). Aggregations remain possible on encrypted fields: the data are decrypted, aggregated
and the result is encrypted again.

A field can be marked as a **device characteristic** (`isDeviceCharacteristic: true`): each received value updates the
last known value stored in the device. The **unit** of the field gives the characteristic:

| Unit | Characteristic | Stored in the device |
|---|---|---|
| `mV`, `V` | battery voltage | `batteryLevel` (converted in mV), `batteryUpdateMs` |
| `percent` | battery level | `batteryPercent` (0 to 100), `batteryUpdateMs` |
| `latitude`, `longitude` | position | `location.latitude`, `location.longitude`, `location.hexLocation`, `location.locationMs` |
| `altitude` | position altitude | `location.altitude` |
| `accuracy_meter` | position accuracy | `location.accuracy` |

Rules:
- the field is a single numeric value (`integer` or `double`, not an array);
- its unit is one of the units above (other units, including `hdop`, `pdop`, `vdopt`, `satellites`, are refused);
- a family has at most one field per characteristic (one voltage, one level, one latitude...);
- a position needs both the latitude and the longitude fields; altitude and accuracy are optional;
- it can't be encrypted, as its value is copied in clear in the device;
- the flag can be set or removed by an update (it does not change how the data are stored).

The device keeps only the latest value: a value older than the last update is ignored. The position is updated only when
latitude and longitude are received in the same frame, a 0,0 position (no GPS fix) is ignored
(`Device.updateCharacteristics(family.getDeviceCharacteristicFields(), values, timeMs)`).

### APIs

#### Device Family Creation

A user with the **Device Admin** role can create **device family** ; if he is a **Group Admin** he can create device families 
attached to a **group scope** and associate them with the groups they own, or with the groups for which they have **Device Admin** role permissions.

If the user is a **God Admin**, they can make the device profile **public**, so that it is visible to everyone. 

Creating a device profile must therefore retrieve the information required for sharing, after permissions have been verified, 
along with the descriptions, icons, and completed data structure. The validity of the different inputs must be checked to 
ensure compliance, while taking into account that this list must be easy to evolve later. Fields that are enums must be 
handled as enums to avoid input issues; they must not be treated as strings.

To help with this, it must be possible to query the list of existing and accessible vendors, types, models, and versions, 
depending on the user’s permissions. The user must be able to access this list, and it must also be possible to extend 
it with new free-form data when creating new device families. 

#### Device Family Modification and Deletion

Only the owner of the device family or a GodAdmin can modify or delete a device family. Among the available modifications, 
it is possible to change almost all fields, except of course the ID and the version, which are technical elements. 

#### Device Family Retrieval

A user can access all public device families, as well as all device families shared with a group for which they have 
permissions. They can access all the information that defines this family.

It must be possible to search using the hierarchy and tags. It must also be possible to list all device families that match 
these criteria, in order to quickly search across accessible device families. 

To enable simple, hierarchical search, it will be possible to query the list of vendors, then retrieve the possible 
types for a given vendor, and finally retrieve the possible models for a given vendor/type pair, then perform a search 
using the vendor, type, and model as criteria, or using only one or two of these elements, or any subset of them. 


### Implementation

#### API endpoints

All endpoints are under `/devices/1.0/family` and require `ROLE_LOGIN_COMPLETE`.

| Method | Path | Role | Description |
|---|---|---|---|
| POST | (root) | `ROLE_DEVICE_ADMIN` or `ROLE_GOD_ADMIN` | Create a device family (`DeviceFamilyCreateBody`), 201 |
| PUT | `/{id}` | `ROLE_DEVICE_ADMIN` or `ROLE_GOD_ADMIN` | Update a device family (`DeviceFamilyUpdateBody`, null fields unchanged), owner or god admin |
| DELETE | `/{id}` | `ROLE_DEVICE_ADMIN` or `ROLE_GOD_ADMIN` | Delete a device family, owner or god admin, refused when devices use it |
| GET | `/{id}` | any | Get a device family accessible to the requester |
| POST | `/search` | any | Search accessible families by vendor, type, model, version, tags (all), name (contains), scope; paginated, 204 when empty |
| GET | `/hierarchy/vendors` | any | Distinct vendors of the accessible families |
| GET | `/hierarchy/types?vendor=` | any | Distinct types, optionally for a vendor |
| GET | `/hierarchy/models?vendor=&type=` | any | Distinct models, optionally for a vendor / type |
| GET | `/hierarchy/versions?vendor=&type=&model=` | any | Distinct versions, optionally for a vendor / type / model |
| GET | `/tags?prefix=&vendor=&type=&model=` | any | Distinct tags of the accessible families (search helper), optional prefix and hierarchy restriction, size limited by `devices.family.tags.list.max` |
| GET | `/units?category=` | any | Units grouped by category, each with `value`, `slug` and `note-detail` i18n keys; optional category filter |
| GET | `/aggregations` | any | Aggregation types with `value`, `slug`, `note-detail`, `numericOnly`, `arrayCompatible` |

Error slugs are listed in [i18n.md](./i18n.md), examples in [device-family-test.http](./device-family-test.http).

#### Business rules

- Device defaults: `batteryCapacity` 0 to 10000000 mAh (`dev-family-bat-capa-invalid`), `batteryLowLevel` 0 to 100000 mV
  (`dev-family-bat-low-invalid`). Attributes: at most 20 types (`dev-family-attr-too-many`), type and key
  `^[A-Za-z0-9_.-]{1,64}$` (`dev-family-attr-type-invalid`, `dev-family-attr-key-invalid`), unique types and unique keys
  in a type (`dev-family-attr-type-dup`, `dev-family-attr-key-dup`), at most 20 keys per type
  (`dev-family-attr-params-many`), at most 10 values per key of 256 characters (`dev-family-attr-value-invalid`). Limits
  are configurable (`devices.family.attribute*`). `dynamicLocation` is not computed by the backend.
- Timezone: an IANA region id or `UTC`; fixed offsets (`+02:00`) are refused as they do not follow the daylight saving
  time (`dev-family-timezone-invalid`). Empty means `UTC`.
- When a device gets a family (`Device.applyFamily`), the defaults are copied (timezone included); the family attributes are merged into the
  device attributes: a missing type is added, the values of the keys defined by the family replace the device values,
  the other types and keys of the device are kept.

- **Personal** scope: any device admin; only the owner can read it.
- **Shared** scope: requires `ROLE_GROUP_ADMIN` (or god admin). Each group added must be a group the requester belongs to
  directly (with the global group admin or device admin role) or through an ACL with `ROLE_GROUP_ADMIN` or `ROLE_DEVICE_ADMIN`.
  Personal (virtual) groups are refused. Groups already shared are not re-verified on update, so removing a group is always possible.
  A user can read a family shared with any group returned by `UserGroupRolesService.getAvailableGroups()`
  (its groups and ACL groups, or the apikey ACL groups, with all their sub-groups). No access list is stored in the family.
  Responses carry `sharedGroups` (`shortId` + `name`) for display: all the groups for the owner and god admins,
  only the groups the requester can access otherwise (`sharedWith` is restricted the same way).
- **Public** scope: requires `ROLE_GOD_ADMIN`; readable by everyone.
- God admin can read, update and delete every family, and bypasses the group checks.
- Requests made with an API key only see the families shared with the API key ACL groups.
- Hierarchy values and tags are free-form, normalized to lower case (trimmed, spaces collapsed) so the lists stay consistent.
- Data fields: unique names (`[A-Za-z0-9_-]`), `unit` and `aggregation` default to `none`. `sum`, `avg_min_max`, `min`, `max`,
  `increase`, `counter` require an `integer` / `double` non-array field; arrays accept `none`, `count`, `first`, `last`, `compact`.
  `compact` is accepted on every type. A position is compacted as one element when its `latitude` and `longitude` unit
  fields (and the optional `accuracy_meter` one) are all `compact`.
- Device characteristic: `isDeviceCharacteristic` needs a non-array `integer` / `double` field (`dev-family-field-char-type`),
  a battery or position unit (`dev-family-field-char-unit`), not encrypted (`dev-family-field-char-crypt`), at most one
  field per characteristic (`dev-family-field-char-dup`), latitude and longitude together (`dev-family-field-char-position`).
- Data field encryption: `encrypted` is chosen when the field is created (family creation or field added by an update).
  On update, an existing field keeps its value (`dev-family-field-encrypt-lock`); `boolean` fields can't be encrypted
  (`dev-family-field-encrypt-type`).
- Only the `object` decoder is accepted for now.
- Units are grouped in categories (`DeviceFamilyUnitCategory`). i18n keys are derived from the enum constant names:
  `dev-unit-cat-<category>`, `dev-unit-<unit>` / `dev-unit-<unit>-note`, `dev-aggr-<aggregation>` / `dev-aggr-<aggregation>-note`.
  A unit test fails when one of these keys is missing in [i18n.md](./i18n.md).
- Enum values unknown to the platform are rejected with a dedicated error. Enums are stored by constant name in
  the database, so the JSON label can change without migration. Adding a unit only requires adding a constant to `DeviceFamilyFieldUnit`.
- Limits (lengths, number of fields, tags, groups, page size) are configurable in `devices.properties` (`devices.family.*`).
- Concurrent modifications are detected with optimistic locking (`dev-family-update-conflict`).
- Script / markup / NoSQL operator injection attempts are logged and answered with 418.
