# Tread

## Device facts (checked 2026-12-31)

| | |
|---|---|
| Model | PLTN-TTR01 |
| Android | 10 (API 29), security patch 2023-02-05 |
| CPU | arm64-v8a |
| Screen | 1920x1080 landscape, 240 dpi |
| Free space | about 1.6 GB of 4 GB before Firefox |
| Google Play | none found |
| Home app | `com.peloton.launcher/.LauncherActivity` |
| Just Run screen | `com.peloton.activity/com.onepeloton.freestyle.consolidated.activity.FreestyleWorkoutActivity` |

With another app in front during Just Run, the walk kept going and Peloton
showed its own speed/incline bar on top. Speed knob, stop button and safety
key all worked. This was tested with an active membership only.

## Open questions

- Does Just Run work after canceling? Third-party sites say yes; not confirmed
  with Peloton.
- Is there a passive source of readings independent of the workout metrics service?
- Tread Lock re-locked once, 20 seconds after a correct code ("unlock timeout").
  A second try worked. Cause not known.

## Passive workout readings (2026-12-31)

The stationary check used the local debug build. With Dashboard in the foreground
and the display awake, Android listed our binding request but reported a null
binder and no running MetricsService instance. No readings arrived. Peloton
remained the default launcher. No belt or safety-key tests were performed.

### What the installed software shows

- Workout services 1.4.1598 (1041598) defines register/unregister callbacks
  3 and 4 and update callback 1. The app checks this version and the interface
  descriptor before registering. Recheck the contract after firmware updates.
  No auto-create, workout action or machine command is needed to request a listener.
- In MetricsServiceBundleCreator, a METRICS update contains a Map named
  `metrics_tread_map`. Read `speed.current`, `incline.current` and cumulative
  `distance`. Target fields describe different values. Peloton's display
  converters indicate mph, percent grade and miles. Confirm against the bar
  before relying on these units or totals.
- System Plugin UI 1.1.1303 was running while idle. Its metrics callback is
  fed by a WorkoutTracker. Its startMetrics implementation can cancel and
  reinitialize tracking. Do not invoke it. TreadMetricsMapper gets safety-key
  state separately from TreadSensorData.getScEmergencyKeyState(). No key
  field was found in the workout map. Leave it unknown. Never infer it from
  speed, a dropout or the timer. No firmware or plugin service was called.

### Recording limits

Only samples during the dashboard timer count. A first reading establishes
the baseline. Pause, disconnect, a counter reset or more than five seconds
between readings breaks continuity. Gaps are excluded. Verify the proposed
miles at Finish, especially if readings started late or ended early. Observed
peaks and distance sync as workout details. Unsaved samples are in memory
and can be lost if Android kills the process. The timer itself is persisted.

### Supervised Just Run check

On 2026-12-31 the dashboard timer ran alone, then the operator opened Just
Run and reported completing a brief belt test. Dashboard stayed alive in the
background. Android continued to show a null metrics binder and no callback
registration or Tread map was logged. The workout app was a client of
AffernetService. The external Tread pill broadcast indicates third-party
workout status. It supplied no verified speed, incline or key data.

This test predates the Free Run screen. Automatic mileage, live units, the
physical controls with the new screen, and key status remain unverified.
Each further belt test needs separate approval and the operator on the rails.
