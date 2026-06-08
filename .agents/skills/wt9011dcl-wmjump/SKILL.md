---
name: wt9011dcl-wmjump
description: Project-specific guidance for developing and validating the native Android WMJump app with the WitMotion WT9011DCL-BT5.0 BLE IMU. Use when working on the sensor BLE connection, packet parsing, register commands, battery or output-rate handling, foreground recording, jump detection, diagnostic CSV analysis, video-based calibration, or regressions involving this sensor.
---

# WT9011DCL WMJump

Treat this skill as the project-specific source of procedure. Treat the current code and tests as the source of actual behavior.

## Source Priority

Use sources in this order:

1. Current project code and tests.
2. Recorded WMJump CSV files and observed behavior on the user's sensor.
3. Official WitMotion datasheet, SDK documentation, and sample repository.
4. Generic Android, BLE, IMU, or signal-processing guidance.

Call out conflicts instead of silently choosing a source. Do not replace working direct-GATT behavior with the vendor AAR unless the user explicitly requests that migration and its risks are justified.

## Select References

- Read [references/protocol.md](references/protocol.md) for BLE UUIDs, frame formats, scaling, commands, and device limitations.
- Read [references/architecture.md](references/architecture.md) before changing Android lifecycle, BLE ownership, recording, state, or exports.
- Read [references/jump-detection-validation.md](references/jump-detection-validation.md) before changing thresholds, timing boundaries, height calculation, calibration, or learned models.
- Read [references/prompt-recipes.md](references/prompt-recipes.md) when structuring a new investigation or asking another agent to analyze project artifacts.

## Required Workflow

1. Inspect the relevant current implementation and tests before proposing a change.
2. For sensor issues, separate transport, parser, timestamping, detection, and presentation failures.
3. Add or update focused tests for changed byte-level, timing, or detector behavior.
4. For detector changes, replay every applicable saved diagnostic session and compare against held-out video truth.
5. Report detection count, false positives, timing MAE, signed bias, and known limitations.
6. Verify with:

```bash
docker compose run --rm android ./gradlew test assembleDebug lintDebug
```

The debug APK is `app/build/outputs/apk/debug/app-debug.apk`.

## Non-Negotiable Constraints

- Keep the app native Android with Kotlin and Jetpack Compose.
- Preserve signed little-endian parsing and fragmented/coalesced BLE notification handling.
- Keep the sensor output rate at `200 Hz` by default unless an experiment explicitly changes it.
- Do not assume BLE notification arrival time equals each sample time; notifications may batch frames.
- Use acceleration magnitude for orientation-independent takeoff and landing detection. Treat Euler-derived vertical acceleration as telemetry unless separately validated.
- Do not tune or deploy a detector/model using the same jumps for both fitting and evaluation.
- Do not change thresholds from one session alone. Guard against false positives in rest, walking, and lateral movement.
- Calculate ballistic height from validated flight time with `h = g * t^2 / 8`, using `g = 9.80665 m/s^2`.
- Keep BLE, detector state, active recording, and recovery owned by `SensorForegroundService`; do not move them back into an Activity-scoped ViewModel.
- Do not claim phone-independent recording: this sensor/app currently streams measurements to the phone and has no implemented onboard recording workflow.

## Project-Specific Judgment

- Prefer small changes compatible with the existing direct-GATT client.
- Keep protocol parsing deterministic and independently testable.
- Keep raw diagnostic export available; it is the evidence needed for detector work.
- Prefer transparent features and held-out validation over a low-sample learned correction.
- When evidence is insufficient, improve observability and collect data rather than inventing precision.
