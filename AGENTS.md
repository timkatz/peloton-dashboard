# peloton-dashboard

Read README.md first, especially "Safety rules". They are hard limits.

- Read device settings from `.env`; never commit it, or serial numbers.
- Look before changing anything on a machine. Ask before installing,
  removing or changing settings.
- Keep machine-specific facts in docs/devices/ and code in device profiles.
- Do not run belt tests without the user standing on the side rails.

`MachineStats.java` only listens to Peloton's metrics service. That service also has calls that act on a workout. Never send them.
