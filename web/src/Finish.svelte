<script lang="ts">
  import RunSummary from "./RunSummary.svelte";
  import { trend } from "./lib/store.svelte";
  import { summary } from "./lib/run";
  // After a workout: check the numbers, then keep it or throw it away.
  import { duration } from "./lib/activity";
  import Icon from "./lib/Icon.svelte";
  import Sheet from "./lib/Sheet.svelte";
  import { clock } from "./lib/clock.svelte";
  import { elapsed, endSession, session, ui } from "./lib/store.svelte";
  import { native, readings, type Heart } from "./lib/native";
  let { pulse }: { pulse: Heart } = $props();
  // Dismiss the display reader even if the user later goes back from Finish.
  native.readJustRun(false);
  native.listenToPlugin?.(false);
  let minutes = $state(Math.max(1, Math.round(elapsed(clock.now) / 60)));
  const stats = readings();
  const laps = session.laps.map((at, i) => at - (session.laps[i - 1] ?? 0));
  const lapStats = laps.length ? { lap_count: laps.length, best_lap_seconds: Math.min(...laps) } : undefined;
  const more = stats.peak_mph != null && stats.peak_grade != null
    ? { peak_mph: stats.peak_mph, peak_grade: stats.peak_grade, tread_miles: stats.miles ?? 0, partial: Number(stats.partial ?? false) }
    : undefined;
  let miles = $state(Math.round((stats.miles ?? 0) * 100) / 100);
  let bpm = $state(0), peak = $state(0);
  // The band's average so far, held still while this is open.
  // The band average includes time spent waiting for a counter update.
  $effect(() => { if (!session.auto && !bpm && pulse.average) { bpm = pulse.average; peak = pulse.peak; } });
  const NAMES = { walk: "Walk", run: "Run", workout: "Workout" };
  const add = (n: number) => (minutes = Math.max(1, minutes + n));
  const far = (n: number) => (miles = Math.max(0, Math.round((miles + n) * 100) / 100));
</script>

<Sheet title="{NAMES[session.mode]} finished" close="Back" onclose={() => (ui.finish = false)}>
  {#if session.auto && session.saved < 1000}
    <p>Less than a second of activity recorded. Go back to resume or discard this session.</p>
    <div class="row"><button class="plain danger" onclick={() => endSession()}>Don't save</button></div>
  {:else}
  <div class="two">
    <div><span class="label">Minutes</span><b>{minutes}</b>
      <div class="keys"><button onclick={() => add(-5)}>−5</button><button aria-label="Less" onclick={() => add(-1)}><Icon name="minus" size="1.3rem" /></button><button aria-label="More" onclick={() => add(1)}><Icon name="plus" size="1.3rem" /></button><button onclick={() => add(5)}>+5</button></div></div>
    <div><span class="label">{more ? "Miles observed · verify" : "Miles, from Peloton's bar (optional)"}</span><b>{miles.toFixed(more ? 2 : 1)}</b>
      <div class="keys"><button onclick={() => far(-1)}>−1</button><button aria-label="Less" onclick={() => far(-0.1)}><Icon name="minus" size="1.3rem" /></button><button aria-label="More" onclick={() => far(0.1)}><Icon name="plus" size="1.3rem" /></button><button onclick={() => far(1)}>+1</button></div></div>
  </div>
  <RunSummary more={summary(trend)} />
  {#if more}<p>Observed peaks · {more.peak_mph.toFixed(1)} mph · {more.peak_grade.toFixed(1)}% incline{stats.partial ? " · Incomplete feed" : ""}</p>{/if}
  {#if lapStats}<p>Marked laps · {laps.map(duration).join(" · ")}</p>{/if}
  {#if bpm}<p>Average heart rate {bpm}, highest {peak}</p>{/if}
  <div class="row"><button class="plain danger" onclick={() => endSession()}>Don't save</button><button class="plain save" onclick={() => endSession({ minutes, more: lapStats ? { ...more, ...lapStats } : more, miles: miles || undefined, bpm: bpm || undefined, peak: peak || undefined })}>Save</button></div>
  {/if}
</Sheet>

<style>
  .two { display: grid; grid-template-columns: 1fr 1fr; gap: 1rem; }
  .two > div { padding: 1.1rem; border-radius: 1rem; background: rgba(120, 120, 128, 0.14); text-align: center; }
  b { display: block; font-family: var(--font-rounded); font-size: 4.5rem; line-height: 1.2; font-weight: 600; font-variant-numeric: tabular-nums; }
  .keys { display: grid; grid-template-columns: repeat(4, 1fr); gap: 0.5rem; }
  .keys button { min-height: 3.5rem; display: flex; align-items: center; justify-content: center; border-radius: 0.9rem; background: var(--fill); font-size: 1.125rem; font-weight: 600; }
  p { margin: 0; text-align: center; color: var(--label-2); }
  .row .plain { min-height: 3.5rem; font-size: 1.0625rem; }
  .row .save.save.save { background: var(--accent); }
</style>
