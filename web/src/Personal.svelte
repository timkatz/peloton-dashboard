<script lang="ts">
  // The settings that belong to a person rather than to a machine. The tablet and the
  // companion both show these, and both change the same `prefs`.
  import { flip } from "svelte/animate";
  import { prefersReducedMotion } from "svelte/motion";
  import Dropdown from "./lib/Dropdown.svelte";
  import Catalog from "./Catalog.svelte";
  import SignIn from "./companion/SignIn.svelte";
  import { brandFor } from "./lib/brands";
  import AppIcon from "./lib/AppIcon.svelte";
  import { clock } from "./lib/clock.svelte";
  import Icon from "./lib/Icon.svelte";
  import "./lib/settings.css";
  import { SITES, PLEZY, LANDSCAPE, MOBILE_VIEWTUBE, dockTarget } from "./lib/sites";
  import { findPlaces, prefs, refreshWeather, save, ui, WIDGETS, type WidgetId } from "./lib/store.svelte";
  import { NATURE, PATTERNS, TINTS, tintById, tintStyle } from "./lib/wallpapers";
  import { standbyFaces } from "./standby/faces";
  import FaceView from "./standby/FaceView.svelte";
  import { FACE_FONTS } from "./standby/fonts";

  let { page, apps, remote = false }: {
    page: "look" | "widgets" | "dock" | "standby" | "weather";
    /** What is installed on the tablet. */
    apps: { id: string; name: string }[];
    /** Shown somewhere other than on the tablet. */
    remote?: boolean;
  } = $props();

  // Animate only keyed rows that actually moved. Keep the focused button with its item.
  let reordering = $state(false);
  const movement = $derived({ duration: reordering && !prefersReducedMotion.current ? 210 : 0 });
  const GLASS = ["clear", "standard", "frosted", "dark"];
  const IDLE = [[0, "Never"], [60, "1 min"], [300, "5 min"], [900, "15 min"], [1800, "30 min"]] as const;

  function set(change: () => void) { change(); save(); }
  function toggle<T>(list: T[], item: T) { reordering = false; const i = list.indexOf(item); if (i < 0) list.push(item); else list.splice(i, 1); save(); }
  function earlier<T>(list: T[], i: number) { if (i > 0) { reordering = true; [list[i - 1], list[i]] = [list[i]!, list[i - 1]!]; save(); } }

  let face = $derived(standbyFaces.find((f) => f.id === prefs.face) ?? standbyFaces[0]!);
  let mine = $derived(prefs.faces[face.id]);
  let artLayout = $derived(mine?.options.size ?? "large");
  function showArtChoice(id: string) {
    const unframed = artLayout === "canvas" || artLayout === "full-screen";
    if (id === "fit") return artLayout === "full-framed";
    if (id === "wall") return !unframed && artLayout !== "full-framed";
    if (["frame", "mat", "matcolor"].includes(id)) return !unframed;
    return true;
  }
  function edit(change: (f: NonNullable<typeof mine>) => void) { set(() => { prefs.faces[face.id] ??= { options: {} }; change(prefs.faces[face.id]!); }); }

  let town = $state("");
  let found = $state<Awaited<ReturnType<typeof findPlaces>>>([]);
  let note = $state("");
  async function search() {
    note = "";
    try { found = await findPlaces(town); if (!found.length) note = "No town by that name."; } catch { note = "Could not reach the weather service."; }
  }
  let browse = $state(false);
  let signing = $state("");
  $effect(() => { if (page !== "dock") signing = ""; });
  // Offer only one Plex pin, while keeping any previously pinned package removable.
  const allApps = $derived([
    ...Object.entries(SITES).filter(([id]) => id !== "site:plex" || !prefs.dock.includes(PLEZY)
      || prefs.dock.includes(id) || !apps.some(a => a.id === PLEZY)).map(([id, s]) => ({ id, name: s.name })),
    ...apps.filter(a => a.id !== MOBILE_VIEWTUBE && a.id !== LANDSCAPE && (a.id !== PLEZY || prefs.dock.includes(PLEZY))),
  ]);
  // Scenic routes predates custom layouts and remains available on older profiles.
  let ordered = $derived(prefs.widgets.includes("trails") ? prefs.widgets : [...prefs.widgets, "trails" as const]);
  function moveWidget(i:number) {
    prefs.widgets = [...ordered];
    earlier(prefs.widgets,i);
  }
  let natureOpen = $state(false);
  let scene = $derived(NATURE.find(p => p.id === prefs.pattern));
</script>

  {#if page === "look"}
    <div class="group">
      <span class="label">Color</span>
      <div class="swatches">{#each TINTS as t (t.id)}<button class="swatch" style={tintStyle(t)} aria-label={t.name} aria-pressed={t.id === prefs.tint} onclick={() => set(() => (prefs.tint = t.id))}></button>{/each}</div>
    </div>
    <div class="group">
      <div class="section">
        <button class="item" aria-expanded={natureOpen} onclick={() => natureOpen = !natureOpen}>
          <span style="display:flex;align-items:center;gap:1rem"><span class="wp-{scene?.id ?? 'alpine'}" style="width:4rem;height:2.5rem;border-radius:.5rem"></span>Nature</span>
          <span class="value">{scene?.name ?? "5 landscapes"} {natureOpen ? "▴" : "▾"}</span>
        </button>
      </div>
      {#if natureOpen}
      <div class="grid" style={tintStyle(tintById(prefs.tint))}>{#each NATURE as p (p.id)}<button class="choice" aria-pressed={p.id === prefs.pattern} onclick={() => set(() => (prefs.pattern = p.id))}><span class="thumb wp-{p.id}"></span>{p.name}</button>{/each}</div>
      {/if}
    </div>
    <div class="group">
      <span class="label">Pattern</span>
      <div class="grid" style={tintStyle(tintById(prefs.tint))}>{#each PATTERNS as p (p.id)}<button class="choice" aria-pressed={p.id === prefs.pattern} onclick={() => set(() => (prefs.pattern = p.id))}><span class="thumb wp-{p.id}"></span>{p.name}</button>{/each}</div>
    </div>
    <div class="section">
      <div class="item"><span>Glass</span><div class="segments">{#each GLASS as g (g)}<button aria-pressed={prefs.glass === g} onclick={() => set(() => (prefs.glass = g))}>{g[0]!.toUpperCase() + g.slice(1)}</button>{/each}</div></div>
      <div class="item"><span>Time</span><div class="segments"><button aria-pressed={!prefs.clock24} onclick={() => set(() => (prefs.clock24 = false))}>12-hour</button><button aria-pressed={prefs.clock24} onclick={() => set(() => (prefs.clock24 = true))}>24-hour</button></div></div>
    </div>
  {:else if page === "widgets"}
    <div class="group"><span class="label">On the home screen</span>
      <div class="section">
        {#each ordered as id, i (id)}
          {const name = $derived(WIDGETS.find(w => w.id === id)?.name ?? id)}
          <div class="item" animate:flip={movement}><span>{name}</span><span class="acts"><button class="mini" disabled={i === 0} aria-label="Move {name} earlier" onclick={() => moveWidget(i)}><Icon name="up" size="1.1rem" /></button>{#if id !== "trails"}<button class="mini remove" aria-label="Remove {name}" onclick={() => toggle(prefs.widgets, id)}><Icon name="minus" size="1.15rem" /></button>{/if}</span></div>{/each}
      </div>
    </div>
    {#if ordered.length < WIDGETS.length}
      <div class="group"><span class="label">More widgets</span>
        <div class="section">{#each WIDGETS.filter((w) => !ordered.includes(w.id)) as w (w.id)}<div class="item"><span>{w.name}</span><button class="mini include" aria-label="Add {w.name}" onclick={() => toggle<WidgetId>(prefs.widgets, w.id)}><Icon name="plus" size="1.15rem" /></button></div>{/each}</div>
      </div>
    {/if}
  {:else if page === "dock"}
    <button class="catalog-toggle" aria-expanded={browse} onclick={() => browse = !browse}>
      <Icon name="grid" size="1.3rem" /> App catalog <span>{browse ? "Hide" : "Browse"}</span>
    </button>
    {#if browse}<Catalog {apps} {remote} close={() => ui.settings = null} />{/if}
    {#snippet dockRow(id: string, name: string, included: boolean)}
      {const brand = $derived(brandFor(id))}
      {const destination = $derived(dockTarget(id, apps))}
      <span class="app"><AppIcon {id} size="2.35rem" /><span class="appname">{name}
        {#if destination === PLEZY && id !== destination}<small>Opens Plezy</small>
        {:else if destination === LANDSCAPE}<small>Opens ViewTube Landscape</small>
        {:else if remote}<small>{id.startsWith("site:") ? "Website" : "Tablet app"}</small>{/if}
      </span></span>
      <span class="acts">
        {#if remote && brand}
          <button class="signin-toggle" aria-expanded={signing === id} aria-label="Sign in to {name}"
            onclick={() => (signing = signing === id ? "" : id)}>{signing === id ? "Close" : "Sign in"}</button>
        {/if}
        {#if included}
          <button class="mini" disabled={prefs.dock.indexOf(id) === 0} aria-label="Move {name} earlier" onclick={() => earlier(prefs.dock, prefs.dock.indexOf(id))}><Icon name="up" size="1.1rem" /></button>
          <button class="mini remove" aria-label="Remove {name}" onclick={() => { signing = ""; toggle(prefs.dock, id); }}><Icon name="minus" size="1.15rem" /></button>
        {:else}
          <button class="mini include" aria-label="Add {name}" onclick={() => { signing = ""; toggle(prefs.dock, id); }}><Icon name="plus" size="1.15rem" /></button>
        {/if}
      </span>
      {#if remote && brand && signing === id}
        <div class="sign-area"><SignIn id={destination} {brand} {name} website={destination.startsWith("site:")} /></div>
      {/if}
    {/snippet}
    <div class="group"><span class="label">In the dock</span>
      <div class="section">{#each prefs.dock.filter((id) => allApps.some((a) => a.id === id)) as id (id)}
        <div class="item dockrow" animate:flip={movement}>{@render dockRow(id, allApps.find(a => a.id === id)?.name ?? id, true)}</div>
      {/each}</div>
    </div>
    {#if allApps.some(a => !prefs.dock.includes(a.id))}
      <div class="group"><span class="label">Other apps</span>
        <div class="section">{#each allApps.filter((a) => !prefs.dock.includes(a.id)) as a (a.id)}
          <div class="item dockrow">{@render dockRow(a.id, a.name, false)}</div>
        {/each}</div>
      </div>
    {/if}
  {:else if page === "standby"}
    <div class="preview"><FaceView {face} now={clock.now} /></div>
    <div class="section">
      <div class="item"><span>Starts after</span><div class="segments">{#each IDLE as [s, name] (s)}<button aria-pressed={prefs.idleSeconds === s} onclick={() => set(() => (prefs.idleSeconds = s))}>{name}</button>{/each}</div></div>
    {#if !remote}  <button class="item" onclick={() => { ui.settings = null; ui.standby = true; }}><span>Show it now</span><span class="value">Tap the screen to come back</span></button>{/if}
    </div>
    <div class="group"><span class="label">Face</span>
      <div class="chips">{#each standbyFaces as f (f.id)}<button aria-pressed={f.id === face.id} onclick={() => set(() => (prefs.face = f.id))}>{f.name}</button>{/each}</div>
    </div>
    {#if face.color}<div class="group"><span class="label">Color</span><div class="swatches">{#each TINTS as t (t.id)}<button class="swatch" style={tintStyle(t)} aria-label={t.name} aria-pressed={t.id === (mine?.tint ?? prefs.tint)} onclick={() => edit((f) => (f.tint = t.id))}></button>{/each}</div></div>{/if}
    {#if face.font}<div class="group"><span class="label">Typeface</span><div class="chips"><button aria-pressed={!mine?.font} onclick={() => edit((f) => delete f.font)}>Original</button>{#each FACE_FONTS as t (t.id)}<button aria-pressed={mine?.font === t.id} style="font-family: {t.stack}" onclick={() => edit((f) => (f.font = t.id))}>{t.name}</button>{/each}</div></div>{/if}
    {#if face.art}
      <div class="section">
        {#each face.choices ?? [] as c (c.id)}
          {#if showArtChoice(c.id)}
            <div class="item"><span>{c.name}</span>
              <Dropdown label={c.name} value={mine?.options[c.id] ?? c.initial} options={c.values} change={id => edit(f => (f.options[c.id] = id))} />
            </div>
            {#if c.id === "size" && artLayout === "canvas"}
              <p class="canvas-note">Keeps the whole painting in view and fills the edges with its colors.</p>
            {/if}
          {/if}
        {/each}
      </div>
    {:else}
    {#each face.choices ?? [] as c (c.id)}<div class="group"><span class="label">{c.name}</span><div class="chips">{#each c.values as value (value.id)}<button aria-pressed={(mine?.options[c.id] ?? c.initial) === value.id} onclick={() => edit((f) => (f.options[c.id] = value.id))}>{value.name}</button>{/each}</div></div>{/each}
    {/if}
  {:else if page === "weather"}
    <div class="section"><div class="item"><span>Town</span><span class="value">{prefs.place?.name ?? "Not chosen"}</span></div></div>
    <form class="row" onsubmit={(e) => { e.preventDefault(); void search(); }}><input type="text" placeholder="Type your town" bind:value={town} /><button class="plain">Find</button></form>
    {#if note}<p>{note}</p>{/if}
    {#if found.length}<div class="section">{#each found as f (f.latitude + "," + f.longitude)}<button class="item" onclick={() => { set(() => (prefs.place = { name: f.name, latitude: f.latitude, longitude: f.longitude })); found = []; void refreshWeather(); }}><span>{f.name}</span><span class="value">{[f.admin1, f.country].filter(Boolean).join(", ")}</span></button>{/each}</div>{/if}
    <p>Your town is sent to Open-Meteo, a free weather service.</p>
{/if}

<style>
  .catalog-toggle {display:flex;align-items:center;gap:.65rem;padding:1rem;background:linear-gradient(115deg,#256254,#183654);border-radius:1rem;font-weight:600}
  .catalog-toggle span {margin-left:auto;color:#b5ffe6;font-size:.9rem}
  .item.dockrow { display: grid; grid-template-columns: minmax(0, 1fr) auto; gap: .5rem; }
  .appname { overflow-wrap: anywhere; }
  .appname small { display: block; margin-top: .08rem; font-weight: 400; font-size: .78rem; color: var(--label-2); }
  .signin-toggle { border-radius: 2rem; background: #0a84ff20; color: #72bdff; font-size: .9rem; font-weight: 600; min-height: 2.4rem; padding: 0 1rem; }
  .signin-toggle:hover, .signin-toggle[aria-expanded=true] { background: #0a84ff3b; color: #ade0ff; }
  .sign-area { grid-column: 1/-1; margin: 0 -.95rem -.5rem; }
  @media (max-width: 759px) {
    .item.dockrow { padding-inline: .6rem; }
    .dockrow .app, .dockrow .acts { gap: .4rem; }
    .dockrow .mini { width: 2.3rem; height: 2.3rem; }
    .sign-area { margin-inline: -.6rem; }
    .signin-toggle { padding: 0 .65rem; }
  }
  @media (max-width: 359px) {
    .dockrow .app { grid-column: 1/-1; grid-row: 1; padding-right: 5rem; }
    .dockrow .acts { display: contents; }
    .dockrow .signin-toggle { grid-column: 2; grid-row: 1; justify-self: end; }
    .dockrow .mini { justify-self: end; }
    .dockrow .mini:first-child, .dockrow .mini:nth-child(2) { grid-column: 1; }
    .dockrow .mini.include { grid-column: 2; }
  }
</style>
