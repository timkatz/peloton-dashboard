# tread-dashboard

A custom dashboard app for a Peloton Tread, for walking with nature videos on
screen and an audiobook on the phone, without needing a Peloton membership.

Status: planning. No app code yet.

## Goals

- Big buttons, easy to hit while walking
- Nature walks: hand-picked videos, one tap each
- Start a walk: opens Peloton's own Just Run
- Clock, weather, walk timer
- Reachable from the Tread itself, with no computer attached
- Later, if possible: read speed/incline and save walks to Apple Health

## Safety rules

- Never control the belt: no speed, incline, start or stop commands.
- Never bypass or hide Tread Lock, the safety key or the stop button.
- Peloton's launcher stays the default home app.
- Landscape only. A portrait launcher (Fossify) flipped the screen and the
  Tread Lock keypad stopped taking taps until it was closed.
- After each change that runs during a walk, retest speed knob, stop button
  and safety key from the side rails.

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

## Connecting

USB debugging is on. WiFi adb is off after a restart; turn it back on by cable:

    adb tcpip 5555
    adb connect <tread-ip>:5555

Turn it off when finished: `adb usb`

## Open questions

- Does Just Run work after canceling? Third-party sites say yes; not confirmed
  with Peloton.
- Can our app open Just Run directly, or only the Peloton app?
- Can another app read speed and incline?
- How does the user open the dashboard from Peloton's home screen?
- Apple Health: WHOOP should record heart rate through its iPhone app. Untested.
- Peloton updates may remove the app or turn off developer options.
