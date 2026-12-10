## Device life cycle management
The way a device evolved all along the time is a key element of an IoT platform.
The lifecycle of an object can begin well before its manufacturing, and the order of its states can vary from one 
implementation to another. 

There is business process management behind lifecycle handling, which makes it both complex 
and central to an IoT platform. Each state change requires traceability because the state is important for actions 
performed by the business process. 

In the case of a replay, it is crucial to ensure the correct state is identified.

### State model

The lifecycle of a device is described by three fields of the `Device` structure:

| Field | Type | Description |
|---|---|---|
| `devState` | `DeviceState` (enum) | The current state of the device: **one single value** at a time. |
| `subState` | `DevSubState` (bitfield) | Cumulative information completing the state: **several bits** can be set at the same time. |
| `devStateDateMs` | long | Date of the last state change (ms since epoch). |

A device is created in the state `IDENTIFIED` with no sub-state (`DEV_SUBSTATE_NONE`). Every state change is saved
with the device in the device history (`devices_history`), the history keeps `devState`, `subState` and
`devStateDateMs` as they were.

### Device states (`DeviceState`)

The states are listed in the order of the enum. The phase is a grouping used for the display, it does not exist in the
structure.

| State | Phase | Description |
|---|---|---|
| `IDENTIFIED` | Preparation | The device IDs have been created into the platform. |
| `ASSOCIATED` | Preparation | The device is associated to a physical device, the physical device exists. |
| `STORED` | Preparation | The device is stored into an inventory. |
| `COMMISSIONED` | Preparation | The device has been declared on the telco networks, telco IDs are associated. |
| `AFFECTABLE` | Deployment | The device can be affected to a user or a group. |
| `AFFECTED` | Deployment | The device is affected to a user or a group. |
| `ACTIVATED` | Deployment | The device is activated on the communication networks and able to send data. |
| `OPEN` | Operation | The device data can flow into the platform. |
| `ACTION_PENDING` | Operation | The device can be upgraded to a new version or get a new configuration (see the sub-state). |
| `ACTION_DONE` | Operation | The pending action has been executed. This is an acknowledgeable state (see the sub-state). |
| `OUT_OF_SUBSCRIPTION` | Operation | The device subscription (user or network) is expired, no data can be sent from the device (see the sub-state). |
| `DEFECTIVE` | Incident | The device is defective and need to be replaced. |
| `LOST` | Incident | The device is lost, hidden from the default searches. |
| `RETURNABLE` | End of life | The device can be returned to the manufacturer or the solution provider. |
| `RETURNED` | End of life | The device has been returned to the manufacturer or the solution provider. |
| `TRASHED` | End of life | The device is trashed and can be removed from the platform, hidden from the default searches. |
| `RECYCLED` | End of life | The device is recycled (destroyed, not for reuse) and can be removed from the platform. |
| `DELETED` | End of life | The device has been logically deleted, hidden from the default searches, kept for history. |

The `LOST`, `TRASHED` and `DELETED` devices (`DeviceState.HIDDEN_BY_DEFAULT`) are hidden from the default lists and
searches; they are returned by a search giving explicitly their state or with `allStates`.

### Device sub-states (`DevSubState`)

The sub-state is an integer bitfield (`subState`), the bits are cumulative. It details the states which can't be
described by a single value: what action is pending / done, which subscription is expired.

| Constant | Value | Related state | Description |
|---|---|---|---|
| `DEV_SUBSTATE_NONE` | `0x00` | any | No sub-state. |
| `DEV_SUBSTATE_UPGRADABLE` | `0x01` | `ACTION_PENDING` | The device can be upgraded to a new version. |
| `DEV_SUBSTATE_UPGRADED` | `0x02` | `ACTION_DONE` | The device has been upgraded to a new version, to be acknowledged. |
| `DEV_SUBSTATE_CONFIGURABLE` | `0x04` | `ACTION_PENDING` | The device has a new configuration pending. |
| `DEV_SUBSTATE_CONFIGURED` | `0x08` | `ACTION_DONE` | The device configuration has been applied, to be acknowledged. |
| `DEV_SUBSTATE_NWK_SUBSCRIPTION` | `0x10` | `OUT_OF_SUBSCRIPTION` | Network subscription expired: the device won't receive data from the network until the subscription is renewed. |
| `DEV_SUBSTATE_USR_SUBSCRIPTION` | `0x20` | `OUT_OF_SUBSCRIPTION` | User subscription expired: the device won't send data to the platform until the subscription is renewed. |

Examples:
- `ACTION_PENDING` + `0x05` (`UPGRADABLE | CONFIGURABLE`): a firmware upgrade and a configuration are both pending.
- `ACTION_DONE` + `0x02` (`UPGRADED`): the upgrade is done, waiting for acknowledgement; once acknowledged by the business process the bit is
  cleared and the device goes back to `OPEN`.
- `OUT_OF_SUBSCRIPTION` + `0x30`: both the network and the user subscriptions are expired.

### Rules applied by the platform

| Rule | States |
|---|---|
| State of a device created | `IDENTIFIED` (`Device.newDevice`); a device created automatically by a network driver at the first reception is `OPEN`. |
| Data received and routed (device found by its communication ids) | `ACTIVATED`, `OPEN`, `ACTION_PENDING`, `ACTION_DONE`. The data of a device in another state are rejected. |
| Communication ids reserved (can't be given to another device) | every state except `TRASHED`, `RECYCLED`, `DELETED`. |
| Hidden from the default lists and searches | `DELETED` (shown on request). |
| Technical configuration change refused | `DELETED`. |
| Set by the device management API | `DELETED` only (logical deletion by a device administrator). The other transitions are made by the business processes. |

### Device transitions

The states are not a strict sequence, the business processes choose the transitions. Here is an example of a device
lifecycle story:
- The solution provider wants to produce 1000 devices to the factory/manufacturer. 1000 devices are created in the
  platform in the state `IDENTIFIED`. IDs are generated and the manufacturer can produce them.
- Once the manufacturer has produced one of the devices, the device goes to `ASSOCIATED`. The device hardware ID is
  added to the device profile.
- The devices are tested on the production line, they can be `DEFECTIVE`, or `STORED` once in stock.
- The device is declared on the telco networks: `COMMISSIONED`. Ready to be sold, it becomes `AFFECTABLE`.
- Later a customer orders one of these devices, it becomes `AFFECTED` (it can be related to an order).
- The device gets its network connectivity: `ACTIVATED`.
- Until the end of the customer subscription, the device is `OPEN` to allow the data routing.
- A new firmware is available: `ACTION_PENDING` with `DEV_SUBSTATE_UPGRADABLE`. Once installed, `ACTION_DONE` with
  `DEV_SUBSTATE_UPGRADED`, then back to `OPEN` once the business process has acknowledged it. The data keep flowing during these steps.
- The subscription expires: `OUT_OF_SUBSCRIPTION` with `DEV_SUBSTATE_NWK_SUBSCRIPTION` and / or
  `DEV_SUBSTATE_USR_SUBSCRIPTION`; the data are not routed until the renewal brings the device back to `OPEN`.
- If the device is defective, it becomes `DEFECTIVE` and a replacement is done. The device data ID is transferred to
  the new device. It goes to `RETURNABLE` if the manufacturer wants to get it back and `RETURNED` once returned.
- If the device is removed from one customer to be later affected to another one it goes back to `AFFECTABLE`. The
  device data ID is preserved for the previous user.
- A `LOST` device is a non communicating device which can be later restored, it may be replaced but not returned.
- At the end of the lifecycle, the device becomes `TRASHED` or `RECYCLED`; it can then be `DELETED` to hide it from
  the lists while keeping it and its history.
