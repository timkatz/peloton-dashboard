<script lang="ts">
  // Everything recorded so far: how the week is going, the trend, and each workout.
  import { buckets, dayStreak, thisWeek, total, weekStreak, type Measure, type Span } from "./lib/activity";
  import { clock } from "./lib/clock.svelte";
  import { history, prefs, removeWorkout, ui } from "./lib/store.svelte";
  import Sheet from "./lib/Sheet.svelte";
  import Trend from "./lib/Trend.svelte";

  let show = $state<"all" | "walk" | "run">("all");
  let span = $state<Span>("days");
  let measure = $state<Measure>("minutes");
  let asked = $state(0);
  let today = $derived(new Date(clock.now.getFullYear(), clock.now.getMonth(), clock.now.getDate(), 12));
  let list = $derived(show === "all" ? history.list : history.list.filter((w) => (w.mode === "run") === (show === "run")));
  let data = $derived(buckets(list, today, span, measure));
  let week = $derived(thisWeek(list, today));
  let streak = $derived(prefs.streak === "days" ? dayStreak(list, today) : weekStreak(list, today, prefs.goal));
  const NAMES = { walk: "Walk", run: "Run", workout: "Workout" };
</script>

<Sheet title="Activity" wide onclose={() => (ui.activity = false)}>
  <div class="scroll">
    <div class="filters">
      <div class="segments">{#each [["all", "All"], ["walk", "Walks"], ["run", "Runs"]] as const as [id, name] (id)}<button aria-pressed={show === id} onclick={() => (show = id)}>{name}</button>{/each}</div>
      <div class="segments">{#each [["days", "4 weeks"], ["weeks", "12 weeks"], ["months", "Year"]] as const as [id, name] (id)}<button aria-pressed={span === id} onclick={() => (span = id)}>{name}</button>{/each}</div>
      <div class="segments">{#each [["minutes", "Time"], ["miles", "Distance"], ["bpm", "Heart rate"]] as const as [id, name] (id)}<button aria-pressed={measure === id} onclick={() => (measure = id)}>{name}</button>{/each}</div>
    </div>
    <div class="stats">
      <div><span>This week</span><b>{total(week, "minutes")}<small>min</small></b></div>
      <div><span>Distance this week</span><b>{total(week, "miles").toFixed(1)}<small>mi</small></b></div>
      <div><span>Streak</span><b>{streak}<small>{prefs.streak === "days" ? (streak === 1 ? "day" : "days") : streak === 1 ? "week" : "weeks"}</small></b></div>
      <div><span>All workouts</span><b>{list.length}</b></div>
    </div>
    <div class="panel">
      <div class="legend"><span><i style="background: #0a84ff"></i>Walks</span><span><i style="background: #e8710a"></i>Runs</span><em>{measure === "bpm" ? "Average beats per minute" : measure === "miles" ? "Miles" : "Minutes"} per {span.slice(0, -1)}</em></div>
      {#if list.length}<Trend {data} {span} {measure} goal={span === "weeks" && measure === "minutes" && show === "all" ? prefs.goal : undefined} />
      {:else}<p>Nothing here yet. Tap Start on the home screen, and Finish when you are done.</p>{/if}
    </div>
    {#if list.length}
      <div class="group"><span class="label">Workouts</span>
        <div class="section">
          {#each list.slice(-60).reverse() as w (w.at)}
            <div class="item">
              <span class="what"><i style="background: {w.mode === 'run' ? '#e8710a' : '#0a84ff'}"></i>{NAMES[w.mode]}</span>
              <span>{new Date(w.at).toLocaleDateString(undefined, { weekday: "short", month: "short", day: "numeric" })}</span>
              <span>{w.minutes} min</span><span>{w.miles ? `${w.miles.toFixed(1)} mi` : "–"}</span><span>{w.bpm ? `${w.bpm} BPM` : "–"}</span>
              <button class:sure={asked === w.at} onclick={() => { if (asked === w.at) removeWorkout(w.at); else asked = w.at; }}>{asked === w.at ? "Tap to delete" : "Delete"}</button>
            </div>
          {/each}
        </div>
      </div>
    {/if}
  </div>
</Sheet>

<style>
  .scroll { flex: 1; min-height: 0; overflow-y: auto; scrollbar-width: none; display: flex; flex-direction: column; gap: 1rem; }
  .scroll > * { flex-shrink: 0; }
  .filters { display: grid; grid-template-columns: repeat(3, 1fr); gap: 0.9rem; }
  .stats { display: grid; grid-template-columns: repeat(4, 1fr); gap: 0.9rem; }
  .stats div, .panel { padding: 0.8rem 1.1rem; border-radius: 1rem; background: rgba(120, 120, 128, 0.14); }
  .stats span { display: block; font-size: 0.875rem; color: var(--label-2); }
  .stats b { font-size: 2rem; font-weight: 600; }
  small { margin-left: 0.3rem; font-size: 0.9375rem; font-weight: 500; color: var(--label-2); }
  .panel { background: none; box-shadow: inset 0 0 0 1px var(--hairline); }
  .legend { display: flex; gap: 1.2rem; margin-bottom: 0.4rem; font-size: 0.9375rem; }
  .legend span, .what { display: flex; align-items: center; gap: 0.5rem; }
  .legend em { margin-left: auto; font-style: normal; color: var(--label-2); }
  i { width: 0.65rem; height: 0.65rem; border-radius: 50%; }
  p { padding: 2rem; text-align: center; color: var(--label-2); }
  .section { overflow: hidden; border-radius: 1rem; background: rgba(120, 120, 128, 0.14); }
  .item { display: grid; grid-template-columns: 1fr 1.4fr 1fr 1fr 1fr 7.5rem; align-items: center; min-height: 3.25rem; padding: 0 1rem; font-variant-numeric: tabular-nums; }
  .item + .item { box-shadow: inset 0 0.5px 0 rgba(255, 255, 255, 0.12); }
  .item button { min-height: 2.75rem; background: none; text-align: right; font-size: 0.9375rem; color: var(--label-2); }
  .item .sure { color: #ff6961; font-weight: 600; }
</style>
