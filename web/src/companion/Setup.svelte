<script lang="ts">
  import Dropdown from "../lib/Dropdown.svelte";
  import DashboardViewer from "./DashboardViewer.svelte";
  // Settings: people and goals, tablets, the page's look, and the data itself.
  import { CHARACTERS } from "../../../shared/characters";
  import { readHistory, withoutDoubles, type History } from "../../../shared/peloton";
  import type { Shared, SyncPerson } from "../../../shared/sync";
  import Avatar from "../lib/Avatar.svelte";
  import Icon from "../lib/Icon.svelte";
  import Sheet from "../lib/Sheet.svelte";
  import Accounts from "./Accounts.svelte";
  import Recording from "../Recording.svelte";
  import Personal from "../Personal.svelte";
  import PhotoCrop from "../lib/PhotoCrop.svelte";
  import { toDataURL } from "../lib/photo";
  import type { All, Section } from "./types";

  let { all, section = $bindable(), start, person, change, post, reload, onclose, onperson }: {
    all: All; section: Section;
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
    { id: "recording", name: "Recording", icon: "heart", color: "#e83856" },
    { id: "look", name: "Wallpaper & Glass", icon: "sparkle", color: "#5e5ce6" },
    { id: "standby", name: "Clock & Screensaver", icon: "clock", color: "#1c1c1e" },
    { id: "widgets", name: "Widgets", icon: "grid", color: "#0a84ff" },
    { id: "accounts", name: "Connected Accounts", icon: "sync", color: "#188655" },
    { id: "dock", name: "Dock & Apps", icon: "dock", color: "#30a46c" },
    { id: "weather", name: "Weather", icon: "sun", color: "#40a8e0" },
    { id: "tablets", name: "Tablets", icon: "tablet", color: "#30b0c7" },
    { id: "data", name: "Data & Backups", icon: "sync", color: "#34a853" },
  ] as const;
  let apps = $derived((all.settings.find((s) => s.person === "*" && s.key === "apps")?.value ?? []) as { id: string; name: string }[]);
  let pane: HTMLElement;
  // Each section opens at its top.
  $effect(() => { void section; pane.scrollTop = 0; });
  let using = $derived(all.people.find((p) => p.id === person));

  const blank = (): SyncPerson => ({ id: `p${Date.now()}`, name: "", goal: 150, streak: "days", at: 0 });
  // svelte-ignore state_referenced_locally
  const first = all.people.find((p) => p.id === start);
  // svelte-ignore state_referenced_locally
  let editing = $state<SyncPerson | null>(start === "" ? blank() : first ? { ...$state.snapshot(first) } : null);
  let known = $derived(all.people.some((p) => p.id === editing?.id));
  let asked = $state("");
  let viewing = $state("");
  let cropFile = $state<File | null>(null);
  function choosePhoto(e: Event) { const i = e.currentTarget as HTMLInputElement; if (i.files?.[0]) { cropFile = i.files[0]; pane.scrollTop = 0; } i.value = ""; }
  async function usePhoto(blob: Blob) { if (editing) editing.photo = await toDataURL(blob); cropFile = null; }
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
    <div class="pane set" bind:this={pane}>
    {#if cropFile}<div class="cropover"><PhotoCrop file={cropFile} onuse={usePhoto} oncancel={() => (cropFile = null)} /></div>{/if}
      {#if section === "people"}
        {#if editing}
          <div class="section">
            <label class="item"><span>Name</span><input type="text" maxlength="20" bind:value={editing.name} /></label>
            <label class="item"><span>Goal, minutes a week</span><input type="number" inputmode="numeric" min="10" bind:value={editing.goal} /></label>
            <div class="item"><span>Streak counts</span><div class="segments"><button aria-pressed={editing.streak === "days"} onclick={() => (editing!.streak = "days")}>Days in a row</button><button aria-pressed={editing.streak === "weeks"} onclick={() => (editing!.streak = "weeks")}>Weeks at goal</button></div></div>
          </div>
          <div class="section">
            <label class="item blue"><span>{editing.photo ? "Change photo" : "Upload a photo"}</span><input class="file" type="file" accept="image/*" onchange={choosePhoto} /></label>
            {#if editing.photo}<button class="item danger" onclick={() => (editing!.photo = undefined)}><span>Remove photo</span></button>{/if}
          </div>
          {#if editing.photo && editing.photo !== all.people.find((p) => p.id === editing!.id)?.photo}<p>Your photo is ready. Choose Save to keep it.</p>{/if}
          <div class="faces">{#if editing.photo}<button aria-label="Your photo" aria-pressed="true"><Avatar person={editing} size="3rem" /></button>{/if}<button aria-label="Initial" aria-pressed={!editing.avatar && !editing.photo} onclick={() => { editing!.avatar = undefined; editing!.photo = undefined; }}><Avatar person={{ id: editing.id, name: editing.name || "?" }} size="3rem" /></button>{#each CHARACTERS as c (c.id)}<button aria-label={c.name} aria-pressed={!editing.photo && editing.avatar === `art:${c.id}`} onclick={() => { editing!.avatar = editing!.avatar === `art:${c.id}` ? undefined : `art:${c.id}`; editing!.photo = undefined; }}><Avatar person={{ id: c.id, name: c.name, avatar: `art:${c.id}` }} size="3rem" /></button>{/each}</div>
          <div class="row"><button class="plain" onclick={() => (editing = null)}>Cancel</button>{#if known}<button class="plain danger" onclick={() => remove(editing!.id)}>{asked === editing.id ? "Tap again to delete" : "Delete"}</button>{/if}<button class="plain save" disabled={!editing.name.trim() || !(editing.goal > 0)} onclick={save}>Save</button></div>
          {#if asked === editing.id}<p>This deletes {editing.name} and all of their workouts, here and on every tablet.</p>{/if}
        {:else}
          <div class="section">{#each all.people as p (p.id)}<button class="item" onclick={() => open(p)}><span class="name"><Avatar person={p} size="2.5rem" />{p.name}</span><span class="value">{p.goal} min a week</span></button>{/each}
            <button class="item blue" onclick={() => open(null)}>Add a person</button></div>
        {/if}
      {:else if section === "accounts"}
        <Accounts tablets={all.tablets} person={using} />
      {:else if section === "tablets"}
        {#if code}
          <div class="code">{code.slice(0, 3)} {code.slice(3)}</div>
          <p>On the Peloton, open Settings, Companion. {#if all.address}Address: <b>{all.address}</b>{:else}The address is this server's home network address.{/if}<br />The code works once, for 10 minutes.</p>
        {/if}
        <div class="section">
          {#each all.tablets as t (t.id)}
            <div class="item"><span class="two">{t.name}<small><i class={{ live: Date.now() - t.seen < 15 * 60_000 }}></i>Last synced {day(t.seen)}</small></span><button class={["small", { danger: asked === t.id }]} onclick={() => forget(t.id)}>{asked === t.id ? "Tap again" : "Disconnect"}</button></div>
            <button class="item blue" onclick={() => { asked = ""; code = ""; viewing = t.id; }}>View dashboard</button>
            {#if viewing === t.id}<DashboardViewer tablet={t.id} close={() => viewing = ""} />{/if}
          {/each}
          <button class="item blue" onclick={getCode}>{code ? "Get another code" : all.tablets.length ? "Connect another tablet" : "Connect a tablet"}</button>
        </div>
      {:else if section !== "data"}
        {#if using}
          {#if all.people.length > 1}<div class="faces">{#each all.people as p (p.id)}<button aria-label={p.name} aria-pressed={p.id === person} onclick={() => onperson(p.id)}><Avatar person={p} size="2.6rem" /></button>{/each}<span class="value for">For {using.name}, on every tablet</span></div>{/if}
          {#key using.id}
            {#if section === "recording"}
              {#if all.people.length === 1}<h3>Recording for {using.name}</h3>{/if}
              <Recording />
            {:else}
              <Personal page={section} {apps} remote />
            {/if}
          {/key}
        {:else}<p>Add a person first.</p>{/if}
      {:else}
        <div class="section">
          <div class="item"><span>Workouts saved</span><span class="value">{all.workouts.length.toLocaleString()}</span></div>
          <div class="item"><span>Last backup</span><span class="value" class:bad={all.backups.trouble}>{all.backups.trouble ? "Failing. See the server's log." : (all.backups.last ?? "None yet")}</span></div>
          <div class="item"><span>Backups kept</span><span class="value">{all.backups.count} of 30</span></div>
          <a class="item blue" href="/api/export.csv" download>Download a spreadsheet</a>
        </div>
        {#if all.peloton}
          {const sync = $derived(all.peloton)}
          <div class="group"><span class="label">Automatic Peloton sync</span>
            <div class="section">
              <div class="item"><span class="two">{all.people.find(p => p.id === sync.person)?.name ?? "Check selected profile"}
                <small>{sync.last ? "Last update " + new Date(sync.last).toLocaleString(undefined, { dateStyle: "medium", timeStyle: "short", hour12: true }) : "Waiting for the first update"}</small></span>
                <span class={["value", { bad: sync.trouble }]}>{sync.trouble ? "Check connection" : "Connected"}</span></div>
            </div>
            <p>Completed workouts from the past seven days sync automatically. Choosing a person below only affects file imports.</p>
          </div>
        {/if}
        <div class="group"><span class="label">Bring in your Peloton history</span>
          <div class="section">
            {#if all.people.length > 1}<div class="item"><span>For</span><Dropdown label="Import workouts for" options={all.people} value={whose} change={id => (whose = id)} /></div>{/if}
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
  aside { overflow-y: auto; scrollbar-width: none; display: flex; flex-direction: column; gap: 0.25rem; }
  aside button { display: flex; align-items: center; gap: 0.8rem; min-height: 3.1rem; padding: 0 0.8rem; border-radius: 0.9rem; background: none; font-size: 1rem; font-weight: 500; text-align: left; white-space: nowrap; }
  aside .chosen { background: var(--accent); }
  .badge { display: flex; align-items: center; justify-content: center; width: 2rem; height: 2rem; border-radius: 0.55rem; background-image: linear-gradient(rgba(255, 255, 255, 0.24), rgba(255, 255, 255, 0)); }
  .pane { position: relative; min-width: 0; overflow-y: auto; scrollbar-width: none; display: flex; flex-direction: column; gap: 1.1rem; padding: 0.2rem; }
  .cropover { position: absolute; inset: 0; z-index: 3; display: grid; place-items: center; padding: 1rem; background: var(--material); backdrop-filter: var(--material-blur); }
  label.item input { box-sizing: border-box; width: 55%; height: 2.5rem; padding: 0 0.8rem; border: 0; border-radius: var(--r-control); background: var(--fill); color: #fff; color-scheme: dark; font: inherit; }
  .item { color: #fff; text-decoration: none; }
  .item.blue { color: #5eb0ff; }
  .name { display: flex; align-items: center; gap: 0.8rem; }
  .two { display: flex; flex-direction: column; }
  small { font-size: 0.875rem; font-weight: 400; color: var(--label-2); display: flex; align-items: center; gap: 0.45rem; }
  i { width: 0.55rem; height: 0.55rem; border-radius: 50%; background: var(--label-3); }
  i.live { background: var(--green); }
  .bad, .small.danger { color: #ff6961; }
  .small { min-height: 2.75rem; padding: 0; background: none; font-size: 0.9375rem; color: var(--label-2); }
  .faces { display: flex; flex-wrap: wrap; gap: 0.7rem; padding: 0.3rem; }
  .for { align-self: center; }
  .faces button { padding: 0; background: none; border-radius: 50%; }
  .faces [aria-pressed="true"] :global(.avatar) { outline: 2.5px solid #fff; outline-offset: 2.5px; }
  .row .plain.save { background: var(--accent); }
  .code { text-align: center; font-family: var(--font-rounded); font-size: 3.6rem; line-height: 1.1; font-weight: 700; letter-spacing: 0.06em; font-variant-numeric: tabular-nums; }
  p { margin: 0; padding: 0 0.3rem; font-size: 0.9375rem; line-height: 1.45; color: var(--label-2); }
  p a { color: #5eb0ff; }
  .file { position: absolute; width: 1px !important; height: 1px !important; opacity: 0; }
  .item:has(.file:focus-visible) { outline: 2px solid #fff; outline-offset: -2px; }
  .add { min-height: 2.5rem; padding: 0 1rem; border-radius: 999px; background: var(--accent); font-size: 0.9375rem; font-weight: 600; white-space: nowrap; }
  p b { color: #fff; }
  @media (max-width: 759px) {
    .split { grid-template-columns: minmax(0, 1fr); grid-template-rows: auto minmax(0, 1fr); gap: 1rem; }
    aside { max-height: 28dvh; display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); }
    aside button { padding: 0 0.5rem; gap: 0.5rem; font-size: 0.8125rem; line-height: 1.15; min-height: 2.6rem; white-space: normal; }
    aside .badge { width: 1.7rem; height: 1.7rem; flex: none; }
  }
</style>
