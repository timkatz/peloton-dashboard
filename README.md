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

Use the [offline Tread simulator](#offline-tread-simulator) for development. If a Tread moves unexpectedly, keep it unplugged and out of service pending professional inspection.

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

- **Home screen** shows your timer, progress and labeled app shortcuts. Open **Wallpaper & Glass → Nature** for five landscapes. Existing wallpaper choices stay intact.
- **Arrange shortcuts** by holding a widget or favorite app for half a second while the timer is idle. Drag within its row and release, then tap **Done**. In edit mode, tapping a favorite unpins it. Settings also has move buttons under Widgets and Dock & Apps.
- **Weather** opens a forecast for your chosen town, with upcoming hours and a seven-day outlook from Open-Meteo. Stride refreshes it every 15 minutes.
- **Calendar** on the companion shows daily minutes. Select a day to see its workouts, or select it again to see the month.
- **Scenic routes** opens all five video collections. Search across them by title or resume your last video.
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

- Activity includes Stride workouts and Peloton history imported through the companion.
- Minutes come from the dashboard timer. Just Run alone did not supply a passive feed. Verify distance at Finish.

### Live workout readings (experimental)

On PLTN-TTR01 with Workout Services 1041598, **Start walk** and **Start run**
request live metrics when the tile says **Timer + live metrics**. Start while
stopped with no Peloton workout open. This resets Peloton’s metrics timer.
Choose **Timer only** to skip the request. Auto record, restoring a timer,
resuming and marking a lap never trigger a new request. Workout details
still offers a manual retry.
**Data sources** opens the optional reader and relay controls. Closing the panel
leaves any active source running, indicated by a dot. Key announcements remain
visible outside the panel when the reader is enabled and sharing is off.

The app waits for a quiet connection and declines if already connected.
Only fresh direct speed contributes to current pace. Distance still depends
on Peloton’s counter. Check it at Finish.

**End live metrics**, Pause, Finish or leaving the activity releases the
request. No automatic restart occurs. If another tracker appears or ownership
is unclear, Stride drops its binding without ending someone else’s tracking.
An unconfirmed release means Peloton may still be collecting. The standalone
path is experimental. It cannot establish belt or safety key status.

On a supported Tread, Stride also listens passively for Workout Services updates. During a
Stride walk or run, **Data sources → Listen to relay** in workout details also checks
Peloton’s existing System Plugin feed. Both depend on Peloton publishing
metrics. Neither starts tracking or a Peloton workout.

Direct readings take priority. A relay message must contain both current
fields together. Relay numbers have unverified units and are display only.
Stride omits each ambiguous startup zero independently. A missing field
cannot contribute to distance or peaks.
Stride clears them after five seconds without a fresh pair, on disconnect,
or on an invalid metrics update. The relay disconnects on pause, Finish,
screen off, loss of window focus or leaving workout details. Returning to
the screen requires a fresh tap to listen. **Safety key status is unknown** on both feeds.
Only synthetic tests have shown paired readings on this build.

#### Auto record and floating stats

**Settings → Profile → Hands-free recording** is off by default. Enable it
on the Tread or in the companion under **Settings → Recording**. Choose the
person first. The switch syncs to paired Treads running 2027.01.01.5 or later
and applies to future recordings. The tablet detects movement, so you can
close the browser after sync. Keep Stride open and select Walk
or Run. The tile shows **Hands-free · No feed** if no fresh speed and incline
pair is available. Stride only listens to readings already published by
Peloton. It cannot detect a workout without an advancing distance counter.
You can still use the regular Start button while idle.

With hands-free recording enabled, detection continues while another app is
in front. It waits during profile selection, settings, dashboard sharing and
standby. Check the selected person before leaving the dashboard. After at
least one second of measured activity, Stride uses the first measured interval
as the start time. Repeated zero-speed readings with stable distance and two
minutes without progress save the measured workout to history. If Android
suspends the dashboard, saving may wait until you return. Without a measured
stop, or if a nearby Peloton import exists, Stride opens review instead.
Tap **Finish** to review or discard early. This mode never requests live
tracking or controls the machine.

On the Tread, **Auto record** on the Start tile listens for one workout
under the selected profile. Stride counts time between fresh positive
speed readings with incline and an advancing distance counter. Rounded
counters can make time advance in steps. Gaps, missing fields and resets
break the interval. Two minutes without progress pauses the session until
you choose **Resume timer**. While waiting for the first interval, choose
**Use manual timer** to start timing from now.

**Finish** pauses automatic recording for review. You decide what to save.
An empty session can be discarded. Heart rate stays visible, but the band
average includes waiting time, so Stride omits it from automatic entries.
After a restart, automatic sessions reopen paused for review with the last
saved time and any checkpointed distance and peaks. Check the totals before
saving because readings may have been missed.

In Free Walk or Free Run, **Show Stride stats** puts a readout over
Stride videos and inside the existing return button in other apps.
**Hide Stride stats** removes only that readout. Peloton controls its own
speed and incline bar. The Stride readout uses
direct readings only. After five seconds without an update, the readout
falls back to the timer or a waiting message. Pausing or finishing turns it
off. This feature does not grant overlay permission or start a service
on Peloton's behalf.

![Auto record in Free Walk with simulated readings](docs/screenshots/auto-record.png)

**Settings → Tablet → Last relay check** summarizes the previous relay
connection after it closes. It counts messages, readable metric updates,
usable pairs and connection changes without retaining readings. Starting
another check or restarting Stride clears the report.

**Settings → Tablet → Last time away from Stride** summarizes the direct
listener during the most recent background interval. Counts include messages
received without a Stride timer. They exclude values and app identities.
The report resets when the activity restarts. An empty interval does not
establish that the Tread was stationary.

Both reports count Tread messages containing either of two possible
safety-key field names. Stride never interprets or saves the values.
The counts cannot establish whether the key is attached.

#### Check direct delivery without reading the screen

With the updated debug build and an existing Android connection,
`python3 -B bin/just_run_status.py --direct` reads aggregate counts from
Stride's already-running return button service. It needs neither the
accessibility reader nor a timer. It does not open an app, activate a
listener, or connect to the controller. A missing report is inconclusive.

The check reports counts already present when sampling begins, then
compares three five-second intervals on one direct listener. This keeps an
early message visible without counting it as a new update. Current debug
builds count ambiguous speed and incline zeros separately. For each field,
an unknown source with zero current and zero target can be either an
initial value or a stationary observation. Stride withholds that field.
Older debug reports may lack these counts.

The current values come from `targetSpeed.current` and
`targetIncline.current` inside `metrics_tread_map`. They are already scaled.
The source label describes changes to the requested setting. Checking
the label alone cannot establish when the current value was measured.
The Android test `changingCurrentFieldsThroughAndroidCallback` compares
synthetic changing values against the preview and recorder, including
records where current and requested values differ. A stationary hardware
check confirmed delivery of both fields with ambiguous zeros. During a
supervised Just Run check,
a temporary helper with metrics tracking active received changing speed
and a steady nonzero incline. Separate stationary tests confirmed that
Stride could request metrics and receive both current fields on repeated
connections without Just Run. Changing incline and distance accuracy
remain unverified.

The check uses a single listener throughout the comparison.
It discards comparisons across reconnects. A pair means that both current
fields survived validation in the same callback. A counter means that
the pair also carried distance. Neither proves that the sensor changed.
Only counts leave the check, with no metric values or key state.

[AfferFree's equipment notes](https://github.com/doudar/AfferFree/blob/main/docs/EQUIPMENT.md)
describe exclusive access to the live connection. Stride leaves that
connection with Peloton. Seeing a compatible USB device in Android
does not give Stride a copy of its measurements.

#### Built-in Prism decoder (experimental)

Stride can decode a complete original Prism status frame locally without
a separate app. No live source of these frames has been confirmed. The
existing Workout Services listener checks for optional `packetData` bytes
and a `packetTime` long in a Tread map. This input format is a test
assumption, not a documented Workout Services feature. The firmware
callback that carries raw data is restricted. Stride does not call it,
open USB or change Peloton services.

In manual workout details, the **Prism** label requires consecutive valid
frames with advancing timestamps within 500 ms. Only the current speed
and grade are displayed. Units are provisional. No packet, key state or
target is saved. Ordinary processed metrics still work independently.

To try the built-in decoder on the public synthetic example, run
`bin/simulate-tread --prism < tread.bin`. Add `--html` before `--prism`
for a visual replay. The simulator spaces frames 100 ms apart and leaves
key state unknown. It accepts only complete, checksummed 256-byte frames
with the example unit code.

#### Optional AfferFree readings

During a manual walk or run on the supported Tread, tap **Data sources → Read AfferFree**
in workout details. Stride checks for an already running
[AfferFree USB service](https://github.com/doudar/AfferFree/blob/c1a44475b7da1d7d71a008ea595074c30102c9e0/docs/CLIENT.md).
AfferFree requires exclusive access to the controller. Leave Peloton’s
connection intact. If Peloton owns the port, expect no AfferFree readings.
Stride never starts the provider or opens USB.

AfferFree groups reads and controls under one Android permission. Stride
compiles only the snapshot getter. It checks for a current Tread speed and
grade pair up to 500 ms old. Direct Workout Services readings take priority,
then built-in Prism, then AfferFree, then the Peloton relay. AfferFree values are display only.
They never affect distance, peaks, auto recording or key status. Pause,
leaving details, losing focus or sharing the dashboard disconnects the reader.
Tap **Disconnect AfferFree** to end it manually. Only simulated readings
have been verified. Physical units remain unconfirmed.

### Offline Tread simulator

With JDK 17 or newer, run `bin/simulate-tread --html > replay.html` and open
`replay.html` locally. Scrub through a synthetic workout with speed, incline,
distance, pauses and signal loss. The simulated key label is independent of
the recorder. No tablet or account is needed. For JSON output, run
`bin/simulate-tread - < bin/tread-demo.txt` with [sample events](bin/tread-demo.txt). Live Sensor Diagnostics checks are retired.
Replace the first `begin` event with `auto` to test distance-based recording.

The [Prism replay test](bin/test_prism_replay.py) checks the layout of
[AfferFree’s synthetic example](https://github.com/doudar/AfferFree/blob/c1a44475b7da1d7d71a008ea595074c30102c9e0/examples/tread.bin)
with locally generated data. It keeps current speed and incline separate
from targets and uses the key field solely for a simulator label. It has
no USB connection and cannot verify a physical Tread’s readings.

The [offline callback check](bin/test_prism_callback.py) compares the
current pair, requested pair and raw key code in a simulated Android
callback with the status packet it contains. It rejects mismatches and
repeated or decreasing packet times. The same check passed on all three
[public idle examples](https://github.com/doudar/grupetto/tree/c055321428d7095622c9e9e678214ab940b282ba/app/src/test/resources/tread).
They show two representations of one source. They cannot establish physical
key position or whether Peloton allows Stride to subscribe. The local tests
generate data without downloading or retaining captures.

### Optional Just Run display reader

This experimental feature is off by default. Android event registration was verified on the Tread. Only simulated screens and announcements have verified the reader’s output. **Settings → Tablet → Android accessibility settings** opens Android's access controls for **Stride Just Run reader**. Accessibility access lets an app read screen content. Stride limits this feature to Peloton's Just Run screen on the supported Tread.

**Settings → Tablet → Just Run reader** shows the display and announcement events Android registered when the reader connected. Stride checks once for an older registration and can refresh its own event subscription. These indicators cannot confirm that Peloton is sending numbers or safety key notices.

With access enabled, **Data sources → Read Just Run** in workout details opts in for the current timer. The reader waits for Peloton's Just Run screen to open. Stride never opens or starts a Peloton workout. On return, **Data sources** in workout details and **Settings → Tablet → Just Run reader** can show a snapshot for up to a minute. The reader needs two clearly labeled values from the same screen. If speed or incline is missing, the other can appear with distance.

When Android provides the number and its description on the same field, Stride checks that any repeated numbers and units agree. **Settings → Tablet → Just Run reader** counts scans, readable screens, screens mentioning both labels and screens with both values. Counts reset when reading stops. Repeated scans can see the same values, so the count does not establish that the numbers are updating.

The Tread display formatter shows requested incline. Speed can also be a target, even when the screen reader calls it “current.” Stride excludes these display values from workout totals. Never use them to determine belt motion or safety-key status.

If Peloton announces safety key removal or reattachment, the reader can show the last notice and its age for up to a minute. Peloton may skip announcements. **Current key status remains unknown.** The reader ignores spoken speed and incline targets.

**Stop reading**, pausing the timer, or opening Finish clears both the display and the notice and ends the opt-in. Resuming requires another opt-in. Stride hides these observations during dashboard sharing and excludes them from workout history and sync. Android accessibility settings let you revoke access completely.

#### Checking delivery without reading the screen (#1, #2)

With an authorized Android connection and the debug build, `python3 -B bin/just_run_status.py`
queries only Stride's already-running reader. It doesn't start a listener or a workout.
The flags describe the registration Android returned at connection. While reading
is off there are no counts. An unavailable report is inconclusive.

The optional `--observe` flag compares three five-second intervals only if
the reader is already opted in. It ignores counts that predate the first read,
discards comparisons on opt-out or a detected reset and does not run in the
background. It cannot detect every restart between reads.

`bin/tread-probe --watch 30` waits up to 30 seconds for Stride's connection
to Workout Services. Use `bin/tread-probe --watch-both 30` to also check an
already opted-in Just Run reader. Either a connection or a workout window
reported by that reader can start the three observation intervals. Neither
flag activates a listener or captures the screen. Display matches can be
requested settings even when no measured values arrive.

During an opt-in the report separates display matches from direct Workout Services
messages. These counts cover the same opt-in period, not necessarily the same
instant. `directPairs` counts usable current speed and incline in one message.
`speedDiffers` and `inclineDiffers` count those pairs where the corresponding
current and requested fields differ. A repeated message can contain old sensor
data. `keyFields` checks field names only. The report contains no measurements,
screen text, key values or workout identifiers. Ending the opt-in clears it.
- Workouts are kept on the tablet, and on the companion if you connect one. Removing the app deletes the tablet's copy.

### Heart rate bands

The app reads the standard Bluetooth heart rate signal and lets you choose which band is yours. It shows the number, and saves the average and highest with each workout.

Stride checks whether Android is already connected to the selected band before scanning. If the stream goes quiet for 15 seconds, Stride clears the number and retries. Each profile remembers the band's Bluetooth address. If your band changes its address, choose **Settings → Heart rate → Use a different band** and select it again. A matching name alone cannot identify your band.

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
| YouTube, Plex | ViewTube Landscape and Plezy when installed, otherwise their websites |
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

**Automatic workout sync** is optional. The [setup guide](docs/peloton-sync.md) explains how to connect an existing Peloton account through a server-side connector. Only completed workouts in the recent history feed are imported. Live Tread telemetry is separate.

**Bring in your Peloton history manually:** on a computer, sign in at members.onepeloton.com, open your workouts and choose Download Workouts. In the companion, open **Settings > Data & Backups** and choose that file. You see what is in it before anything is saved. Dates, distances, heart rate, output, calories, class names and instructors come along, and adding a newer file later only adds what is new. No Peloton password is asked for. Do this before you cancel a membership, and keep the file.

**Your data** is one SQLite file, `data/companion.db`. Once a day the companion makes a checked copy in `data-backups` and keeps the newest 30. Set `COMPANION_BACKUPS` in `.env` to a folder on another disk. To go back to a copy:

```sh
docker compose stop companion
mkdir -p data/before-restore && mv data/companion.db* data/before-restore/
cp data-backups/companion-2026-01-31.db data/companion.db   # the day you want
docker compose up -d
```

A paired tablet adds back any workouts it still has.

Tablets talk to the companion over plain http on your home network. The tablet port answers only to a pairing code or a paired tablet. Without the companion the dashboard works the same, and it catches up when the companion is back.

### App catalog

In **Settings → Dock & Apps → App catalog**, search by name or filter to
**Available**. Pin a shortcut for this profile or open it on the tablet.
The companion shows the most recently synced app list. A shortcut does
not install software. Only enter TV codes displayed by the provider itself.

The **YouTube** dock shortcut opens **ViewTube Landscape** when installed.
Otherwise it opens YouTube Web. **All apps → YouTube Web** keeps the browser
available even with the native app installed. They use separate logins.

ViewTube Landscape is an optional, unofficial local variant. Open **You →
Sign in**, scan the QR code with your phone and review Google's consent
screen before approving. Signed-out playback, landscape Back navigation and
QR sign-in were confirmed on a Tread. Stride does not bundle the player.
The [original ViewTube v1.16.1](https://github.com/Astrionix/ViewTube/tree/v1.16.1)
forces portrait when leaving fullscreen, so Stride excludes it from launch
and resolves old pins to the same YouTube shortcut.

The tested Android 10 tablet has no Play Store, Google Play Services or TV
features. Video decoders and a Widevine service alone do not confirm playback.
[Disney+](https://help.disneyplus.com/article/disneyplus-en-il-android-mobile-devices)
and [Hulu](https://help.hulu.com/article/hulu-supported-android?language=en_US)
use Google Play for Android distribution. [HBO Max](https://help.hbomax.com/us/Answer/Detail/000002506)
requires a supported certified device and store installation.
[Prime Video](https://www.primevideo.com/help?nodeId=GQDJBTL3CFLLKPBV)
offers activation on supported players. None of these four native clients
was installed or tested for playback on this device.

### Workout charts

Tap **Charts** in Free Run or Free Walk for two minutes of speed and incline.
The graphs use the primary feed. Missing samples leave gaps. Set maximum bpm
in **Profile** on the tablet or **Recording** on the companion for optional
zones. Time in zones counts only observed intervals. Completed mile times
use the workout clock and observed distance, even if you edit the final total.
Review splits (first 32 miles) and zones at Finish and in workout history.
Only the summary syncs. Readings while away or before a restart may be missing.

### Connect Spotify in the companion

Open **Settings → Connected Accounts** in a trusted HTTPS browser. You can do
this away from the tablet. With Spotify Premium, Stride can show the current
track and control playback on your active Spotify device.

1. Copy the redirect URI shown under **Set up Spotify**. Register a Web API app
   in the [Spotify developer dashboard](https://developer.spotify.com/dashboard)
   and add that exact URI under **Settings → Redirect URIs**. Check the Web API
   tier in Overview. For Personal use, the owner needs Premium and can add
   up to five other users under **User Management**. Each listener controlling
   playback needs Premium. For local testing use an explicit loopback IP with
   a port. Spotify does not accept localhost.
2. Paste the public Client ID in Stride and choose **Connect Spotify**.
   Approve access on Spotify. Never enter a client secret in Stride.
3. Start playback in Spotify on the desired device. Use **Refresh** to check
   what is playing. The controls act on whichever Spotify device is active.

The browser remembers the public Client ID. By default, authorization uses PKCE and keeps
tokens in this tab’s session storage, outside profile sync and backups.
Anyone using that tab can use the controls, even after switching profiles.
Disconnect before sharing, and use [Spotify apps](https://www.spotify.com/account/apps/)
to revoke the grant. This connection does not sign in the tablet’s web player.
Netflix’s Android mobile app still requires sign-in on the tablet.

### Show Now Playing on the tablet

Select a profile in the companion and open **Settings → Connected Accounts**.
With Spotify connected, choose the paired tablet and **Add widget and share**.
If the widget is already in your layout, choose **Share with tablet**. You can
also add, remove or reorder **Spotify Now Playing** in **Settings → Widgets**.
Keep the same profile selected on both devices and leave the companion tab open
and awake. Background browser throttling may interrupt updates.

The dashboard shows Spotify artwork and links to the current item. Previous,
play, pause and next control the active Spotify device. Audio stays on that
device. Sharing does not sign the tablet in. Anyone using that tablet profile
can control the music while sharing, so use a trusted private network.

**Stop sharing** leaves the widget in place. Sharing also ends when you change
companion profiles, disconnect Spotify, close the tab or reach two hours.
To keep sharing beyond two hours and through a reload, select **Keep sharing
past two hours and resume on refresh** before sharing. This applies only to
the chosen tablet and profile in this authorized tab. Closing the browser
stops this temporary relay. In this mode no Spotify credentials are saved on the server.
The relay keeps display fields and short-lived music commands in memory only,
expiring after 15 seconds without contact. Spotify tokens stay in the browser.
The dashboard hides the card’s content during dashboard screen sharing.

### Keep sharing with Chrome closed

On the HTTPS companion, stop temporary sharing, then select **Connected
Accounts → Share with Chrome closed → Remember on this tablet**. This moves
the refresh grant from this tab to the companion for one paired tablet and
profile. Anyone using that profile there can control the active Spotify
device. Only the matching widget requests playback updates. Use **Remove
sharing** in the same browser to delete the grant. If the browser cookie is
lost, revoke access in Spotify and forget the tablet to clear the grant
(re-pairing will be needed). Removing the profile also clears the grant.

Compose keeps the encrypted grant and its key in separate named volumes,
outside workout sync and daily backups. A host administrator with both
volumes can decrypt the grant. Protect the host and both volumes. Without
SPOTIFY_STORE and SPOTIFY_KEYS, only temporary sharing is available.

### Sign in from a phone or computer

| Dock & Apps | Companion keyboard |
| --- | --- |
| ![App icons and sign-in options](docs/screenshots/dock-apps.png) | ![Pairing the keyboard for one field](docs/screenshots/companion-keyboard.png) |

If you have [Plezy](https://github.com/edde746/plezy) installed, the **Plex**
dock tile launches that third-party player. Choose **Show QR Code** in Plezy
and approve on Plex’s site with your phone. **All apps → Plex Web** opens
the separate web player. Tablets without Plezy keep opening Plex Web from
the same dock position.

Open **Apps & sign-in** (also under **Settings → Dock & Apps**) in the private HTTPS companion and choose
**Sign in** beside a service. Check the label under its name. A website
and an installed app can have separate sessions. Other Stride profiles
on the same tablet can use a website after you sign in.

- For a **tablet app**, follow the provider's instructions. Use a device
  link only if that app offers a code. Peloton handles its own sign-in.
- For a **website**, both Stride builds need the keyboard update. With
  the Stride timer closed, open the sign-in form on the tablet. For
  Plex Web, choose email sign-in. Tap **Keyboard** on the Stride toolbar
  and tap inside an email, username or password field. You can also tap
  the field first. Scan the QR code with a phone that can open the private
  companion. Verify the companion address before typing. The scan opens
  the field directly. Alternatively, read the 10 digits on the tablet and enter
  them under **Apps & sign-in → Sign in** beside the same website in the
  companion. The code comes from Stride on the tablet. Plex TV linking
  is separate. Check the destination domain and field type before
  typing. Choose **Send to tablet**, then tap **Insert** on the tablet.
  Each field needs a new code. Submit the form on the provider's page.

To enable QR codes in a private tablet build, pass
`-PstrideKeyboardHost=companion.example.org` to Gradle with your own trusted
HTTPS companion hostname. Omit the scheme and path. Without this setting
the manual code still works. Rebuild if you move to another host. Never share
a configured APK or a scan link. The tablet creates the QR locally and the
phone clears the one-time code from the address bar before lookup.

For a code from a supported TV app, use **Connected Accounts → Have a TV
activation code?** or scan the app’s own QR. These links require a code from
the service. Stride’s QR pairs a single website field and cannot activate
an installed streaming app.

The keyboard accepts one field for up to 90 seconds. Leaving the page
or changing fields cancels it. It cannot type into another app, system
prompts, or Tread Lock. Never enter a Tread Lock code. Some providers
block embedded browsers or use unsupported fields. The keyboard cannot
override those restrictions. Use the provider's own sign-in options.

Use a trusted browser and private network. The companion encrypts the
field for the tablet before sending. The relay holds a temporary encrypted
message, destination domain, field type and pairing metadata in memory.
It keeps these out of sync, history and backups. The provider and browser
can still remember the sign-in. The keyboard has been tested with a
synthetic page and tablet bridge, without a real account.

### View the Stride dashboard over Wi-Fi

This preview needs updated builds of both the companion and Android app. It has
been tested with a simulated tablet only. Keep the companion on a trusted private
network. Its web page has no sign-in.

1. In the private HTTPS companion (or localhost), choose **Settings → Tablets →
   View dashboard** for a paired tablet. The one-time viewing code lasts 90 seconds.
2. In Stride, **Settings → Companion** accepts that 10-digit viewing code. Only
   **Share for 2 minutes** starts sharing. Never enter a Tread Lock code here.
3. **Stop sharing** on the tablet or **End view** in the browser ends the session.
   Leaving Stride, opening Settings or switching profiles also ends it.

Only the Stride dashboard and its workout details are visible. They can include
names, photos, location and heart rate. Share only with someone you trust.
The companion holds the latest encrypted image in memory, outside sync and
backups. Images update every few seconds and may lag. The viewer cannot send
taps, operate the machine or tell you whether the belt is safe.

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

To check dashboard sharing without a device, build both web bundles with
`cd web && bun run build && bun run companion`. From the repository root, run
`node bin/test_dashboard_view.cjs` with Playwright, Chromium and JDK 17+ available.
The test uses a temporary database, a loopback server and synthetic images.
It also passes a synthetic Java recorder snapshot through Finish and verifies
that saved history excludes display readings and safety key notices.

## Releases

[GitHub releases](https://github.com/timkatz/peloton-dashboard/releases) use
`vYYYY.MM.DD` in Pacific time, with `.1`, `.2` and so on for additional
releases that day. Build from the tagged source with the install instructions
above. Keep the same signing key to update an existing installation.

## License

MIT. See [LICENSE](LICENSE).

This is a personal project. It is not made or approved by Peloton, Audible, Spotify, YouTube, Netflix, Plex, WHOOP, Garmin or Apple. Their names and logos belong to them. You put it on your own machine at your own risk, and it may affect your warranty.
