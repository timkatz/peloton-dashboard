# peloton-dashboard

A custom dashboard app for Peloton machines, starting with the Tread and then
the Bike. Nature videos on screen, an audiobook on the phone, and no Peloton
membership needed.

Status: planning. No app code yet.

## Goals

- Big buttons, easy to hit while moving
- Nature videos: hand-picked, one tap each
- Start a workout: opens Peloton's own free mode (Just Run on the Tread)
- Clock, weather, workout timer
- Reachable from the machine itself, with no computer attached
- Later, if possible: read live stats and save workouts to Apple Health

## Safety rules

- Never control the machine: no speed, incline, resistance, start or stop
  commands.
- Never bypass or hide Tread Lock, the safety key or the stop button.
- Peloton's launcher stays the default home app.
- Landscape only. A portrait launcher (Fossify) flipped the screen and the
  Tread Lock keypad stopped taking taps until it was closed.
- Tread: after each change that runs during a walk, retest speed knob, stop button
  and safety key from the side rails.

## Devices

One app for all machines. Anything specific to a machine goes in its own
profile, so shared screens never assume a treadmill or a bike.

| Machine | Status | Notes |
|---|---|---|
| Tread | first target | [docs/devices/tread.md](docs/devices/tread.md) |
| Bike | next | [docs/devices/bike.md](docs/devices/bike.md) |

## Connecting

Turn on USB debugging first (done on the Tread, not yet on the Bike). WiFi adb
is off after a restart; turn it back on by cable:

    adb tcpip 5555
    adb connect <machine-ip>:5555

Turn it off when finished: `adb usb`

## Open questions

- Does Just Run work after canceling? Third-party sites say yes; not confirmed
  with Peloton.
- Can our app open Just Run directly, or only the Peloton app?
- Can another app read speed and incline (Tread) or cadence, resistance and
  power (Bike)?
- How does the user open the dashboard from Peloton's home screen?
- Apple Health: WHOOP should record heart rate through its iPhone app. Untested.
- Peloton updates may remove the app or turn off developer options.
