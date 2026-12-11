## Device data structure
The device data structure is defined as follows:

```json
{
  "id": "string",                 // technical uniq identifier used inside the platform
  "version": "number",            // group structure version
  
  "instanceOfId" : "string",      // When this device is an instance of a given device, this makes the link with the upper
                                  // layer device reference. else null.
  
  "publicId" : "string",          // public id, is used when we want to publically share device information, this id is a 
                                  // secret the user must know to read access the data of this device.
                                  // Generated on request: 8 random bytes in hex (16 characters), a new one revokes the previous.

  "hardwareIds" : [               // hardware id, this is the id used to identify the hardware device in the platform
    { "type" : "string", "id" : "string" } // is can be a MAC address, a sigfox ID or whatever...
  ],        
                                  
  "nearFieldId" : "string",       // near field id, this is the id used to identify the device like an RFID/NFC/QR code tag
                                  // null or empty if not used

  "customerId": "string",         // customer id, this is the id used to identify the customer in the platform
                                  // it can be a business identifier 


  "dataStreamId": "string",       // data stream id, this is the id used to identify the data stream in the platform
                                  // multiple physical devices can be associated to the same data stream, like when the device is swapped
                                  // also, when the device is re-affected to another customer, the data stream id is preserved for letting 
                                  // the user access it's previous data
  
  "onboardingId": "string",       // onboarding id, this is the id used to identify the onboarding process in the platform
                                  // it can be a PAC number, a QR code or whatever... This is a secret [encrypted]

  "familyId": "string",           // family id, this is the id used to identify the family of the device in the platform
                                  // family have the same beahvior, as an exemple, same decoders.

  "name": "string",               // device name, this is the name of the device, given by device owner or manager
  "description": "string",        // device description, this is a free text description of the device, given by device owner or manager
  "icon" : "string",              // device icon, is a icon name to be used in front-end to display the device.
  
  "deviceState" : "devState",     // Current device state, see the device life cycle management section for more information
  "deviceStateMs": "number",      // Current device state date in MS since epoch, this is the date of the last state change
  
  "lastSeenMs": "number",          // last seen date in MS since epoch, this is the last time the device was seen by the platform
  "lastRestartMs": "number",       // last restart date in MS since epoch, this is the last time the device was restarted
  "lastMetadataVerificationMs": "number", // last metadata verification, this is the last time we verify the network metadata of the device. This is to
                                  // avoid verification on every message received.
  
  "firmwareVersion": "string",    // firmware version, this is the version of the firmware running on the device
  "hardwareVersion": "string",    // hardware version, this is the version of the hardware running on the device

  "tags" : ["string"],            // List of associated tags. Tags are used for device common actions, like firmware update. 
                                  // Allowing to have different behavior / version per tag, like having a Beta group ... 
  "fuotaProtocolId" : "string",   // Driver Id for the FUOTA, this will decide the device rules for operating the firmware updates

  "timezone" : "string",          // timezone of the device, IANA id (Europe/Paris), copied from the device family at the
                                  // device creation, UTC when not set. Used to compute the aggregation time of the data
                                  // (Device.getAggregationTimeMs, see the data module)
  
  "batteryType" : "batType",      // type of battery used in the device, this allows some autonomy calculation
                                  // MAINS_POWERED: no battery, the device is powered by the mains. batteryPercent is
                                  // always 100, batteryLevel, batteryCapacity and batteryLowLevel are 0 (no voltage,
                                  // no capacity) and the battery measures received are ignored. Leaving MAINS_POWERED
                                  // resets the battery state to unknown (batteryPercent -1)
  "batteryCapacity" : "number",   // capacity of the battery used in the device, this allows some autonomy calculation, in mAh
  "batteryLowLevel" : "number",   // low level of the battery used in the device, when 0, a default base on type applies, in mV
  "batteryLevel" : "number",      // level of the battery used in the device, in mV
  "batteryPercent" : "number",    // last known battery level in percent, -1 when unknown
  "batteryUpdateMs" : "number",   // date of the last battery state update in MS since epoch, 0 when never updated
                                  // batteryLevel / batteryPercent are updated from the device family fields marked
                                  // isDeviceCharacteristic (Device.updateCharacteristics): the latest value is kept,
                                  // older ones are ignored. The location is updated the same way from the position fields.
  
  "createdBy": "string",          // user login of the creator
  "createdOnMs": "number",        // device creation date in MS since epoch
  "updatedBy": "string",          // user login of the updater
  "updatedOnMs": "number",        // device update date in MS since epoch
  
  "billingPeriodStartMs": "number", // billing period start date in MS since epoch
  "billingPeriodEndMs": "number",   // billing period end date in MS since epoch
  "billingGroupId": "string",       // billing group id, this is the id used to identify the billing group. This is a Group
                                    // where the biling information are attached
  
  "dynamicLocation": "boolean",   // dynamic location flag, this is the flag used to identify if the device is a dynamic location device
                                    // when true, the device position can be updated based on network information dynamically.
  "location": {                   // Position of the device
    "referential" : "string",       // location referential, this is the referential used to define the location (global when null or empty or custom map...)
    "locationMs" : "number",       // location date in MS since epoch, this is the date of the last location change
    "latitude" :  "number",         // device known latitude
    "longitude" : "number",         // device known longitude
    "altitude" :  "number",         // device known altitude from sea level (m)
    "floor" : "string",             // device floor when applicable
    "accuracyM" :  "number",        // location accuracy in meters
    "hexLocation" : "string"        // hex location, this is the hex representation of the location (uber h3)
                                    // when the device data are encrypted: "$" + encrypted cell, latitude / longitude at 0
  },
  
  "dataEncrypted": "boolean",     // device data is encrypted flag, this is the flag used to identify if the device data is encrypted
                                  // The encryption information are stored as part of the attributes. This is mostly used for the pivot
                                  // messages, the data can be later stored encrypted or not based on the device family definition.
  "dataEncryptionKey": "byte[]",  // device specific data encryption key.
  "communicationIds": [           // list of communication ids, this is the list of communication ids used by the device
    { "type": "string",           // An attribute can be registered to a group for being consumed by a different service
      "params": [ {               // Parameters associated to the attribute
        "key": "string",          // parameter key
        "values": [ "string" ]    // parameter value
      }
      ]
    }
  ],
  
  "attributes": [                 // list of attributes to be associated with the device
    { "type": "string",           // An attribute can be registered to a device for being consumed by a different service
      "params": [ {               // Parameters associated to the attribute
        "key": "string",          // parameter key, its prefix gives the encryption / visibility rule (see below)
        "values": [ "string" ]    // parameter value, "$ENC$" + encrypted value when encrypted
        }
      ]
    }
  ],
  
  "associatedGroups": [            // list of groups the device is associated with
    { 
      "groupId": "string"         // group id
    }
  ]
}
```

### Data encryption key

`dataEncryptionKey` is a 16 bytes random key created with the device (`Device.createKey()`, an existing key is never
replaced as the data already encrypted would not be readable anymore). It is stored in the database only: it is never
returned by an API nor serialized in JSON (`@JsonIgnore`), and it is not copied in the device history.

The values of the device family fields flagged `encrypted` are encrypted with `Device.encrypt(value, serverKey)`
(String, int or double) and read with `decryptString`, `decryptInt`, `decryptDouble`. The AES key is the server key
(16 bytes, `devices.data.encryption.key` in `devices.properties`, env `DEVICES_DATA_ENCRYPTION_KEY`, passed as a
parameter: `devicesConfig.getDevicesDataEncryptionKey()`) xor the device key, with
an IV defined in the `Device` class. The encryption is deterministic (fixed IV): the same value gives the same encrypted
value for a given device. Leading / trailing spaces of a string are not preserved, and an empty string stays empty.

Devices created before this feature have no key: their data are considered not encrypted, the key is created
(`createKey()` then save) when the device needs it. The server key must never change once data are encrypted.

### Attributes encryption and visibility

The attributes values follow rules given by the prefix of the parameter key, like the user custom fields:

| Key prefix | Encrypted when the device data are encrypted | Searchable | Value for the users without the WRITE role |
|---|---|---|---|
| none | yes | only when stored in clear | clear |
| `hide_` | yes | only when stored in clear | obfuscated (`********`) |
| `clear_` | never | yes | clear |
| `chide_` | never | yes | obfuscated (`********`) |

- The values are encrypted with the device key (devices key xor key of the device) when `dataEncrypted` is true and both
  keys exist, otherwise they are stored in clear.
- An encrypted value is stored as `$ENC$` + encrypted value. The prefix, not the current state of the device, decides
  how a value is read: a value stays readable whatever the encryption state. A client value starting with `$ENC$` is
  refused (`dev-device-attr-value-invalid`).
- `Device.setClearAttributes(attributes, devicesKey)` stores clear values with the current encryption rule,
  `Device.getClearAttributes(devicesKey, obfuscateHidden)` returns a decrypted copy (a value that can't be decrypted
  is returned empty and logged).
- An obfuscated value (`********`) sent back alone for a `hide_` / `chide_` key keeps the stored value, so a user who
  can't see a value doesn't erase it when saving the other attributes.
- The attributes written by the network drivers (`upsertAttribute`) are stored in clear, they are encrypted at the next
  change of the attributes or of the encryption state.

### Data encryption switch

`Device.switchDataEncryption(encrypted, devicesKey)` changes `dataEncrypted` and converts the data of the device
structure: attributes values, location coordinates, floor and referential are encrypted or decrypted (the location keeps its date). The device key is
created when the encryption is enabled on a device without key. The data already stored in the data module are not
converted: the history keeps the encryption it had when it was received. On failure the device is left unchanged.

### Location encryption

When the device data are encrypted (`dataEncrypted`) and the devices key is configured
(`devices.data.encryption.key`), `Device.updateLocation(lat, lng, altitude, accuracy, timeMs, devicesKey)` does not
store the coordinates (latitude / longitude at 0): the H3 cell of the position at resolution 15 (about 1 m²) is encrypted
with the device key (devices key xor key of the device) and stored in `hexLocation`, prefixed by `$`. When the device
key has not been created yet, the position is stored in clear (the key is not created by the location update). A same position gives a different value on each device. Altitude, accuracy and date stay in clear. When the
encryption fails (invalid key), the location is not changed.

The floor and the referential (location context, like a building name) are encrypted with the device key, stored as
`$ENC$` + encrypted value, by `Device.setLocationContext(floor, referential, devicesKey)` when the device data are
encrypted and both keys exist; an empty value stays empty. As for the attributes, the prefix decides how a value is
read. The altitude and the accuracy stay in clear. A client value starting with `$ENC$` is refused.

`Device.getLocation(devicesKey)` returns a copy of the location with every field set: for an encrypted location, the
latitude / longitude are the center of the decrypted cell (less than 1 m from the received position) and `hexLocation`
is the clear cell of this position at resolution 14. It throws `dev-decryption-failed` when the location can't be
decrypted (wrong devices key, key of another device) and `dev-encryption-key-not-set` when the device key is missing.

