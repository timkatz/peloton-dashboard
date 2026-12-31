<script lang="ts">
  // Settings: people and goals, tablets, the page's look, and the data itself.
  import { CHARACTERS } from "../../../shared/characters";
  import { readHistory, withoutDoubles, type History } from "../../../shared/peloton";
  import type { Shared, SyncPerson } from "../../../shared/sync";
  import Avatar from "../lib/Avatar.svelte";
  import Icon from "../lib/Icon.svelte";
  import Sheet from "../lib/Sheet.svelte";
  import { PATTERNS, TINTS, tintById, tintStyle } from "../lib/wallpapers";
  import type { All, Look, Section } from "./types";

  let { all, look = $bindable(), section = $bindable(), start, person, change, post, reload, onclose, onperson }: {
    all: All; look: Look; section: Section;
    /** Who to open first: a person's id, or "" for a new one. */
    start?: string;
    /** Whose page is open. */
    person?: string;
    change: (part: Partial<Shared>) => Promise<boolean>;
    post: (path: string, body: unknown) => Promise<any>;
    reload: () => Promise<void>; onclose: () => void; onperson: (id: string) => void;
  } = $props();

  const SECTIONS = [
    { id: "people", name: "People & Goals", icon: "flame", color: "#ff7a1a" },
    { id: "tablets", name: "Tablets", icon: "tablet", color: "#30b0c7" },
    { id: "look", name: "Wallpaper", icon: "sparkle", color: "#7a5cf0" },
    { id: "data", name: "Data & Backups", icon: "sync", color: "#34a853" },
  ] as const;

  const blank = (): SyncPerson => ({ id: `p${Date.now()}`, name: "", goal: 150, streak: "days", at: 0 });
  // svelte-ignore state_referenced_locally
  const first = all.people.find((p) => p.id === start);
  // svelte-ignore state_referenced_locally
  let editing = $state<SyncPerson | null>(start === "" ? blank() : first ? { ...$state.snapshot(first) } : null);
  let known = $derived(all.people.some((p) => p.id === editing?.id));
  let asked = $state("");
  let code = $state("");
  let trouble = $state("");

  function open(p: SyncPerson | null) { asked = ""; editing = p ? { ...$state.snapshot(p) } : blank(); }
  async function save() {
    if (!editing?.name.trim() || !(editing.goal > 0)) return;
    const p = { ...$state.snapshot(editing), name: editing.name.trim(), goal: Math.round(editing.goal), at: Date.now() };
    if (await change({ people: [p] })) { onperson(p.id); editing = null; }
  }
  async function remove(id: string) {
    if (asked !== id) { asked = id; return; }
    if (await change({ removedPeople: [id] })) editing = null;
  }
  async function getCode() { trouble = ""; try { code = (await post("/api/code", {})).code; } catch { trouble = "Can't reach the companion."; } }
  async function forget(id: string) {
    if (asked !== id) { asked = id; return; }
    try { await post("/api/forget", { id }); await reload(); } catch { trouble = "Can't reach the companion."; }
  }
  // Peloton's own download, read here in the browser and shown before anything is saved.
  // svelte-ignore state_referenced_locally
  let whose = $state(person ?? all.people[0]?.id ?? "");
  let read = $state.raw<History | null>(null);
  let said = $state("");
  let busy = $state(false);
  let mine = $derived(all.workouts.filter((w) => w.person === whose));
  let fresh = $derived.by(() => {
    if (!read) return [];
    const have = new Set(mine.map((w) => w.at)), gone = new Set(all.removed);
    return withoutDoubles(read.workouts, mine).filter((w) => !have.has(w.at) && !gone.has(`${whose}:${w.at}`));
  });
  async function pick(e: Event & { currentTarget: HTMLInputElement }) {
    const input = e.currentTarget, file = input.files?.[0];
    said = ""; read = null;
    if (!file) return;
    try { read = readHistory(await file.text()); } catch { said = "That isn't Peloton's workouts file. If your Peloton language isn't English, switch it to English and download again."; }
    input.value = ""; // so the same file can be chosen again
  }
  async function bring() {
    busy = true;
    const n = fresh.length;
    const ok = await change({ workouts: fresh.map((w) => ({ ...w, person: whose })) });
    busy = false;
    if (ok) { read = null; said = `Added ${n.toLocaleString()} workouts.`; onperson(whose); } else said = "It could not be saved. Nothing was added.";
  }
  const month = (at: number) => new Date(at).toLocaleDateString(undefined, { month: "short", year: "numeric" });
  const day = (at: number) => new Date(at).toLocaleString(undefined, { dateStyle: "medium", timeStyle: "short" });
</script>

<Sheet title="Settings" wide {onclose}>
  <div class="split">
    <aside>{#each SECTIONS as s (s.id)}<button class:chosen={section === s.id} onclick={() => { section = s.id; asked = ""; trouble = ""; }}><span class="badge" style="background-color: {s.color}"><Icon name={s.icon} size="1.15rem" /></span>{s.name}</button>{/each}</aside>
    <div class="pane">
      {#if section === "people"}
        {#if editing}
          <div class="section">
            <label class="item"><span>Name</span><input type="text" maxlength="20" bind:value={editing.name} /></label>
            <label class="item"><span>Goal, minutes a week</span><input type="number" inputmode="numeric" min="10" bind:value={editing.goal} /></label>
            <div class="item"><span>Streak counts</span><div class="segments"><button aria-pressed={editing.streak === "days"} onclick={() => (editing!.streak = "days")}>Days in a row</button><button aria-pressed={editing.streak === "weeks"} onclick={() => (editing!.streak = "weeks")}>Weeks at goal</button></div></div>
          </div>
          <div class="faces">{#each CHARACTERS as c (c.id)}<button aria-label={c.name} aria-pressed={editing.avatar === `art:${c.id}`} onclick={() => (editing!.avatar = editing!.avatar === `art:${c.id}` ? undefined : `art:${c.id}`)}><Avatar person={{ id: c.id, name: c.name, avatar: `art:${c.id}` }} size="3rem" /></button>{/each}</div>
          <div class="row"><button class="plain" onclick={() => (editing = null)}>Cancel</button>{#if known}<button class="plain danger" onclick={() => remove(editing!.id)}>{asked === editing.id ? "Tap again to delete" : "Delete"}</button>{/if}<button class="plain save" disabled={!editing.name.trim() || !(editing.goal > 0)} onclick={save}>Save</button></div>
          {#if asked === editing.id}<p>This deletes {editing.name} and all of their workouts, here and on every tablet.</p>{/if}
        {:else}
          <div class="section">{#each all.people as p (p.id)}<button class="item" onclick={() => open(p)}><span class="name"><Avatar person={p} size="2.5rem" />{p.name}</span><span class="value">{p.goal} min a week</span></button>{/each}
            <button class="item blue" onclick={() => open(null)}>Add a person</button></div>
        {/if}
      {:else if section === "tablets"}
        {#if code}
          <div class="code">{code.slice(0, 3)} {code.slice(3)}</div>
          <p>On the Peloton, open Settings, Companion. {#if all.address}Address: <b>{all.address}</b>{:else}The address is this server's home network address.{/if}<br />The code works once, for 10 minutes.</p>
        {/if}
        <div class="section">
          {#each all.tablets as t (t.id)}<div class="item"><span class="two">{t.name}<small><i class:live={Date.now() - t.seen < 15 * 60_000}></i>Connected. Last synced {day(t.seen)}</small></span><button class="small" class:danger={asked === t.id} onclick={() => forget(t.id)}>{asked === t.id ? "Tap again" : "Disconnect"}</button></div>{/each}
          <button class="item blue" onclick={getCode}>{code ? "Get another code" : all.tablets.length ? "Connect another tablet" : "Connect a tablet"}</button>
        </div>
      {:else if section === "look"}
        <div class="group"><span class="label">Color</span><div class="swatches">{#each TINTS as t (t.id)}<button class="swatch" style={tintStyle(t)} aria-label={t.name} aria-pressed={t.id === look.tint} onclick={() => (look.tint = t.id)}></button>{/each}</div></div>
        <div class="group"><span class="label">Pattern</span><div class="grid" style={tintStyle(tintById(look.tint))}>{#each PATTERNS as p (p.id)}<button class="choice" aria-pressed={p.id === look.pattern} onclick={() => (look.pattern = p.id)}><span class="thumb wp-{p.id}"></span>{p.name}</button>{/each}</div></div>
        <p>This is for this browser only. The tablet keeps its own wallpaper.</p>
      {:else}
        <div class="section">
          <div class="item"><span>Workouts saved</span><span class="value">{all.workouts.length.toLocaleString()}</span></div>
          <div class="item"><span>Last backup</span><span class="value" class:bad={all.backups.trouble}>{all.backups.trouble ? "Failing. See the server's log." : (all.backups.last ?? "None yet")}</span></div>
          <div class="item"><span>Backups kept</span><span class="value">{all.backups.count} of 30</span></div>
          <a class="item blue" href="/api/export.csv" download>Download a spreadsheet</a>
        </div>
        <div class="group"><span class="label">Bring in your Peloton history</span>
          <div class="section">
            {#if all.people.length > 1}<label class="item"><span>For</span><select bind:value={whose}>{#each all.people as p (p.id)}<option value={p.id}>{p.name}</option>{/each}</select></label>{/if}
            {#if read}
              <div class="item"><span class="two">{fresh.length ? `${fresh.length.toLocaleString()} new workouts` : "Nothing new in this file"}<small>{read.workouts.length.toLocaleString()} in the file{read.workouts.length ? `, ${month(read.workouts[0]!.at)} to ${month(read.workouts.at(-1)!.at)}` : ""}{read.skipped ? `. ${read.skipped} had no date or length` : ""}</small></span>
                {#if fresh.length}<button class="add" disabled={busy || !whose} onclick={bring}>{busy ? "Adding…" : `Add to ${all.people.find((p) => p.id === whose)?.name ?? ""}`}</button>{/if}</div>
            {/if}
            <label class="item blue"><span>{read ? "Choose another file" : "Choose the file"}</span><input class="file" type="file" accept=".csv,text/csv" onchange={pick} /></label>
          </div>
          {#if said}<p>{said}</p>{/if}
          <p>On a computer, sign in at <a href="https://members.onepeloton.com/profile/workouts" target="_blank" rel="noreferrer">members.onepeloton.com</a>, open your workouts and choose Download Workouts. Adding the same file again is safe.</p></div>
        <p>A copy is made once a day. The spreadsheet has everyone's workouts.</p>
      {/if}
      {#if trouble}<p>{trouble}</p>{/if}
    </div>
  </div>
</Sheet>

<style>
  .split { flex: 1; min-height: 0; display: grid; grid-template-columns: 15rem 1fr; gap: 1.5rem; }
  aside { display: flex; flex-direction: column; gap: 0.25rem; }
  aside button { display: flex; align-items: center; gap: 0.8rem; min-height: 3.1rem; padding: 0 0.8rem; border-radius: 0.9rem; background: none; font-size: 1rem; font-weight: 500; text-align: left; white-space: nowrap; }
  aside .chosen { background: var(--accent); }
  .badge { display: flex; align-items: center; justify-content: center; width: 2rem; height: 2rem; border-radius: 0.55rem; background-image: linear-gradient(rgba(255, 255, 255, 0.24), rgba(255, 255, 255, 0)); }
  .pane { min-width: 0; overflow-y: auto; scrollbar-width: none; display: flex; flex-direction: column; gap: 1.1rem; padding: 0.2rem; }
  .pane > * { flex-shrink: 0; }
  .section { overflow: hidden; border-radius: 1rem; background: rgba(120, 120, 128, 0.14); }
  .item { box-sizing: border-box; width: 100%; min-height: 3.3rem; padding: 0.4rem 0.95rem; display: flex; align-items: center; justify-content: space-between; gap: 1rem; background: none; text-align: left; font-size: 1rem; font-weight: 500; color: #fff; text-decoration: none; }
  .item + .item { box-shadow: inset 0 0.5px 0 rgba(255, 255, 255, 0.12); }
  .item input { box-sizing: border-box; width: 55%; height: 2.5rem; padding: 0 0.8rem; border: 0; border-radius: var(--r-control); background: var(--fill); color: #fff; color-scheme: dark; font: inherit; }
  .item .segments { flex: 0 1 60%; }
  .item.blue { color: #5eb0ff; }
  .name { display: flex; align-items: center; gap: 0.8rem; }
  .two { display: flex; flex-direction: column; }
  small, .value { font-size: 0.875rem; font-weight: 400; color: var(--label-2); }
  small { display: flex; align-items: center; gap: 0.45rem; }
  i { width: 0.55rem; height: 0.55rem; border-radius: 50%; background: var(--label-3); }
  i.live { background: var(--green); }
  .bad, .small.danger { color: #ff6961; }
  .small { min-height: 2.75rem; padding: 0; background: none; font-size: 0.9375rem; color: var(--label-2); }
  .faces { display: flex; flex-wrap: wrap; gap: 0.7rem; padding: 0.3rem; }
  .faces button { padding: 0; background: none; border-radius: 50%; }
  .faces [aria-pressed="true"] :global(.avatar) { outline: 2.5px solid #fff; outline-offset: 2.5px; }
  .row .save { background: var(--accent); }
  .grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(5.6rem, 1fr)); gap: 0.8rem 0.7rem; padding: 0.3rem; }
  .choice { padding: 0; background: none; display: flex; flex-direction: column; align-items: center; gap: 0.35rem; font-size: 0.8125rem; color: var(--label-2); }
  .thumb { width: 100%; aspect-ratio: 1.6; border-radius: 0.7rem; }
  .choice[aria-pressed="true"] { color: #fff; font-weight: 600; }
  .choice[aria-pressed="true"] .thumb { box-shadow: 0 0 0 2.5px rgb(30, 30, 37), 0 0 0 4.5px #fff; }
  .code { text-align: center; font-family: var(--font-rounded); font-size: 3.6rem; line-height: 1.1; font-weight: 700; letter-spacing: 0.06em; font-variant-numeric: tabular-nums; }
  p { margin: 0; padding: 0 0.3rem; font-size: 0.9375rem; line-height: 1.45; color: var(--label-2); }
  p a { color: #5eb0ff; }
  .file { position: absolute; width: 1px !important; height: 1px !important; opacity: 0; }
  .item:has(.file:focus-visible) { outline: 2px solid #fff; outline-offset: -2px; }
  .add { min-height: 2.5rem; padding: 0 1rem; border-radius: 999px; background: var(--accent); font-size: 0.9375rem; font-weight: 600; white-space: nowrap; }
  p b { color: #fff; }
  @media (max-width: 759px) {
    .split { grid-template-columns: 1fr; grid-template-rows: auto 1fr; gap: 1rem; }
    aside { display: grid; grid-template-columns: 1fr 1fr; }
    aside button { padding: 0 0.5rem; gap: 0.5rem; font-size: 0.875rem; }
  }
</style>
