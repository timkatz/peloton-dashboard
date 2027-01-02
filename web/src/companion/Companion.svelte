<script lang="ts">
  import RunSummary from "../RunSummary.svelte";
  import { music, resumeMusic, stopMusic } from "./music.svelte";
  import Calendar from "./Calendar.svelte";
  import Count from "../lib/Count.svelte";
  // Everyone's workouts, on a phone or a computer.
  import { empty, workoutKey, type Shared, type SyncWorkout } from "../../../shared/sync";
  import { buckets, cheer, COLORS, kindOf, nameOf, workoutMetrics, dayStreak, thisWeek, total, weekStreak, type Measure, type Mode, type Span } from "../lib/activity";
  import Avatar from "../lib/Avatar.svelte";
  import Icon from "../lib/Icon.svelte";
  import Sheet from "../lib/Sheet.svelte";
  import Trend from "../lib/Trend.svelte";
  import { patternById, tintById, tintStyle } from "../lib/wallpapers";
  import { untrack } from "svelte";
  import { prefs } from "../lib/store.svelte";
  import { begin, show as showPerson } from "./personal.svelte";
  import Setup from "./Setup.svelte";
  import type { All, Section } from "./types";

  let all = $state<All | null>(null);
  let trouble = $state(false);
  let who = $state(localStorage.getItem("who") ?? "");
  let show = $state<"all" | "walk" | "run" | "other">("all");
  let span = $state<Span>("days");
  let measure = $state<Measure>("minutes");
  let sheet = $state<"" | "add" | "settings">("");
  let section = $state<Section>("people");
  let start = $state<string | undefined>();
  function settings(at: Section, person?: string) { section = at; start = person; sheet = "settings"; }
  let asked = $state("");
  let count = $state(20);

  async function load() {
    try { const r = await fetch("/api/all"); if (!r.ok) throw 0; all = await r.json(); trouble = false; } catch { trouble = true; }
  }
  const post = (path: string, body: unknown) => fetch(path, { method: "POST", headers: { "content-type": "application/json" }, body: JSON.stringify(body) }).then((r) => { if (!r.ok) throw new Error(); return r.json(); });
  async function change(part: Partial<Shared>) {
    try { await post("/api/change", { ...empty(), ...part }); } catch { trouble = true; return false; }
    await load();
    return true;
  }
  function openAppsLink() {
    if (!all || !["#apps", "#accounts"].includes(location.hash)) return;
    settings(location.hash === "#accounts" ? "accounts" : "dock");
    history.replaceState(null, "", location.pathname + location.search);
  }
  void load().then(openAppsLink);
  window.addEventListener("hashchange", openAppsLink);
  begin((settings) => change({ settings }));
  // Asks only "anything new?", and fetches everything when there is.
  let rev = "";
  setInterval(async () => {
    if (document.hidden) return;
    try { const now = (await (await fetch("/api/rev")).json()).rev; if (now !== rev) { rev = now; await load(); } else if (trouble) await load(); } catch { trouble = true; }
  }, 4000);
  document.addEventListener("visibilitychange", () => { if (!document.hidden) void load(); });

  let now = $state(new Date());
  setInterval(() => (now = new Date()), 60_000);
  let today = $derived(new Date(now.getFullYear(), now.getMonth(), now.getDate(), 12));
  let person = $derived(all?.people.find((p) => p.id === who) ?? all?.people[0]);
  $effect(() => { if (all && person) { const a = $state.snapshot(all) as All, p = $state.snapshot(person); untrack(() => showPerson(a, p)); } });
  $effect(() => {
    if (all) resumeMusic(person?.id ?? "", all.tablets.map(t => t.id), prefs.widgets.includes("spotify"));
    if (music.tablet && (person?.id !== music.person || !all?.tablets.some(t => t.id === music.tablet) || !prefs.widgets.includes("spotify"))) stopMusic();
  });
  let everything = $derived((all?.workouts ?? []).filter((w) => w.person === person?.id));
  let list = $derived(show === "all" ? everything : everything.filter((w) => kindOf(w) === show));
  let calendar = $state(false);
  let month = $state(untrack(() => new Date(now.getFullYear(),now.getMonth(),1)));
  let day = $state(0);
  function shift(delta:number) {
    day = 0;
    month = new Date(month.getFullYear(),month.getMonth()+delta,1);
  }
  let monthly = $derived(list.filter(w => w.at >= +month && w.at < +new Date(month.getFullYear(),month.getMonth()+1,1)));
  let entries = $derived(!calendar ? list : !day ? monthly : monthly.filter(w => new Date(w.at).getDate() === day));
  const distance = (miles:number) => miles > 0 && miles < .01 ? "<0.01" : miles.toFixed(miles > 0 && miles < 1 ? 2 : 1);
  let others = $derived(everything.some((w) => kindOf(w) === "other"));
  let week = $derived(thisWeek(everything, today));
  let done = $derived(total(week, "minutes"));
  let goal = $derived(person?.goal ?? 150);
  let streak = $derived(person?.streak === "weeks" ? weekStreak(everything, today, goal) : dayStreak(everything, today));
  let words = $derived(cheer(everything, today, goal));
  const NAMES = { walk: "Walk", run: "Run", workout: "Workout" };
  function choose(id: string) { who = id; count = 20; asked = ""; day = 0; show = "all"; localStorage.setItem("who", id); }

  let draft = $state({ mode: "walk" as Mode, date: "", minutes: 30, miles: "" });
  function openAdd() {
    const d = new Date(); if (calendar && day) d.setFullYear(month.getFullYear(),month.getMonth(),day); d.setMinutes(d.getMinutes() - d.getTimezoneOffset());
    draft = { mode: "walk", date: d.toISOString().slice(0, 16), minutes: 30, miles: "" };
    sheet = "add";
  }
  async function saveWorkout() {
    const at = new Date(draft.date).getTime(), miles = Number(draft.miles);
    if (!person || !Number.isFinite(at) || !(draft.minutes > 0)) return;
    const w: SyncWorkout = { person: person.id, at, mode: draft.mode, minutes: Math.round(draft.minutes) };
    if (miles > 0) w.miles = miles;
    sheet = "";
    await change({ workouts: [w] });
  }
</script>

<div class="page wp-{patternById(prefs.pattern)}" style={tintStyle(tintById(prefs.tint))}></div>
<main class="glass-{prefs.glass}" class:full={!!person}>
  {#if trouble}<p class="note">Can't reach the companion right now.</p>{/if}
  {#if all?.backups.trouble}<p class="note">The daily backup is failing. The server's log says why.</p>{/if}
  {#if all}
    <nav>
      {#each all.people as p (p.id)}<button class="who" aria-pressed={p.id === person?.id} onclick={() => choose(p.id)}><Avatar person={p} size="2.85rem" />{p.name}</button>{/each}
      <button class="who" onclick={() => settings("people", "")}><span class="plus"><Icon name="plus" size="1.4rem" /></span>Add</button>
      <div class="tools">
      {#if person}
        <button class="manage-apps" onclick={() => settings("dock")}><Icon name="grid" size="1.2rem" />{music.tablet ? "Spotify sharing · Apps" : "Apps & sign-in"}</button>
      {/if}
      <button class="round gear" aria-label="Settings" onclick={() => settings("people")}><Icon name="sliders" size="1.5rem" /></button>
      </div>
    </nav>
    {#if person}
      <section class="top scene-glass">
        <button class="tile goal" onclick={() => settings("people", person!.id)}>
          <svg viewBox="-50 -50 100 100" fill="none" stroke-width="12" stroke-linecap="round" transform="rotate(-90)"><circle r="43" stroke="rgba(255,255,255,0.22)" />{#if done}<circle r="43" stroke="#78f2c6" pathLength="100" stroke-dasharray="{Math.min(100, (done / goal) * 100)} 200" />{/if}</svg>
          <span class="big"><Count value={Math.round(done)} /></span><span class="tile-state">of {goal} min this week</span>
        </button>
        <div class="tile"><span class="eyebrow flame"><Icon name="flame" size="1.1rem"/> Streak</span><span class="big"><Count value={streak} /></span><span class="tile-state">{person.streak === "weeks" ? (streak === 1 ? "week at goal" : "weeks at goal") : streak === 1 ? "day streak" : "days in a row"}</span></div>
        <div class="tile"><span class="eyebrow">Distance</span><span class="big"><Count value={distance(total(week, "miles"))} /></span><span class="tile-state">miles this week</span></div>
        <div class="tile words"><span class="eyebrow">This week</span><b>{words.title}</b><span class="tile-state">{words.text}</span></div>
      </section>
      <div class="lower">
      <section class="panel graph">
        <header><h2>Activity</h2><div class="switch">
          <button aria-pressed={!calendar} onclick={() => calendar = false}>Trends</button>
          <button aria-pressed={calendar} onclick={() => calendar = true}>Calendar</button>
        </div></header>
        <div class="segs">
        <div class="seg">{#each [["all", "All"], ["walk", "Walks"], ["run", "Runs"], ...(others ? [["other", "Other"]] as const : [])] as const as [id, name] (id)}<button aria-pressed={show === id} onclick={() => (show = id)}>{name}</button>{/each}</div>
        {#if !calendar}
        <div class="seg">{#each [["minutes", "Time"], ["miles", "Distance"], ["bpm", "Heart"]] as const as [id, name] (id)}<button aria-pressed={measure === id} onclick={() => (measure = id)}>{name}</button>{/each}</div>
        <div class="seg">{#each [["days", "4 wk"], ["weeks", "12 wk"], ["months", "Year"], ["years", "All"]] as const as [id, name] (id)}<button aria-pressed={span === id} onclick={() => (span = id)}>{name}</button>{/each}</div>
        {/if}
        </div>
        {#if calendar}
          <Calendar {month} {shift} bind:day list={monthly} />
        {:else}
        <div class="legend"><span><i style="background: {COLORS.walk}"></i>Walks</span><span><i style="background: {COLORS.run}"></i>Runs</span>{#if others}<span><i style="background: {COLORS.other}"></i>Other</span>{/if}<em>{measure === "bpm" ? "Average BPM" : measure === "miles" ? "Miles" : "Minutes"} per {span.slice(0, -1)}</em></div>
        <div class="plot"><Trend fill data={buckets(list, today, span, measure)} {span} {measure} goal={span === "weeks" && measure === "minutes" && show === "all" ? goal : undefined} />{#if !list.length}<p class="none">{everything.length ? "No workouts match this filter." : "Your graph starts with your first workout."}</p>{/if}</div>
        {/if}
      </section>
      <section class="panel log">
        <header><h2>{calendar ? new Date(month.getFullYear(),month.getMonth(),day || 1).toLocaleDateString("en-US",day ? {month:"short",day:"numeric"} : {month:"long"}) : "Workouts"}</h2>
          {#if calendar && day}<button class="reset" onclick={() => day = 0}>All month</button>{/if}<button class="add" onclick={openAdd}>Add</button></header>
        <div class="rows">
        {#each entries.slice(-count).reverse() as w (w.at)}
          <div class="workout">
            <i style="background: {COLORS[kindOf(w)]}"></i>
            <div><b title={nameOf(w)}>{nameOf(w)}</b>{#if workoutMetrics(w)}<span>{workoutMetrics(w)}</span>{/if}<span>{w.more?.from === "hands-free" ? "Hands-free · " : ""}{new Date(w.at).toLocaleDateString(undefined, new Date(w.at).getFullYear() === now.getFullYear() ? { weekday: "short", month: "short", day: "numeric" } : { month: "short", day: "numeric", year: "numeric" })}</span></div>
            <div class="nums"><b>{w.minutes} min</b><span>{[w.miles && `${distance(w.miles)} mi`, w.bpm && `${w.bpm} BPM`].filter(Boolean).join(" · ")}</span></div>
            <button aria-label="{asked === workoutKey(w) ? 'Confirm delete' : 'Delete'} {nameOf(w)}" onblur={() => asked = ""} class:sure={asked === workoutKey(w)} onclick={() => { if (asked === workoutKey(w)) void change({ removed: [workoutKey(w)] }); else asked = workoutKey(w); }}>{#if asked === workoutKey(w)}Sure?{:else}<svg width="19" height="19" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round"><path d="M3 6h18M9 6V3h6v3M5 6l1 15h12l1-15M10 10v7m4-7v7"/></svg>{/if}</button>
          </div>
          <RunSummary more={w.more} />
        {:else}<p class="note">No workouts here yet.</p>{/each}
        {#if entries.length > count}<button class="more" onclick={() => (count += 50)}>Show more</button>{/if}
        </div>
      </section>
      </div>
    {:else}
      <section class="panel hello"><h2>Connect your Peloton</h2><p>Get a code here, then on the Peloton open Settings, Companion.</p><button class="add" onclick={() => settings("tablets")}>Connect a tablet</button></section>
    {/if}
  {/if}
</main>

{#if sheet}
  <div class="over">
    {#if sheet === "add"}
      <Sheet title="Add a workout" close="Cancel" onclose={() => (sheet = "")}>
        <div class="segments">{#each ["walk", "run", "workout"] as const as m (m)}<button aria-pressed={draft.mode === m} onclick={() => (draft.mode = m)}>{NAMES[m]}</button>{/each}</div>
        <label><span>Started</span><input type="datetime-local" bind:value={draft.date} /></label>
        <label><span>Minutes</span><input type="number" inputmode="numeric" min="1" bind:value={draft.minutes} /></label>
        <label><span>Miles (optional)</span><input type="number" inputmode="decimal" step="0.01" min="0" bind:value={draft.miles} /></label>
        <button class="save" onclick={saveWorkout}>Save</button>
      </Sheet>
    {:else if all}
      <Setup {all} bind:section {start} {change} {post} reload={load} onclose={() => (sheet = "")} person={person?.id} onperson={choose} />
    {/if}
  </div>
{/if}

<style>
  :global(html), :global(body), :global(#app) { height: auto !important; min-height: 100%; overflow: visible !important; }
  :global(html) { font-size:clamp(15px,1.05vw,18px) }
  :global(body) { background: #10241a; }
  .page { position: fixed; inset: 0; }
  .page::after { content: ""; position: absolute; inset: 0; background: linear-gradient(#080d2180, #080d2129 70%); }
  main { position: relative; box-sizing: border-box; max-width: 62rem; margin: 0 auto; padding: calc(1.2rem + env(safe-area-inset-top)) 1rem calc(2rem + env(safe-area-inset-bottom)); display: flex; flex-direction: column; gap: 1rem; color: #fff; }
  nav { display: flex; align-items: flex-start; gap: 1.1rem; overflow-x: auto; scrollbar-width: none; padding: 0.4rem; }
  .who { padding: 0; background: none; display: flex; flex-direction: column; align-items: center; gap: 0.4rem; font-size: 0.875rem; font-weight: 600; color: var(--ink-2); }
  .who[aria-pressed="true"] { color: #fff; }
  .who[aria-pressed="true"] :global(.avatar) { outline: 2.5px solid #fff; outline-offset: 2.5px; }
  .plus { width: 2.85rem; height: 2.85rem; display: grid; place-items: center; border-radius: 50%; background: var(--glass-raised); }
  .manage-apps { margin-left:auto; padding:0 1.1rem; height:3rem; display:flex; align-items:center; gap:.55rem; white-space:nowrap; border-radius:2rem; font-weight:600; background:#ffffff24; }
  .tools {display:flex;gap:.75rem;margin-left:auto;align-items:center}
  .gear { flex-shrink:0; }
  @media (max-width:600px) { .manage-apps { padding:0 .8rem; font-size:.9rem; } }
  .top { display: grid; grid-template-columns: repeat(2, 1fr); gap: 0.8rem; }
  .top .tile { --surface-tint:#081d2b60; min-height: 8rem; gap: 0.2rem; }
  .top .tile-state { color: #fffffff0; }
  .who, .add { transition: transform var(--press); }
  .who:active, .add:active { transform: scale(0.95); }
  .goal { grid-row: span 2; }
  .goal svg { width: 6.5rem; margin-bottom: 0.7rem; }
  .words { grid-column: span 2; min-height: 5rem !important; }
  .words b { font-size: 1.125rem; }
  .big { font-family: var(--font-rounded); font-size: 2.6rem; line-height: 1.1; font-weight: 600; }
  .panel { padding: 1.1rem; border-radius: var(--radius-tile); background: rgba(9, 21, 31, .79); backdrop-filter: blur(24px); -webkit-backdrop-filter: blur(24px); box-shadow: inset 0 0 0 1px var(--hairline); --material: #1e1e25; }
  .seg { margin-bottom: 0.6rem; }
  .seg button { min-height: 2.75rem; }
  .legend { display: flex; gap: 1rem; margin: 0.8rem 0 0.5rem; font-size: 0.875rem; }
  .legend span { display: flex; align-items: center; gap: 0.4rem; }
  .legend em { margin-left: auto; font-style: normal; color: var(--label-2); }
  i { width: 0.65rem; height: 0.65rem; border-radius: 50%; flex-shrink: 0; }
  header { display: flex; justify-content: space-between; align-items: center; }
  h2 { margin: 0; font-size: 1.25rem; }
  .add { min-height: 2.75rem; padding: 0 1.1rem; border-radius: 999px; background: var(--accent); font-weight: 600; }
  .workout { display: flex; align-items: center; gap:.65rem; padding:.85rem 0; line-height:1.35; border-bottom: 0.5px solid var(--hairline); }
  .workout div { flex: 1; display: flex; flex-direction: column; gap: 0.15rem; }
  .workout > div { min-width: 0; }
  .workout > div:first-of-type { flex: 1.4; overflow-wrap:anywhere; }
  .workout .nums span { white-space: nowrap; }
  .workout .nums { flex: 0 0 auto; text-align:right; }
  .workout b { line-height:1.28; }
  .workout span { font-size: 0.875rem; color: var(--label-2); }
  .workout button { min-width: 2.55rem; min-height: 2.75rem; padding: 0; background: none; text-align:center; font-size:.86rem; color: var(--label-2); }
  .workout .sure { color: #ff6961; font-weight: 600; }
  .more { display: block; width: 100%; min-height: 2.75rem; line-height: 2.75rem; background: none; text-align: center; font-size: 0.9375rem; color: #5eb0ff; text-decoration: none; }
  .note, .help { margin: 0; padding: 0.8rem 0; color: var(--label-2); line-height: 1.45; }
  .hello { text-align: center; padding: 3rem 1.5rem; }
  .over { position: fixed; inset: 0; z-index: 10; color: #fff; }
  label { display: flex; align-items: center; justify-content: space-between; gap: 1rem; font-weight: 500; }
  label input { box-sizing: border-box; width: 56%; height: 2.9rem !important; padding: 0 0.85rem; border: 0; border-radius: var(--r-control); background: var(--fill); color: #fff; color-scheme: dark; font: inherit; font-size: 1rem; }
  .save { min-height: 3.1rem; border-radius: 0.9rem; background: var(--accent); font-size: 1.0625rem; font-weight: 600; }
  .segs { display: contents; }
  .lower { display: flex; flex-direction: column; gap: 1rem; }
  .plot { position: relative; height: 250px; }
  .none { position: absolute; inset: 0 0 1.6rem 3rem; margin: 0; display: grid; place-items: center; text-align: center; color: var(--label-2); }
  @media (min-width: 760px) { .top { grid-template-columns: repeat(4, 1fr); } .goal { grid-row: auto; } .goal svg { width: 5rem; margin-bottom: 0.4rem; } .words { grid-column: auto; } }
  /* A computer: everything on one screen. Only the list of workouts scrolls, inside its own panel. */
  @media (min-width: 760px) {
    .segs { display: grid; grid-template-columns: 1.18fr 1.05fr 1fr; gap: 0.7rem; }
    .seg { margin: 0; }
  }
  @media (min-width: 1080px) and (min-height: 660px) {
    main.full { height: 100dvh; max-width: 99rem; padding: 1rem 1.5rem 1.25rem; gap: 0.9rem; overflow: hidden; }
    nav { flex-shrink: 0; margin: -0.8rem -1rem; padding: 1rem 1.2rem; }
    .full nav .who { flex-direction: row; gap: 0.7rem; align-items: center; font-size: 1rem; }
    nav { align-items: center; }
    .top { flex-shrink: 0; }
    .top .tile { min-height: 0; height: clamp(5.4rem, 17dvh, 9rem); padding: 0.6rem 1rem; }
    .words { min-height: 0 !important; }
    .goal { display: grid; grid-template-columns: auto auto; justify-content: center; align-content: center; column-gap: 1.1rem; row-gap: 0; text-align: left; }
    .goal svg { grid-row: span 2; width: auto; height: clamp(3.6rem, 11dvh, 6rem); margin: 0 0.4rem 0 0; aspect-ratio: 1; }
    .goal .big { align-self: end; }
    .goal .tile-state { align-self: start; }
    .big { font-size: clamp(1.9rem, 5dvh, 2.8rem); }
    .lower { flex: 1; min-height: 0; display: grid; grid-template-columns: minmax(0, 1.4fr) minmax(25rem, 1fr); }
    .graph, .log { min-height: 0; display: flex; flex-direction: column; }
    .seg button { min-height: max(2.2rem, 36px); padding: 0 0.1rem; font-size: 0.875rem; }
    .plot { flex: 1; min-height: 0; height: auto; }
    .rows { flex: 1; min-height: 0; overflow-y: auto; scrollbar-width: thin; scrollbar-color: rgba(255, 255, 255, 0.25) transparent; margin-top: 0.4rem; padding-right: 0.4rem; }
    .graph {overflow-y:auto}
  }
  header {min-height:2.8rem;margin-bottom:.7rem}
  .switch {display:flex;gap:.2rem;padding:.22rem;background:#ffffff12;border-radius:2rem}
  .switch button,.reset {border-radius:2rem;background:none;font-weight:600;font-size:.9rem;padding:.62rem 1rem}
  .switch button[aria-pressed=true],.add {background:#b5f6df;color:#0a332a}
  .eyebrow {font-size:.87rem;color:#acffe5;display:flex;align-items:center;gap:.35rem;font-weight:600}
  .flame {color:#ffd199}
  .words b {font-size:1.45rem;letter-spacing:-.03em}
  .tile .tile-state {font-size:.9rem}
  .workout span {color:#ffffffbb}
  .workout button:hover,.workout button:focus {color:#ffafa9}
  .rows {overflow-wrap:anywhere}
  @media(max-width:600px) {
    nav {flex-wrap:wrap;align-items:center;gap:.8rem}
    .who {min-width:3.25rem}
    .tools {width:100%}
    .manage-apps {margin-left:0;flex:1;justify-content:center}
    .gear {margin-left:auto}
    .workout {gap:.45rem}
    .workout span {font-size:.78rem}
    .workout .nums {max-width:6rem}
    .workout .nums span {white-space:normal}
    .legend {gap:.55rem;flex-wrap:wrap}
    .panel {padding:.85rem}
    .switch button {padding:.6rem .74rem}
  }
  @media(min-width:1080px) and (max-width:1300px) {
    .segs {gap:.3rem}
    .seg button {font-size:.78rem}
  }
</style>
