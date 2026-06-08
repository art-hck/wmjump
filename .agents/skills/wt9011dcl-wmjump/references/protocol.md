# WT9011DCL-BT5.0 Protocol Reference

## Primary Sources

- Official WitMotion BLE 5.0 sample repository: https://github.com/WITMOTION/WitBluetooth_BWT901BLE5_0
- Official Android BLE SDK quick start: https://wit-motion.gitbook.io/witmotion-sdk/ble-5.0-protocol/sdk/android_sdk-quick-start
- WT9011DCL-BT5.0 datasheet/protocol mirror: https://device.report/manuals/witmotion-wt9011dcl-bt5-0-datasheet
- WitMotion SDK download center: https://www.wit-motion.com/SDK.html

The sample repository targets the same WT9011DCL BLE family but uses a vendor AAR and Java. WMJump intentionally uses Android GATT directly.

## BLE Contract Used by WMJump

| Role | UUID |
|---|---|
| Service | `0000ffe5-0000-1000-8000-00805f9a34fb` |
| Notifications | `0000ffe4-0000-1000-8000-00805f9a34fb` |
| Writes | `0000ffe9-0000-1000-8000-00805f9a34fb` |
| CCCD | `00002902-0000-1000-8000-00805f9b34fb` |

After connection, request high connection priority, discover services, enable notifications on `FFE4`, and write commands through `FFE9`.

## Default Motion Frame

The default notification frame is exactly 20 bytes:

```text
55 61 axL axH ayL ayH azL azH wxL wxH wyL wyH wzL wzH rollL rollH pitchL pitchH yawL yawH
```

Decode each pair as a signed little-endian 16-bit integer.

```text
acceleration_g = raw / 32768 * 16
angular_velocity_dps = raw / 32768 * 2000
angle_degrees = raw / 32768 * 180
```

BLE notifications may contain partial frames or multiple frames. Maintain a byte buffer, search for `55 61`, preserve an incomplete suffix, and parse every complete frame. Do not parse values as unsigned.

WMJump reconstructs per-frame timestamps within a notification batch from the configured sample period. At `200 Hz`, the period is `5 ms`.

## Register Response

Read a register with:

```text
FF AA 27 XX 00
```

The BLE register response begins:

```text
55 71 startRegL startRegH data1L data1H ...
```

Responses may also be fragmented or coalesced with motion frames.

## Commands Used by WMJump

| Operation | Command |
|---|---|
| Set 50 Hz | `FF AA 03 08 00` |
| Set 100 Hz | `FF AA 03 09 00` |
| Set 200 Hz | `FF AA 03 0B 00` |
| Save current settings | `FF AA 00 00 00` |
| Read battery register `0x64` | `FF AA 27 64 00` |

WMJump sends the save command about `150 ms` after changing the output rate. The selected rate and sensor BLE address are remembered by the app.

Official general protocol documentation describes an unlock command before writes. The current user's sensor accepts the output-rate command without it. Preserve observed working behavior unless a reproducible failure requires changing it.

## Battery

For a `55 71 64 00 ...` response, WMJump reads the unsigned voltage word at bytes 4 and 5:

```text
voltage_v = raw / 100
```

The app requests it after connection and every `30 s`. Battery percentage is an app-side interpolation over a voltage curve, not a precise state-of-charge value reported directly by the sensor.

## Device Characteristics and Limits

- Acceleration range: `+/-16 g`.
- Gyroscope range: `+/-2000 deg/s`.
- Output rates: `0.2-200 Hz`; WMJump supports setting `50`, `100`, and `200 Hz`.
- Bluetooth 5.0, built around nRF52832 according to the datasheet.
- Euler pitch has a `+/-90 degree` singularity and axes become coupled near it. Avoid using Euler angles as the primary jump boundary signal.
- The device documentation describes streaming and configuration, not an onboard recording workflow used by WMJump.

## Parser Invariants

- Test split frames and multiple frames in one notification.
- Test negative values and scale extremes.
- Reset parser buffering and timestamp state on disconnect or rate changes.
- Keep motion (`55 61`) and register (`55 71`) parsing independently testable.
