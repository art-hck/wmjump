# WMJump Architecture Reference

## Stack

- Native Android application.
- Kotlin, Jetpack Compose, StateFlow, and Android GATT.
- `minSdk 26`, `targetSdk 35`, Java/Kotlin 17.
- Build and verification run through Docker Compose.

Do not introduce React Native, Expo, PWA, or a backend unless explicitly requested.

## Ownership Map

| Area | Current owner |
|---|---|
| UI and app actions | `app/src/main/java/dev/wmjump/ui/WMJumpApp.kt` |
| UI adapter and service binding | `app/src/main/java/dev/wmjump/MainViewModel.kt` |
| State, preferences, orchestration | `app/src/main/java/dev/wmjump/SensorSessionController.kt` |
| BLE scanning, GATT, commands | `app/src/main/java/dev/wmjump/sensor/WitMotionBleClient.kt` |
| Motion packet parsing/timestamps | `app/src/main/java/dev/wmjump/sensor/WitMotionPacketParser.kt` |
| Battery register parsing | `app/src/main/java/dev/wmjump/sensor/WitMotionBatteryParser.kt` |
| Sensor models | `app/src/main/java/dev/wmjump/sensor/SensorModels.kt` |
| Gravity readiness gate | `app/src/main/java/dev/wmjump/jump/GravityEstimator.kt` |
| Jump state machine | `app/src/main/java/dev/wmjump/jump/JumpDetector.kt` |
| Result export | `app/src/main/java/dev/wmjump/jump/CsvExporter.kt` |
| Raw diagnostic export | `app/src/main/java/dev/wmjump/jump/DiagnosticRecording.kt` |
| BLE/session lifecycle owner | `app/src/main/java/dev/wmjump/SensorForegroundService.kt` |
| Streaming session files | `app/src/main/java/dev/wmjump/SessionFileStores.kt` |
| Completed training history | `TrainingHistoryStore` in `SessionFileStores.kt` |

## Data Flow

```text
BLE FFE4 notification
  -> WitMotionPacketParser
  -> SharedFlow<SensorSample>
  -> SensorSessionController.processSample
     -> GravityEstimator
     -> streaming diagnostic file
     -> JumpDetector
     -> StateFlow<AppUiState>
  -> bound MainViewModel
  -> Compose UI / CSV export
```

The BLE client emits samples through a `MutableSharedFlow` with extra capacity `512`. Avoid blocking the GATT callback or doing expensive work there.

## Remembered Configuration

`SensorSessionController` stores:

- sensor name;
- sensor BLE address;
- requested output rate, default `200 Hz`.
- developer mode visibility;
- selected theme mode: system, dark, or light;
- active training start time.

On startup it attempts to reconnect to the remembered address. On every connection it reapplies the remembered output rate once.

## Gravity Calibration

`GravityEstimator` requires `200` consecutive stationary samples:

- acceleration magnitude in `0.92..1.08 g`;
- gyro magnitude below `25 deg/s`.

Movement resets progress. Training recording requires readiness. Jump boundaries currently use acceleration magnitude, so mounting orientation is not expected to determine detection, provided the sensor is firmly attached.

## Background Behavior

`SensorForegroundService` owns `SensorSessionController`, BLE, detector state, active recording, and the session files. `MainViewModel` is a bound UI adapter. Active-mode flags and files allow a sticky service restart to resume the session and reconnect to the remembered sensor.

Any claim of robust background recording must still test:

- switching to the camera and returning;
- screen off;
- activity recreation;
- app process kill;
- BLE disconnect/reconnect.

Do not call the design phone-independent recording: measurement still depends on the phone receiving BLE data.

## Exports

Normal jump CSV columns:

```text
jump_time,height_cm,flight_time_ms,takeoff_peak_g,flight_core_ms,minimum_acceleration_g,landing_acceleration_g
```

Raw diagnostic CSV columns:

```text
elapsed_ms,recorded_at,activity,acc_x_g,acc_y_g,acc_z_g,acc_magnitude_g,gyro_x_dps,gyro_y_dps,gyro_z_dps,gyro_magnitude_dps,angle_x_deg,angle_y_deg,angle_z_deg
```

Diagnostic labels are `rest`, `walk`, `lateral`, and `jump`. Repeated starts continue accumulating until explicitly cleared. Diagnostic samples stream to the app's internal `sessions/diagnostic-current.csv` instead of accumulating in memory.

Completed trainings with at least one detected jump are stored as individual CSV files under `files/training-history/`. The active training continues to use `sessions/jumps-current.csv` so it can recover after process restart. The first launch after the history feature was introduced migrates the previous current result into history when possible.

## Verification

Add focused JVM tests under `app/src/test`. Current parser and detector logic are intentionally isolated from Android APIs.

Run the complete check:

```bash
docker compose run --rm android ./gradlew test assembleDebug lintDebug
```

The APK must be present at:

```text
app/build/outputs/apk/debug/app-debug.apk
```
