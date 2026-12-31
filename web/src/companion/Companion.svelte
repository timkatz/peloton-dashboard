<script lang="ts">
  // Everyone's workouts, on a phone or a computer.
  import { CHARACTERS } from "../../../shared/characters";
  import { empty, workoutKey, type Shared, type SyncPerson, type SyncWorkout } from "../../../shared/sync";
  import { buckets, cheer, dayStreak, thisWeek, total, weekStreak, type Measure, type Mode, type Span } from "../lib/activity";
  import Avatar from "../lib/Avatar.svelte";
  import Icon from "../lib/Icon.svelte";
  import Sheet from "../lib/Sheet.svelte";
  import Trend from "../lib/Trend.svelte";
  import { tintById, tintStyle } from "../lib/wallpapers";

  type All = Shared & { tablets: { id: string; name: string; seen: number }[]; address: string | null; backupTrouble: boolean };
  let all = $state<All | null>(null);
  let trouble = $state(false);
  let who = $state(localStorage.getItem("who") ?? "");
  let show = $state<"all" | "walk" | "run">("all");
  let span = $state<Span>("days");
  let measure = $state<Measure>("minutes");
  let sheet = $state<"" | "add" | "person" | "new" | "tablets">("");
  let code = $state("");
  let asked = $state("");
  let count = $state(20);

  async function load() {
    try { const r = await fetch("/api/all"); if (!r.ok) throw 0; all = await r.json(); trouble = false; } catch { trouble = true; }
  }
  const post = (path: string, body: unknown) => fetch(path, { method: "POST", headers: { "content-type": "application/json" }, body: JSON.stringify(body) }).then((r) => { if (!r.ok) throw new Error(); return r.json(); });
  async function change(part: Partial<Shared>) {
    try { await post("/api/change", { ...empty(), ...part }); } catch { trouble = true; return; }
    await load();
  }
  void load();
  setInterval(() => { if (!document.hidden) void load(); }, 20_000);
  document.addEventListener("visibilitychange", () => { if (!document.hidden) void load(); });

  let now = $state(new Date());
  setInterval(() => (now = new Date()), 60_000);
  let today = $derived(new Date(now.getFullYear(), now.getMonth(), now.getDate(), 12));
  let person = $derived(all?.people.find((p) => p.id === who) ?? all?.people[0]);
  let everything = $derived((all?.workouts ?? []).filter((w) => w.person === person?.id));
  let list = $derived(show === "all" ? everything : everything.filter((w) => (w.mode === "run") === (show === "run")));
  let week = $derived(thisWeek(everything, today));
  let done = $derived(total(week, "minutes"));
  let goal = $derived(person?.goal ?? 150);
  let streak = $derived(person?.streak === "weeks" ? weekStreak(everything, today, goal) : dayStreak(everything, today));
  let words = $derived(cheer(everything, today, goal));
  const NAMES = { walk: "Walk", run: "Run", workout: "Workout" };
  function choose(id: string) { who = id; count = 20; localStorage.setItem("who", id); }

  let draft = $state({ mode: "walk" as Mode, date: "", minutes: 30, miles: "" });
  function openAdd() {
    const d = new Date(); d.setMinutes(d.getMinutes() - d.getTimezoneOffset());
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
  let editing = $state<SyncPerson>({ id: "", name: "", goal: 150, streak: "days", at: 0 });
  function openPerson(fresh: boolean) {
    editing = fresh || !person ? { id: `p${Date.now()}`, name: "", goal: 150, streak: "days", at: 0 } : { ...$state.snapshot(person) };
    asked = "";
    sheet = fresh ? "new" : "person";
  }
  async function savePerson() {
    if (!editing.name.trim() || !(editing.goal > 0)) return;
    const p = { ...$state.snapshot(editing), name: editing.name.trim(), goal: Math.round(editing.goal), at: Date.now() };
    sheet = "";
    await change({ people: [p] });
    choose(p.id);
  }
  async function getCode() { try { code = (await post("/api/code", {})).code; } catch { trouble = true; } }
</script>

<div class="page wp-folds" style={tintStyle(tintById("forest"))}></div>
<main class="glass-standard">
  {#if trouble}<p class="note">Can't reach the companion right now.</p>{/if}
  {#if all?.backupTrouble}<p class="note">The daily backup is failing. The server's log says why.</p>{/if}
  {#if all}
    <nav>
      {#each all.people as p (p.id)}<button class="who" aria-pressed={p.id === person?.id} onclick={() => choose(p.id)}><Avatar person={p} size="3.5rem" />{p.name}</button>{/each}
      <button class="who" onclick={() => openPerson(true)}><span class="plus"><Icon name="plus" size="1.4rem" /></span>Add</button>
      <button class="round tablets" aria-label="Tablets" onclick={() => { code = ""; sheet = "tablets"; }}><Icon name="tablet" size="1.5rem" /></button>
    </nav>
    {#if person}
      <section class="top">
        <button class="tile goal" onclick={() => openPerson(false)}>
          <svg viewBox="-50 -50 100 100" fill="none" stroke-width="12" stroke-linecap="round" transform="rotate(-90)"><circle r="43" stroke="rgba(255,255,255,0.22)" />{#if done}<circle r="43" stroke="#a6ff3d" pathLength="100" stroke-dasharray="{Math.min(100, (done / goal) * 100)} 200" />{/if}</svg>
          <span class="big">{done}</span><span class="tile-state">of {goal} min this week</span>
        </button>
        <div class="tile"><span class="big">{streak}</span><span class="tile-state">{person.streak === "weeks" ? (streak === 1 ? "week at goal" : "weeks at goal") : streak === 1 ? "day streak" : "days in a row"}</span></div>
        <div class="tile"><span class="big">{total(week, "miles").toFixed(1)}</span><span class="tile-state">miles this week</span></div>
        <div class="tile words"><b>{words.title}</b><span class="tile-state">{words.text}</span></div>
      </section>
      <section class="panel">
        <div class="seg">{#each [["all", "All"], ["walk", "Walks"], ["run", "Runs"]] as const as [id, name] (id)}<button aria-pressed={show === id} onclick={() => (show = id)}>{name}</button>{/each}</div>
        <div class="seg">{#each [["minutes", "Time"], ["miles", "Distance"], ["bpm", "Heart"]] as const as [id, name] (id)}<button aria-pressed={measure === id} onclick={() => (measure = id)}>{name}</button>{/each}</div>
        <div class="seg">{#each [["days", "4 weeks"], ["weeks", "12 weeks"], ["months", "Year"]] as const as [id, name] (id)}<button aria-pressed={span === id} onclick={() => (span = id)}>{name}</button>{/each}</div>
        <div class="legend"><span><i style="background: #0a84ff"></i>Walks</span><span><i style="background: #e8710a"></i>Runs</span><em>{measure === "bpm" ? "Average BPM" : measure === "miles" ? "Miles" : "Minutes"} per {span.slice(0, -1)}</em></div>
        <Trend data={buckets(list, today, span, measure)} {span} {measure} goal={span === "weeks" && measure === "minutes" && show === "all" ? goal : undefined} />
      </section>
      <section class="panel">
        <header><h2>Workouts</h2><button class="add" onclick={openAdd}>Add</button></header>
        {#each list.slice(-count).reverse() as w (w.at)}
          <div class="workout">
            <i style="background: {w.mode === 'run' ? '#e8710a' : '#0a84ff'}"></i>
            <div><b>{NAMES[w.mode]}</b><span>{new Date(w.at).toLocaleDateString(undefined, { weekday: "short", month: "short", day: "numeric" })}</span></div>
            <div class="nums"><b>{w.minutes} min</b><span>{[w.miles && `${w.miles.toFixed(1)} mi`, w.bpm && `${w.bpm} BPM`].filter(Boolean).join(" · ")}</span></div>
            <button class:sure={asked === workoutKey(w)} onclick={() => { if (asked === workoutKey(w)) void change({ removed: [workoutKey(w)] }); else asked = workoutKey(w); }}>{asked === workoutKey(w) ? "Sure?" : "Delete"}</button>
          </div>
        {:else}<p class="note">Nothing yet. Finish a workout on the tablet, or tap Add.</p>{/each}
        {#if list.length > count}<button class="more" onclick={() => (count += 50)}>Show more</button>{/if}
        {#if all.workouts.length}<a href="/api/export.csv" download>Download everyone's workouts as a spreadsheet</a>{/if}
      </section>
    {:else}
      <section class="panel hello"><h2>Connect your Peloton</h2><p>Tap the tablet button at the top right to get a code. Then on the Peloton open Settings, Companion.</p></section>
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
        <label><span>Miles (optional)</span><input type="number" inputmode="decimal" step="0.1" min="0" bind:value={draft.miles} /></label>
        <button class="save" onclick={saveWorkout}>Save</button>
      </Sheet>
    {:else if sheet === "tablets"}
      <Sheet title="Tablets" onclose={() => (sheet = "")}>
        {#if code}
          <div class="code">{code.slice(0, 3)} {code.slice(3)}</div>
          <p class="help">On the Peloton: Settings, Companion. {all?.address ? `The address is ${all.address}.` : "The address is this server's home network address and tablet port."} The code works once, for 10 minutes.</p>
        {:else}<button class="save" onclick={getCode}>Connect a tablet</button>{/if}
        {#each all?.tablets ?? [] as t (t.id)}
          <div class="workout"><div><b>{t.name}</b><span>Last seen {new Date(t.seen).toLocaleString(undefined, { dateStyle: "medium", timeStyle: "short" })}</span></div><button class:sure={asked === t.id} onclick={() => { if (asked === t.id) void post("/api/forget", { id: t.id }).then(load); else asked = t.id; }}>{asked === t.id ? "Sure?" : "Disconnect"}</button></div>
        {/each}
      </Sheet>
    {:else}
      <Sheet title={sheet === "new" ? "Add a person" : "Profile and goal"} close="Cancel" onclose={() => (sheet = "")}>
        <label><span>Name</span><input type="text" maxlength="20" bind:value={editing.name} /></label>
        <label><span>Minutes a week</span><input type="number" inputmode="numeric" min="10" bind:value={editing.goal} /></label>
        <div class="segments"><button aria-pressed={editing.streak === "days"} onclick={() => (editing.streak = "days")}>Days in a row</button><button aria-pressed={editing.streak === "weeks"} onclick={() => (editing.streak = "weeks")}>Weeks at goal</button></div>
        <div class="faces">{#each CHARACTERS as c (c.id)}<button aria-label={c.name} aria-pressed={editing.avatar === `art:${c.id}`} onclick={() => (editing.avatar = editing.avatar === `art:${c.id}` ? undefined : `art:${c.id}`)}><Avatar person={{ id: c.id, name: c.name, avatar: `art:${c.id}` }} size="3.25rem" /></button>{/each}</div>
        <button class="save" onclick={savePerson}>Save</button>
        {#if sheet === "person"}<button class="remove" onclick={() => { if (asked === "person") { sheet = ""; void change({ removedPeople: [editing.id] }); } else asked = "person"; }}>{asked === "person" ? `Tap again to delete ${editing.name} and every workout, everywhere` : "Delete this person"}</button>{/if}
      </Sheet>
    {/if}
  </div>
{/if}

<style>
  :global(html), :global(body), :global(#app) { height: auto !important; min-height: 100%; overflow: visible !important; }
  :global(body) { background: #10241a; }
  .page { position: fixed; inset: 0; }
  main { position: relative; box-sizing: border-box; max-width: 62rem; margin: 0 auto; padding: calc(1.2rem + env(safe-area-inset-top)) 1rem calc(2rem + env(safe-area-inset-bottom)); display: flex; flex-direction: column; gap: 1rem; color: #fff; }
  nav { display: flex; align-items: flex-start; gap: 1.1rem; overflow-x: auto; scrollbar-width: none; padding: 0.4rem; }
  .who { padding: 0; background: none; display: flex; flex-direction: column; align-items: center; gap: 0.4rem; font-size: 0.875rem; font-weight: 600; color: var(--ink-2); }
  .who[aria-pressed="true"] { color: #fff; }
  .who[aria-pressed="true"] :global(.avatar), .faces [aria-pressed="true"] :global(.avatar) { outline: 2.5px solid #fff; outline-offset: 2.5px; }
  .plus { width: 3.5rem; height: 3.5rem; display: grid; place-items: center; border-radius: 50%; background: var(--glass-raised); }
  .tablets { margin-left: auto; }
  .top { display: grid; grid-template-columns: repeat(2, 1fr); gap: 0.8rem; }
  .top .tile { min-height: 8rem; gap: 0.2rem; }
  .goal { grid-row: span 2; }
  .goal svg { width: 6.5rem; margin-bottom: 0.7rem; }
  .words { grid-column: span 2; min-height: 5rem !important; }
  .words b { font-size: 1.125rem; }
  .big { font-family: var(--font-rounded); font-size: 2.6rem; line-height: 1.1; font-weight: 600; }
  .panel { padding: 1.1rem; border-radius: var(--radius-tile); background: rgba(16, 18, 24, 0.72); backdrop-filter: blur(24px); -webkit-backdrop-filter: blur(24px); box-shadow: inset 0 0 0 1px var(--hairline); --material: #1e1e25; }
  .seg { display: grid; grid-auto-flow: column; grid-auto-columns: 1fr; gap: 2px; padding: 2px; margin-bottom: 0.6rem; border-radius: 0.75rem; background: var(--fill); }
  .seg button { min-height: 2.6rem; border-radius: 0.62rem; background: none; font-size: 0.9375rem; font-weight: 600; }
  .seg [aria-pressed="true"] { background: var(--fill-selected); }
  .legend { display: flex; gap: 1rem; margin: 0.8rem 0 0.5rem; font-size: 0.875rem; }
  .legend span { display: flex; align-items: center; gap: 0.4rem; }
  .legend em { margin-left: auto; font-style: normal; color: var(--label-2); }
  i { width: 0.65rem; height: 0.65rem; border-radius: 50%; flex-shrink: 0; }
  header { display: flex; justify-content: space-between; align-items: center; }
  h2 { margin: 0; font-size: 1.25rem; }
  .add { min-height: 2.75rem; padding: 0 1.1rem; border-radius: 999px; background: var(--accent); font-weight: 600; }
  .workout { display: flex; align-items: center; gap: 0.8rem; min-height: 4rem; border-bottom: 0.5px solid var(--hairline); }
  .workout div { flex: 1; display: flex; flex-direction: column; gap: 0.15rem; }
  .workout span { font-size: 0.875rem; color: var(--label-2); }
  .workout button { min-width: 4.5rem; min-height: 2.75rem; padding: 0; background: none; text-align: right; font-size: 0.9375rem; color: var(--label-2); }
  .workout .sure { color: #ff6961; font-weight: 600; }
  .more, a { display: block; width: 100%; min-height: 2.75rem; line-height: 2.75rem; background: none; text-align: center; font-size: 0.9375rem; color: #5eb0ff; text-decoration: none; }
  .note, .help { margin: 0; padding: 0.8rem 0; color: var(--label-2); line-height: 1.45; }
  .hello { text-align: center; padding: 3rem 1.5rem; }
  .over { position: fixed; inset: 0; z-index: 10; color: #fff; }
  label { display: flex; align-items: center; justify-content: space-between; gap: 1rem; font-weight: 500; }
  label input { box-sizing: border-box; width: 56%; height: 2.9rem !important; padding: 0 0.85rem; border: 0; border-radius: var(--r-control); background: var(--fill); color: #fff; color-scheme: dark; font: inherit; font-size: 1rem; }
  .save { min-height: 3.1rem; border-radius: 0.9rem; background: var(--accent); font-size: 1.0625rem; font-weight: 600; }
  .remove { min-height: 2.75rem; background: none; color: #ff6961; }
  .faces { display: flex; flex-wrap: wrap; gap: 0.8rem; padding: 0.3rem; }
  .faces button { padding: 0; background: none; border-radius: 50%; }
  .code { text-align: center; font-family: var(--font-rounded); font-size: 3.6rem; font-weight: 700; letter-spacing: 0.06em; font-variant-numeric: tabular-nums; }
  @media (min-width: 760px) { .top { grid-template-columns: repeat(4, 1fr); } .goal { grid-row: auto; } .goal svg { width: 5rem; margin-bottom: 0.4rem; } .words { grid-column: auto; } }
</style>
