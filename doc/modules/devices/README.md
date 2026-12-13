## Device Management module
This module is responsible for managing the device life-cycle, it provides the following features:
- Device life cycle management
- Device identification
- Device commissioning
- Device ownership management
- Device status management
- Device billing management
- Device subscriptions management
- Device encryption & signature ids
- Device cache management

### Related documentation
- [Device life cycle](./device_lifecycle.md)
- [Device identification](./device_identification.md)
- [Device family](./device_family.md)
- [Device management API](./device_management.md)

### Available Skills for Front-end Integration

These skills contain the implementation guidelines, API documentation and code examples (TypeScript / Nuxt 4)
needed to build the front-end pages:

#### [skill_device_family_management](skills/skill_device_family_management/SKILL.md)
Device family list with hierarchical and tag search, creation / edition form with the data model editor (units by
category, aggregations) and hierarchical group sharing.

#### [skill_device_management](skills/skill_device_management/SKILL.md)
Device list per group and cross-group search, device detail in tabs (functional, identification, configuration,
danger zone) with the lifecycle display, technical configuration update, associated groups and logical deletion.

### Device Identification
See [Device identification](./device_identification.md).

### Prometheus metrics

The metrics are exposed on the actuator Prometheus endpoint, for the Grafana dashboards.

| Metric | Type | Usage |
|---|---|---|
| `devices_service_created_total{protocol}` | counter | Devices created from start, by protocol of the frame at the origin of the creation (auto creation by the capture drivers) |
| `devices_service_cache_sum`, `devices_service_cache_miss`, `devices_service_cache_sum_time` | gauge | Devices cache: requests, misses, total time |
| `devices_nwkid_cache_sum`, `devices_nwkid_cache_miss`, `devices_nwkid_cache_sum_time` | gauge | Network id to device cache: requests, misses, total time |
| `devices_family_cache_sum`, `devices_family_cache_miss`, `devices_family_cache_sum_time` | gauge | Device family cache: requests, misses, total time |

Created devices:
- counted in `DevicesNwkCache.createDevice`, the only creation point, and only when the device is actually inserted: a
  device created in parallel by another frame is returned without being counted again;
- the counter of a protocol is registered with its first creation (`protocol` tag = protocol id, `unknown` when not
  given): a protocol without creation since the start has no series. Example of query, devices created per hour:
  `sum by (protocol) (increase(devices_service_created_total[1h]))`;
- the counter restarts from 0 with the instance; with several instances, sum the instances.
