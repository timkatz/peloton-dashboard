# Stride for Peloton

A home screen for Peloton tablets in the style of Apple's, sharing its look with [Hearth](https://github.com/timkatz/hearth). Nature walks, your apps, live heart rate, goals and streaks, an audiobook under the video, and a clock when nobody is using it.

It runs beside Peloton's own software. It never controls the belt or the resistance, and it does not unlock Peloton classes.

![The home screen](docs/screenshots/home.jpg)

| | |
| --- | --- |
| ![Activity](docs/screenshots/activity.jpg) | ![Goals and streaks](docs/screenshots/settings-goals.jpg) |
| ![Who's this?](docs/screenshots/people.jpg) | ![Profile](docs/screenshots/settings-profile.jpg) |
| ![Wallpaper and glass](docs/screenshots/settings-wallpaper.jpg) | ![Clock and screensaver](docs/screenshots/settings-standby.jpg) |
| ![Heart rate](docs/screenshots/settings-heart.jpg) | ![Widgets](docs/screenshots/settings-widgets.jpg) |
| ![The Landscape face](docs/screenshots/face-landscape.jpg) | ![The Analog face](docs/screenshots/face-analog.jpg) |
| ![Full canvas showing Van Gogh’s portrait of Madame Ginoux](docs/screenshots/art-portrait.jpg) | ![Full canvas showing Monet’s The Beach at Sainte-Adresse](docs/screenshots/art-landscape.jpg) |

The last row shows **Art → Full canvas**. The whole painting stays in view, with its colors filling the edges. All screenshots use the built-in demo and sample readings.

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
| Audible layered over a video | Works |
| Profiles, walk and run modes, goals, streaks, activity graphs, companion | Installed or built, not yet proven |
| Heart rate from a WHOOP band | Works |
| An Audible book playing under a video | Works |
| Bluetooth page, Spotify, Plex, the floating button, other heart rate bands | Built, not yet proven |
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

This builds the app, installs it, turns on its floating **Stride** button, and opens it.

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

- **Come back from any app:** tap the floating **Stride** button on the left edge. Drag it up or down to move it.
- **Leave a video or website:** tap **Close**. Over a video the buttons fade after a few seconds; tap anywhere to bring them back.
- **Audiobook or music under a video:** open Audible or Spotify from the dock, sign in and start playing. The panel tucks away by itself and leaves a small player; tap its cover to open the panel again. Then pick a video. Videos start muted. In Peloton, Netflix and other apps, the same controls sit under the floating **Stride** button.
- **Start:** choose **Walk** or **Run** at the top right, tap **Start**, and the dashboard starts its own timer. It never opens or starts a Peloton workout. In Free Walk or Free Run, tap **Mark lap** for a split. Tap **Stride** to browse and tap the timer to return. Pausing or finishing only affects recording.
- **Art screensaver:** open **Settings > Clock & Screensaver > Art**. Choose **Layout → Full canvas** to fit the entire painting and fill the edges with a blurred background. **Full screen, framed** adds a mat and frame with a choice of fit. **Full screen, cropped** fills every edge by trimming the picture. All layouts preserve the original proportions. The tablet and companion include four works in each of twelve collections from Hearth’s public-domain museum cache. [Catalog and museum credits](web/src/standby/art.json).
- **Finish:** come back to the dashboard and tap **Finish**. Fix the minutes if they are off, check the miles against Peloton’s bar and save.

### People

Tap the picture at the top right to change person, or to add one: type a name, pick a character, done. Each person has their own look, widgets, goals, streaks, workouts and heart rate band. With two or more people, the dashboard asks who it is after the screensaver.

Profiles have no passcode, and Audible, Spotify and Peloton stay signed in to one account for everyone.

### Activity, goals and streaks

Tap the goal or streak widget to see the graphs and every past workout. Set your weekly minutes in **Settings > Goals & Streaks**, and choose whether a streak counts days in a row or weeks that reached the goal.

- It counts only workouts recorded with this dashboard. It cannot see your Peloton history.
- Minutes come from the dashboard timer. An experimental Tread listener can fill in observed miles and show speed and incline if Peloton supplies readings. The initial Just Run test produced no readings. Expect to enter distance manually. You can always enter miles manually. See [Tread notes](docs/devices/tread.md).
- Workouts are kept on the tablet, and on the companion if you connect one. Removing the app deletes the tablet's copy.

### Heart rate bands

The app reads the standard Bluetooth heart rate signal and lets you choose which band is yours. It shows the number, and saves the average and highest with each workout.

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

## The companion (optional)

A small server for your home that keeps a copy of everyone's workouts and shows them on your phone. You can also change goals there, add a workout done elsewhere, and download everything as a spreadsheet.

![The companion on a phone](docs/screenshots/companion.jpg)

You need Docker on a computer that stays on.

```sh
git clone https://github.com/timkatz/peloton-dashboard.git
cd peloton-dashboard
cp -n .env.example .env
docker compose up -d --build
```

Open `http://localhost:8794` on that computer. To connect the Peloton:

1. In the companion, open Settings (top right), then **Tablets > Connect a tablet**. You get a 6-digit code.
2. On the Peloton, open **Settings > Companion**.
3. Type the computer's home network address with `:8795` after it, then the code.

**On your phone:** the page has no sign-in, so keep it on a private network. With [Tailscale](https://tailscale.com), run `docker compose --profile tailscale up -d --build`, then `docker compose logs tailscale` and open the link it shows. The page is then at `https://peloton.<your tailnet>.ts.net` (turn on HTTPS certificates in Tailscale's DNS settings, or use `http://`). The Peloton itself always uses the home network address, not this one. In Safari, Share > Add to Home Screen makes it look like an app.

**Settings travel both ways.** Wallpaper, glass, screensaver, widgets, dock, weather town, goals and people can be changed on the tablet or in the companion, and the other follows within seconds. Each setting is kept apart and the newest change wins. Bluetooth, heart rate bands and Wi-Fi belong to the tablet and are set there.

**Bring in your Peloton history:** on a computer, sign in at members.onepeloton.com, open your workouts and choose Download Workouts. In the companion, open **Settings > Data & Backups** and choose that file. You see what is in it before anything is saved. Dates, distances, heart rate, output, calories, class names and instructors come along, and adding a newer file later only adds what is new. No Peloton password is asked for. Do this before you cancel a membership, and keep the file.

**Your data** is one SQLite file, `data/companion.db`. Once a day the companion makes a checked copy in `data-backups` and keeps the newest 30. Set `COMPANION_BACKUPS` in `.env` to a folder on another disk. To go back to a copy:

```sh
docker compose stop companion
mkdir -p data/before-restore && mv data/companion.db* data/before-restore/
cp data-backups/companion-2026-01-31.db data/companion.db   # the day you want
docker compose up -d
```

A paired tablet adds back any workouts it still has.

Tablets talk to the companion over plain http on your home network. The tablet port answers only to a pairing code or a paired tablet. Without the companion the dashboard works the same, and it catches up when the companion is back.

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
server/   The companion server (Bun, no libraries).
shared/   The sync rules, and small pieces the Hearth faces expect.
app/      The Android app: shows web/, plays videos, reads heart rate, draws the floating button.
docs/     Screenshots and notes on each machine.
```

`cd web && bun install && bun run dev` runs the demo in a browser. `?demo`, `?settings=look` and `?standby=flip` open it in a given state. `bun run check` checks types, `bun test` tests the streak and goal math, and `bin/screenshots` retakes the pictures above.

## Releases

[GitHub releases](https://github.com/timkatz/peloton-dashboard/releases) use
`vYYYY.MM.DD` in Pacific time, with `.1`, `.2` and so on for additional
releases that day. Build from the tagged source with the install instructions
above. Keep the same signing key to update an existing installation.

## License

MIT. See [LICENSE](LICENSE).

This is a personal project. It is not made or approved by Peloton, Audible, Spotify, YouTube, Netflix, Plex, WHOOP, Garmin or Apple. Their names and logos belong to them. You put it on your own machine at your own risk, and it may affect your warranty.
