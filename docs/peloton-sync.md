# Automatic Peloton history for Stride

This optional integration (#17) imports completed workouts for one Stride profile.
It uses the unofficial Peloton web API through an existing trusted Python
connector. The API may change. A workout must appear in the account's
history before it can sync. [Peloton's membership guide](https://support.onepeloton.com/s/article/Peloton-Membership-What-Content-Can-I-Access-Without-A-Peloton-Membership?language=en_US)
says metrics can appear in Just Run without being saved to the profile
when there is no membership.

The exporter runs in the connector's environment and uses the existing
login session. The companion reads a private summary file
and never needs API credentials, access to the tablet or a new network port.

## Enable on a private server

1. Choose an existing Stride person. Find the matching ID locally under
   `people` in the companion's private `/api/all` response. Keep this response
   private. It includes everyone's history.
2. Use a trusted local Python connector providing `load_env()` and
   `get_session()` returning an authenticated requests session and Peloton
   user ID. The script imports and executes that module. Set `CONNECTOR`
   to its absolute path. Run the exporter in the same environment as the
   connector. Identification may sign in or refresh the connector's session.

   ```sh
   python3 -B bin/peloton_history.py "$CONNECTOR" --identify
   ```

3. Set `PELOTON_ACCOUNT_SHA256` to the printed account fingerprint in
   the exporter's private environment and the companion's local `.env`.
   Set `PELOTON_PROFILE` in `.env` to the chosen Stride ID. Set
   `PELOTON_EXPORT_DIR` in both environments to a dedicated private directory
   outside the checkout. Use the corresponding absolute path on each host
   or container. Never mount the connector's secrets directory. The writer
   needs write access and the companion needs read access to mode 0600
   files. Run the writer and reader with compatible file ownership.
4. In the connector's environment, schedule this one-shot command every
   15 minutes with the existing scheduler. Use absolute paths and avoid
   overlapping runs. It writes `completed.json` atomically.

   ```sh
   python3 -B bin/peloton_history.py "$CONNECTOR" --directory "$PELOTON_EXPORT_DIR"
   ```

5. Include the override when starting the companion. Keep any existing
   Compose profiles and other overrides. Without the override, sync is off.

   ```sh
   docker compose -f compose.yaml -f compose.peloton.yaml up -d --build
   ```

The companion checks the file on startup and every minute. Under
**Settings → Data & Backups**, check the profile and last update. A warning
means the feed is missing, invalid, incomplete, older than an hour or
configured for the wrong account or profile. Stopping the schedule and
restarting without the override disables future imports. Existing workouts
stay in Stride.

## What gets saved

The exporter checks seven days of history and waits two minutes after
completion. Summary requests that fail are retried on the next run within
that window. It keeps available distance, heart rate, output, class details
and averages including speed and grade. If a workout includes decimal
pace in minutes per mile or kilometer, the exporter can derive average
mph from that pace. Explicit speed takes priority, first as a top-level metric
and then as a speed alternative under pace. Unrecognized distance and speed
units are omitted. There is no live speed, incline or safety-key feed.
For earlier history or longer outages, use the CSV import.

The companion skips minutes already occupied or deleted for this person.
It considers both creation and start times and follows the CSV import's
ten-minute exclusion around Stride timer workouts. Two separate workouts
starting in the same minute can therefore collapse into one. Imports are
additive. They never edit existing workouts or propagate remote deletions.
Review the first import against the account history. The automatic importer
and its connection indicator have been tested with synthetic data only.

## Investigating in-progress workouts (#1, #2)

The [Home Assistant integration](https://github.com/edwork/homeassistant-peloton-sensor/blob/master/docs/api.md#performance-graph)
describes speed under `pace.alternatives` and incline as its own metric.
Its [Tread implementation used sample responses](https://github.com/edwork/homeassistant-peloton-sensor/issues/105).
A [completed Tread fixture](https://github.com/leobalter/peloton-to-garmin/blob/d2059d97ca2248eafc98970b6f1c6280d150ca72/src/UnitTests/Data/p2g_workouts/tread_run_workout.json)
contains aligned samples for those two metrics and elapsed seconds. It
doesn't establish when Peloton made them available.

`bin/peloton_progress.py` compares two in-memory workout detail and graph
pairs. It requires the same account and active, unpaused Tread workout,
an advancing elapsed time, and explicit speed and incline at the final index.
It does no polling, logging or saving. The scheduled importer still skips
active workouts. The next evidence needed is whether the sample time advances
during Just Run and how far it trails elapsed workout time. Even a positive
result would only cover workouts Peloton reports to the account. It would
not establish belt motion or safety-key state, or work with a Stride-only timer.

For a one-time check of an already active workout, use the trusted connector
and `PELOTON_ACCOUNT_SHA256` from the setup above. The connector may refresh
its login. This check runs separately from import and is never scheduled.

```sh
python3 -B bin/check_peloton_progress.py "$CONNECTOR"
```

The check looks at the latest workout only. It verifies the account, workout
identity and unpaused status before and after each graph request. It requests
up to four graphs with ten seconds between checks and prints counts only.
The check saves no workout data.

The Home Assistant maintainer [observed a delay of about a minute on a ride](https://github.com/edwork/homeassistant-peloton-sensor/issues/61#issuecomment-6306653523).
Startup timing for Just Run remains unknown. By default the first graph
request is immediate. An optional `--wait-for-first-minute` flag delays it
until 60 seconds after the reported start of an already active Tread workout.
After the delay the checker verifies the same workout again. It never waits
for a workout to begin, switches workouts or adds graph requests.

The report counts graphs with paired, timestamped readings. Each adjacent
interval has an advancing timestamp, a repeated timestamp or insufficient
data to compare. A missing graph pair breaks the comparison. A clock that
moves backward invalidates the result even across a gap. The last count
shows how often an advancing timestamp was within five seconds of wall-clock
time since workout start. Earlier pauses and clock differences can skew
that count. A failed API request ends the check without a partial result.

## Offline checks

```sh
python3 -B bin/test_peloton_history.py
bun --no-env-file test server/peloton.test.ts
```
