# WMJump Prompt Recipes

Use these prompts as task templates. Attach or name the relevant project files and give measured ground truth instead of asking for speculative tuning.

## Analyze a New Video Test

```text
Use $wt9011dcl-wmjump to analyze the new WMJump video-labelled test.

Video flight times in jump order:
1. <ms>
2. <ms>

Files:
- wmjump-<timestamp>.csv
- wmjump-diagnostic-<timestamp>.csv

Compare every jump, report count/MAE/bias, identify whether errors come from takeoff or landing boundaries, and compare against the saved regression corpus. Do not change code until the evidence supports a specific hypothesis.
```

## Improve the Detector

```text
Use $wt9011dcl-wmjump to improve jump timing without overfitting.

Treat one video-labelled session as tuning data and the other as held-out validation. Replay all non-video diagnostic sessions to check recall and false positives. Implement only a change that improves held-out timing while preserving detection behavior, add focused tests, and run the full Docker Compose Gradle verification.
```

## Investigate Missing or False Jumps

```text
Use $wt9011dcl-wmjump and systematic debugging to investigate why jumps are missing or falsely detected in <file>.

Separate BLE transport loss, parser/timestamp issues, gravity readiness, detector state transitions, and threshold behavior. Show evidence for the root cause before editing code. Verify any fix against all saved diagnostic sessions.
```

## Review BLE or Register Handling

```text
Use $wt9011dcl-wmjump to review the WT9011DCL BLE implementation for <problem>.

Compare current direct-GATT behavior with the official protocol references. Preserve fragmented/coalesced frame handling, signed little-endian decoding, and current working device behavior. Add byte-level tests for any parser or command change.
```

## Strengthen Background Recording

```text
Use $wt9011dcl-wmjump to make background recording reliable while the camera is active.

First document which component owns BLE and samples today. Distinguish activity backgrounding, activity recreation, process death, and BLE reconnect. Do not claim phone-independent recording. Implement and test the smallest lifecycle-safe improvement.
```

## Audit a Proposed Calibration Model

```text
Use $wt9011dcl-wmjump to audit this proposed calibration model: <description>.

Check for train/test leakage, sample-size risk, jump-style imbalance, false-positive regressions, and implausible extrapolation. Evaluate on held-out video data and all saved raw sessions. Report whether it is suitable for production, experimental display, or data collection only.
```
