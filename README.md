# Peloton Dashboard

A home screen for Peloton tablets in the style of Apple's, sharing its look with [Hearth](https://github.com/timkatz/hearth). Nature walks, your apps, live heart rate, an audiobook under the video, and a clock when nobody is using it.

It runs beside Peloton's own software. It never controls the belt or the resistance, and it does not unlock Peloton classes.

![The home screen](docs/screenshots/home.jpg)

| | |
| --- | --- |
| ![Wallpaper and glass](docs/screenshots/settings-wallpaper.jpg) | ![Clock and screensaver](docs/screenshots/settings-standby.jpg) |
| ![Heart rate](docs/screenshots/settings-heart.jpg) | ![Widgets](docs/screenshots/settings-widgets.jpg) |
| ![The Landscape face](docs/screenshots/face-landscape.jpg) | ![The Analog face](docs/screenshots/face-analog.jpg) |

These pictures are of the built-in demo, with made-up readings.

## Which Pelotons work

Check this first. Only one model has been tried.

| Machine | Tablet model | Status |
| --- | --- | --- |
| Tread | `PLTN-TTR01`, Android 10 | **Tested.** Installs and runs. See what is still unproven below. |
| Bike | not checked | **Not tested.** Next in line. |
| Bike+, Row, Tread+, newer models | not checked | **Not tested.** |

To find your model, on the tablet open **Settings > Device Settings > System > About tablet**. The app needs Android 7 or newer. On an untested model, expect surprises.

### What has been proven on the Tread

| Feature | Status |
| --- | --- |
| Installs, opens, Peloton stays the main home screen | Works |
| Nature videos | Worked in version 0.1 |
| Peloton's walk, speed bar, speed knob, stop button and safety key with another app in front | Worked, tested with a different launcher and an active membership |
| Heart rate, Bluetooth page, Audible, Spotify, Plex, the floating button | Built, not yet proven |
| Anything after canceling a Peloton membership | Not tested |

## Install

You need a Mac, a USB cable that carries data, and about 20 minutes. Keep the belt stopped and the safety key out.

### 1. Get the Mac ready

Install [Homebrew](https://brew.sh), then paste this into Terminal:

```sh
brew install openjdk@21 oven-sh/bun/bun
brew install --cask android-commandlinetools android-platform-tools
export JAVA_HOME="$(brew --prefix openjdk@21)/libexec/openjdk.jdk/Contents/Home"
export ANDROID_HOME="$(brew --prefix)/share/android-commandlinetools"
sdkmanager --sdk_root="$ANDROID_HOME" "platforms;android-35" "build-tools;35.0.0"
```

### 2. Turn on USB debugging on the Peloton

1. Open **Settings > Device Settings > System > About tablet**.
2. Scroll to the bottom and tap **Build number** 7 times.
3. Go back one screen and open **Developer options**.
4. Turn on **USB debugging**.

Do not tap **Factory Reset**, which is on the same screen.

### 3. Connect the cable

1. Plug the Mac into the USB port on the Peloton's screen.
2. On the Mac, click **Allow** if it asks about an accessory.
3. On the Peloton, tick **Always allow from this computer** and tap **Allow**.
4. Check it: `adb devices` should list one device, with the word `device` after it.

### 4. Build and install

In the same Terminal window:

```sh
git clone https://github.com/timkatz/peloton-dashboard.git
cd peloton-dashboard
bin/install
```

This builds the app, installs it, turns on its floating **Dashboard** button, and opens it.

### 5. First time on the Peloton

1. Enter your Tread Lock code if it asks.
2. Tap the gray **Settings** icon at the end of the dock.
3. Choose your wallpaper, your town for the weather, and your heart rate band.

Then stand on the side rails, start the belt at its slowest speed, and check that the speed knob, the stop button and the safety key all still work with the dashboard open.

### Without the cable

```sh
adb tcpip 5555
adb connect <the Peloton's IP address>:5555
```

This lasts until the Peloton restarts. Turn it off with `adb usb`.

### Remove it

```sh
adb uninstall dev.local.workoutdash
```

## Everyday use

- **Come back from any app:** tap the floating **Dashboard** button on the left edge. Drag it up or down to move it.
- **Leave a video or website:** tap **Close**.
- **Audiobook or music under a video:** open Audible or Spotify from the dock, sign in, start playing, tap **Done**, then pick a video. Videos start muted.
- **Start walking:** tap **Start walk**, then choose Just Run in Peloton.

### Heart rate bands

The app reads the standard Bluetooth heart rate signal and lets you choose which band is yours. It only shows the number; it does not save it.

| Band | What to do |
| --- | --- |
| WHOOP | Turn on HR Broadcast in the WHOOP app |
| Garmin | Turn on Broadcast Heart Rate on the watch |
| Peloton band, chest straps | Put it on |
| Apple Watch | It does not broadcast by itself. Use an iPhone app that rebroadcasts its heart rate |

Android asks for Location permission because it needs it to look for Bluetooth bands. The app never reads your location.

### Apps

| App | How it opens |
| --- | --- |
| YouTube, Plex | Their websites, inside the dashboard |
| Audible, Spotify | Their web players, which keep playing under everything else |
| Netflix and anything else installed | The app itself |

There is no Google Play Store on the Tread, so the official YouTube app is not expected to work.

## Safety rules

- Never control the machine: no speed, incline, resistance, start or stop
  commands.
- Never bypass or hide Tread Lock, the safety key or the stop button.
- Peloton's launcher stays the default home app.
- Landscape only. A portrait launcher (Fossify) flipped the screen and the
  Tread Lock keypad stopped taking taps until it was closed.
- Tread: after each change that runs during a walk, retest speed knob, stop button
  and safety key from the side rails.

## If something goes wrong

- **The lock keypad ignores taps:** tap the Peloton logo at the bottom and enter the code there, or restart the Peloton.
- **The app disappeared:** a Peloton update may have removed it. Run `bin/install` again.

## How it is built

```
web/      The home screen, settings and clock faces (Svelte 5). Styles and faces come from Hearth.
shared/   Two small types the Hearth faces expect.
app/      The Android app: shows web/, plays videos, reads heart rate, draws the floating button.
docs/     Screenshots and notes on each machine.
```

`cd web && bun install && bun run dev` runs the demo in a browser. `?demo`, `?settings=look` and `?standby=flip` open it in a given state. `bun run check` checks types.
