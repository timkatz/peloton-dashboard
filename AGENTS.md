# peloton-dashboard

A screen for the Peloton Tread (and Bike) that works **without a Peloton
subscription**. An Android tablet app shows the walk/run; a companion web app on
asgard holds everyone's data and settings. Read README.md first — its "Safety
rules" are hard limits, repeated below.

## Safety — hard limits, never cross

- **Never control the machine.** No speed, incline, resistance, start or stop
  commands. Ever.
- **Never bypass, hide, or weaken** Tread Lock, the safety key, or the stop
  button. Reading whether the key is in or out is fine; acting on the belt is not.
- **Never ask for or log the Tread Lock code.** Don't screenshot the Tread during
  a sign-in.
- Peloton's own launcher stays the home screen. Landscape only.
- **Ask before** installing or removing an app, changing a machine setting, or
  any belt test. A belt test needs the user standing on the side rails. A past
  "yes" does not cover the next time — ask again.
- Never commit `.env` or serial numbers. This repo is **public** — no PII.

## What can and can't be read natively

From reading Peloton's app code. Not yet proven with a live workout.

- The firmware service (`affernetservice`, `ITreadInterface`) has speed, incline
  and key state, but its code checks the caller's signing certificate, so it
  should refuse our app. We have not called it.
- `workoutservices` `MetricsService` needs no permission and has speed, incline,
  distance and heart rate. It appears to send them only during a Peloton
  workout. We connected while idle and got nothing; a workout is untested.
- `systempluginui` `SystemPluginMetricsService` feeds the on-screen speed bar and
  shows no caller check. It may work without a workout, but its start calls may
  do more than read. Untested: do not call it until that is understood.
- `MachineStats.java` binds to that metrics service and only listens. That
  service also has calls that act on a workout — **never send them.**

## Tablet app (Android)

- Plain Java, appId `dev.local.workoutdash`. A WebView loads the bundled Svelte
  page from `app/src/main/assets/web`. Bridge is `window.Native`.
- Build:
  `export JAVA_HOME=/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home ANDROID_HOME=/opt/homebrew/share/android-commandlinetools; ./gradlew assembleDebug`
- adb over WiFi (Tread): `/opt/homebrew/share/android-commandlinetools/platform-tools/adb -s "$TREAD_ADB" ...` (address is in `.env`)
- The home "Start" button runs **our own** timer — it does **not** open the
  Peloton app. Keep it that way; the app should feel native.

## Companion (web app + server, on asgard)

- `server/` is a Bun server using `bun:sqlite`. Two ports: the **page** (8787 in
  the container, no sign-in) and **tablet sync** (8788, pairing-code → Bearer
  key). A Tailscale sidecar serves it at tailnet name `peloton`.
- Everyone's workouts, people, and per-person settings live here. Daily backups.
- Update a deployed copy, from its checkout on the server:
  `git pull --ff-only && docker compose --profile tailscale up -d --build`
- Keep real server names, addresses and paths out of this public repo.

## Sync (two-way, newest change wins)

- Workouts keyed `person:at`, with tombstones. People and each **setting** sync
  on their own `at` timestamp, so two devices changing different things never
  clash. A cheap `/rev` check tells a device when to pull.
- **Profile photos**: a person can upload a photo and circle-crop it
  (`web/src/lib/PhotoCrop.svelte`). On the tablet,
  `PhotoPicker.java` offers the gallery or the camera, and `PhotoProvider.java` is
  the one private file the camera writes to. New in 0.7.1; **not yet tried on a
  real Tread.** It's saved as a small data: URL on the
  person's record (`people.photo`, schema v4) and syncs like any other person
  field. `shared/sync.ts` caps it at 500 KB and only accepts jpeg/png.

## Build & test

- `cd web; bun run check` (types), `bun run build` (tablet assets),
  `bun run companion` (companion assets).
- `bun test` from the repo root (server + sync).
- `./gradlew assembleDebug` for the APK.

## Keeping notes

- Machine-specific facts go in `docs/devices/`; device code in its profile.
- There is **no CLAUDE.md** — this file is the single instructions file.

## Issues and releases

- Track every user request, bug and feature idea in a GitHub issue. Search
  existing issues first, then update or create one per distinct outcome.
  Update the issue as work progresses, linking commits, test results and
  deployment status. Leave unverified hardware work open.
- Before wrapping up a shipped change, compare the latest GitHub release
  with main and publish a tested CalVer release for any unreleased changes.
  Link the release back to its issues. Keep releases source-only unless
  explicitly asked to include a release-signed build.
- Never put private workout data, photos, addresses, serial numbers or exports
  in public issues, tests, commits or release notes.
- Use CalVer for GitHub releases. Set Android versionName to the Pacific date
  YYYY.MM.DD, then append .1, .2 and so on for later releases on that date.
  Increment versionCode on every release. Use a matching v-prefixed tag.
- Before publishing, run the web checks, both web builds, Bun tests, the
  offline TreadStats test and assembleDebug. Verify the tag points to the
  tested commit. Distinguish demo tests from real-device results. Never
  publish a debug-signed APK. Publishing does not authorize installation.

## Spotify companion integration

- Follow [Build with Agents](https://developer.spotify.com/personal/documentation/web-api/tutorials/building-with-ai).
  Default to Personal until the developer confirms the tier in Dashboard.
  Never infer it from a Client ID. Verify endpoints and schemas against the
  [Personal OpenAPI spec](https://developer.spotify.com/reference/web-api/open-api-schema-personal.yaml).
- Keep PKCE, exact HTTPS or explicit loopback redirects with a port, minimal
  scopes and tab-local authorization by default. Only explicit opt-in for
  one paired tablet/profile may move an encrypted refresh grant to the
  companion outside sync and backups. Never put client secrets or tokens in
  settings, exports, logs, tests with real accounts, or the repository.
- Explain Personal allowlists and Premium requirements. Honor Retry-After,
  never auto-retry QUOTA_EXCEEDED, and never replay playback commands.
  Attribute and link Spotify metadata, retain it only as needed, and never
  send Spotify content to AI or machine learning systems.
