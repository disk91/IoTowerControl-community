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
        ) // aggregation of the field, this is an enum indicating how the field should be aggregated, if none, the field will not be aggregated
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
  
}
```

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

