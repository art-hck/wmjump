# Jump Detection and Validation

## Current Detector

The detector uses acceleration magnitude so takeoff and landing remain independent of mounting orientation.

| Parameter | Current value |
|---|---:|
| Takeoff threshold | `2.20 g` |
| Flight threshold | `0.65 g` |
| Landing threshold | `2.90 g` |
| Required low acceleration | `20 ms` |
| Takeoff-to-flight window | `200 ms` |
| Minimum flight | `180 ms` |
| Maximum flight | `900 ms` |
| Refractory period | `1500 ms` |
| Calibration feature core threshold | `1.20 g` |
| Takeoff peak feature window | `500 ms` |

State sequence:

```text
Ready -> strong takeoff -> sustained low acceleration -> Flight -> landing impact -> Ready
```

The candidate flight starts at the first low-acceleration sample, not after the `20 ms` confirmation delay. The landing timestamp is the first sample at or above the landing threshold.

## Height Formula

Use flight time only after validating its boundaries:

```text
t_seconds = flight_time_ms / 1000
height_cm = 9.80665 * t_seconds^2 / 8 * 100
```

The formula assumes equal center-of-mass height at takeoff and landing. Its dominant current error is boundary detection, not arithmetic.

## Calibration Features

Normal result CSV includes:

- `takeoff_peak_g`: maximum acceleration magnitude near takeoff;
- `flight_core_ms`: longest interval at or below `1.20 g`;
- `minimum_acceleration_g`: minimum magnitude during the flight candidate;
- `landing_acceleration_g`: landing threshold-crossing magnitude.

Use these fields for analysis. Do not deploy a learned correction until it generalizes to held-out sessions and jump styles.

## Saved Regression Corpus

Relevant raw diagnostic files in `reports/`:

- `wmjump-diagnostic-20260608-1338.csv`: mixed rest/walk/lateral/jumps; expected 10 jumps and no false detections in non-jump labels.
- `wmjump-diagnostic-20260608-1416.csv`: expected 6 jumps.
- `wmjump-diagnostic-20260608-1437.csv`: expected 8 jumps including standing block jumps.
- `wmjump-diagnostic-20260608-1525.csv`: four video-labelled jumps.

Do not modify or relabel these source artifacts while tuning.

## Current Video Truth

Video-labelled flight times and current detector/app outputs:

| Session | Jump | Video ms | Current ms | Error ms |
|---|---:|---:|---:|---:|
| 1525 | 1 | 525 | 590 | +65 |
| 1525 | 2 | 583 | 520 | -63 |
| 1525 | 3 | 558 | 515 | -43 |
| 1525 | 4 | 375 | 475 | +100 |
| 1628 | 1 | 450 | 515 | +65 |
| 1628 | 2 | 408 | 490 | +82 |
| 1628 | 3 | 583 | 535 | -48 |
| 1628 | 4 | 525 | 485 | -40 |
| 1628 | 5 | 325 | 420 | +95 |
| 1628 | 6 | 617 | 555 | -62 |

Across these ten labelled jumps, the historically recorded timing MAE is about `66.3 ms` with signed bias about `+15.1 ms`. The raw diagnostic file for session `1628` was not preserved, so only session `1525` can be replayed automatically. Its replay baseline is MAE `67.8 ms` with signed bias `+14.8 ms`.

The detector compresses results toward the middle: short flights are overestimated and long flights are underestimated. A single global threshold adjustment has not solved this.

## Required Evaluation Procedure

Before changing detector behavior:

1. State the hypothesis and which signal or boundary is wrong.
2. Choose training/tuning sessions and keep at least one video-labelled session held out.
3. Replay all diagnostic sessions with unchanged sample ordering and timestamps.
4. Measure:
   - expected and detected jump count;
   - false positives by non-jump label;
   - timing error for each video-labelled jump;
   - MAE and signed bias;
   - behavior by jump style and flight duration.
5. Compare against the current baseline.
6. Reject a change that improves timing but loses jumps or introduces false positives without an explicit accepted tradeoff.
7. Add focused unit tests for the intended state-machine behavior.
8. Run the complete Gradle verification.

Never fit and report accuracy on the same ten video jumps as proof of generalization. A low-error formula trained on this small set is a hypothesis, not a production model.

## Data Collection Guidance

For a useful new labelled test:

- record one continuous diagnostic session when practical;
- keep sensor firmly attached near the sacrum;
- capture synchronized video with enough frame rate to identify takeoff and landing;
- provide ordered video flight times and jump style;
- include weak, medium, strong, approach, and standing jumps when safe;
- include negative activities when changing false-positive behavior;
- export the normal result CSV; raw diagnostics remain preferred for boundary work.

Avoid maximum-effort jumps when unsafe. Dataset diversity matters more than intensity.
