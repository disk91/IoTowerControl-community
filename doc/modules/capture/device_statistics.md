## Device statistics

Pivot devices are used to generate statistics on their associated metadata, independently of the device type. A person with access to the device through a role that is at least `device read` must be able to access the statistical information. 

### Statistics

APIs must therefore be provided to compute a set of statistics for a given device. The returned statistics are generally the following: 

#### Counters

Statistics are used to count the number of messages received over the last 24 hours, hour by hour, so this information can be represented graphically.
Data over longer time horizons will be handled differently.

#### Radio quality

The statistics will also include the evolution of the best RSI received over time, again over the last 24 hours, with a 10-minute granularity. The best SMR over the same time horizon will also be displayed as well as the minimum, maximum, and average number of network stations that received the information over the same period.

We will also calculate another indicator: the **theorical network noise floor**. This indicator is fairly theoretical here, because it is calculated for the **device** and not for each individual station. The idea is to take, for a given transmission, the station with the best **RSSI** signal. From that value, we subtract the **SNR**, which gives us a new RSSI value corresponding to the noise threshold.

#### Link quality

The first is the **number of lost frames**. This is calculated from missing frame counters: when a received frame has a frame counter value of `1` and the next received frame has a frame counter value of `3`, it means that one frame was lost between the two. In this case, the system counts the missing frame as a lost frame. The frame counter can reset at some point, and this must be taken into account in the calculations.

However, the system will not calculate the loss rate directly. Instead, it will calculate the **theoretical number of frames** by taking into account the expected number of frames. The system will therefore have:

- the number of received frames, based on the available data;
- the number of lost frames.

The loss rate can then be calculated on the frontend if needed.


### Optimisation
To avoid recalculations for devices that are frequently displayed, we will maintain a cache of statistical information for the device currently being viewed. The information in the cache will be updated only every 5 minutes.

If the device is viewed again within those 5 minutes, no update will be performed. Otherwise, the cache will be updated: it will not be purged, but completed with the new information received during that period.

The cache will have a maximum size, and the oldest entries will no longer be accessed. We will use the standard cache available.

To recalculate cache updates, the data will be aggregated for older periods. For example, data from the current 10 minutes will be kept raw in the cached device so that new data can be added progressively before being aggregated at the 10 minutes level.

The displayed time range can be reduced. By default, data is computed over 24 hours with a 10-minute granularity for performance reasons. If needed, this period can be reduced through configuration.


### Real time
An API must allow real-time visualization of new messages arriving on the platform, and therefore the creation of new pivot devices on this device. The preferred approach would be to use a streamed connection that provides the information corresponding to each frame when a new device is received.

For a given device, the information to receive includes the message reception time as indicated by the network, `rxTimestampMs`, as well as the payload size. The API must also expose the displayed `networkStatus` and the displayed status.

The `networkTimestamp` must also be retrieved and displayed. The `deviceId` is used for search. The `frameCounter` and `framePort` must be displayed when available.

The API must display the number of network stations that received the message, as well as the RSSI and SNR for the station with the highest SNR value. 


## Implementation

### Endpoints

| Method | Path | Usage |
|---|---|---|
| GET | `/capture/1.0/stats/device/{id}` | Statistics of the last hours (`CaptureDeviceStatsResponseItf`) |
| GET | `/capture/1.0/stats/device/{id}/live` | Real time frames, Server Sent Events stream (`text/event-stream`) |

Both require `ROLE_LOGIN_COMPLETE` and a device role (at least read) on the device: the rights are decided by the devices
module (`DeviceManagementService.getReadableDevice`), itself relying on the users module (roles and ACLs of the device
groups, or a readable instance for a master device). A deleted device stays readable. Errors: `dev-device-invalid-id`
(400), `dev-device-forbidden` (403), `dev-device-not-found` (404), `capture-live-too-many` (429, stream only).

### Data source

Both APIs read the stored pivots, collection `capture_pivot_raw`, filtered on `metadata.deviceId` (set by the drivers)
and `rxTimestampMs` (platform reception time), index `capture_meta_dev_rxts` `{ metadata.deviceId: 1, rxTimestampMs: 1 }`.
Only the needed fields are read (projection). The pivots are stored asynchronously by batches
(`capture.raw.store.async.batch.timeout`): a frame can appear in the database up to this delay after its reception.

### Statistics computation

The window is split into periods (buckets) aligned on UTC: 144 periods of 10 minutes for 24 hours by default. The
window ends with the current period; the hours are UTC hours, the first one can be partial.

For each frame (ordered by reception time, then frame counter):

- **received**: every stored pivot of the device counts as a received frame, whatever its status;
- **radio** (frames with at least one station): best RSSI = RSSI of the best station, best SNR = best SNR of all the
  stations, number of stations, **theoretical noise floor** = RSSI - SNR of the station with the best RSSI;
- **lost frames**, from the uplink frame counter (`metadata.frameCounterUp`) compared with the previous frame:
  - same counter: retransmission, nothing lost;
  - counter increased: the missing counters are lost (1 then 3: 1 lost), whatever the gap, many frames may have
    been lost;
  - counter decreased: the counter rolled over through zero or has been reset (join, reboot). The counter size depends
    on the network (12, 16, 32 bits or other) and is not known, so a decrease is the only indication used, even when
    many frames have been lost. The frame is the first one of a new counter sequence: the counters before it are not
    counted as lost (250 then 3: nothing lost; 4095 then 0: nothing lost); the frames between the previous value and
    the unknown maximum can't be counted either;
  - the first frame of the window has no previous frame: nothing lost before it;
  - a frame without counter (unknown, never read as 0) counts no loss and does not break the sequence: the next frame is
    compared with the last known counter. The Chirpstack non uplink events (join, status, ack, txack...) are not frames
    and are rejected by the drivers.
  The losses are counted in the period of the frame that reveals them. The loss rate is not computed:
  `framesTheoretical = framesReceived + framesLost`, rate = `framesLost / framesTheoretical` on the front-end.

Per period: frames, lost, best RSSI (max), best SNR (max), stations min / max / average, average noise floor. Per hour:
received and lost. Over the window: the same totals and radio values. Radio values are `null` without radio data.

### Cache and update

- Cache `CaptureDeviceStatsCache` (standard `ObjectCache`), `capture.stats.cache.max.size` devices, the least used
  entries are removed first.
- A call within `capture.stats.refresh.minutes` (5) of the last update returns the cached values (`computedAtMs`,
  `nextRefreshMs` tell when the values have been / can be updated). Concurrent calls on a device wait for one update.
- The update does not purge the cache: the closed periods are kept, the periods that can still change are rebuilt
  from the database: the period that was open at the last update, moved back by the storage delay (asynchronous batch
  timeout + 1 minute). This is the "raw" part of the cache: instead of keeping the raw frames in memory, these periods
  are read again (a few minutes of frames), then aggregated. The frame counter of the last frame of the previous
  period is kept to count the losses at the junction. The periods leaving the window are dropped.
- Protection: at most `capture.stats.max.frames` frames are read in one computation; above, `truncated` is true and
  the next update rebuilds the whole window.

### Real time stream

`GET /capture/1.0/stats/device/{id}/live`, Server Sent Events:

- `open` `{ deviceId, pollMs, expiresMs }`, then the last `capture.live.initial.frames` (20) stored frames, oldest
  first, as `frame` events;
- `frame` (`CaptureLiveFrameResponseItf`, the SSE id is the frame id) for each new stored frame: `rxTimestampMs`,
  `nwkTimestamp`, `payloadSize`, `nwkStatus`, `status`, `frameCounter`, `framePort`, number of `stations`, `rssi` and
  `snr` of the station with the highest SNR;
- `ping` `{ timeMs }` every `capture.live.ping.s` (25 s) without frame, to keep the connection open through proxies;
- an empty SSE comment (`:` line, ignored by the client) at each poll without ping: the server only detects a client
  gone (reload, navigation, aborted fetch) when a write fails, so a closed stream leaves the per user and per instance
  limits within one or two polls instead of one or two pings.

One scheduled poller (`capture.live.poll.ms`, 5 s) reads the database once per watched device whatever the number of
streams on it, the devices in parallel (virtual threads). Each poll reads the frames received since the storage delay,
the ids already sent on a stream are ignored: a frame stored late is sent once, when it appears. Works with several
backend instances (each instance polls the database for its own streams).

Limits: the server closes a stream after `capture.live.max.duration.s` (30 minutes), the client reconnects (the rights
are verified again); `capture.live.max.per.user` (3) streams per user and `capture.live.max.total` (500) per instance,
`capture-live-too-many` (429) above. The errors are returned in JSON before the stream opens. The response has
`Cache-Control: no-cache` and `X-Accel-Buffering: no` (no nginx buffering). The async dispatch closing a stream is
allowed in the capture security chain. As `EventSource` can't send the `Authorization` header, the front-end reads the
stream with `fetch` (see the skill).

### Configuration (`capture.properties`)

| Key | Default | Usage |
|---|---|---|
| `capture.stats.window.hours` | 24 | Displayed period, 1 to 24 hours |
| `capture.stats.bucket.minutes` | 10 | Radio period, must divide 60 |
| `capture.stats.refresh.minutes` | 5 | Minimum time between two updates of a device |
| `capture.stats.cache.max.size` | 500 | Devices in the statistics cache |
| `capture.stats.cache.log.period` | PT24H | Cache state log period |
| `capture.stats.max.frames` | 50000 | Frames read in one computation |
| `capture.live.poll.ms` | 5000 | Database polling period of the streams |
| `capture.live.max.duration.s` | 1800 | Maximum duration of a stream |
| `capture.live.max.per.user` | 3 | Streams per user |
| `capture.live.max.total` | 500 | Streams per instance |
| `capture.live.initial.frames` | 20 | Frames sent when the stream opens |
| `capture.live.ping.s` | 25 | Keep alive period |

The front-end skill is [skill_device_statistics](skills/skill_device_statistics/SKILL.md).

