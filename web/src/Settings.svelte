<script lang="ts">
  // Settings, laid out like a tablet's: sections on the left, the chosen one on the right.
  import { CHARACTERS } from "../../shared/characters";
  import Avatar from "./lib/Avatar.svelte";
  import { keepPeople, me, people } from "./lib/people.svelte";
  import { companion, connect, disconnect } from "./lib/sync.svelte";
  import AppIcon from "./lib/AppIcon.svelte";
  import { clock } from "./lib/clock.svelte";
  import Icon, { type IconName } from "./lib/Icon.svelte";
  import { bluetooth, native, type AppInfo, type Heart } from "./lib/native";
  import Sheet from "./lib/Sheet.svelte";
  import { SITES } from "./lib/sites";
  import { findPlaces, prefs, refreshWeather, removePerson, save, session, ui, WIDGETS, type Page, type WidgetId } from "./lib/store.svelte";
  import { PATTERNS, TINTS, tintById, tintStyle } from "./lib/wallpapers";
  import { standbyFaces } from "./standby/faces";
  import FaceView from "./standby/FaceView.svelte";
  import { FACE_FONTS } from "./standby/fonts";

  let { apps, pulse }: { apps: AppInfo[]; pulse: Heart } = $props();

  const PAGES: { id: Page; name: string; icon: IconName; color: string }[] = [
    { id: "look", name: "Wallpaper & Glass", icon: "sparkle", color: "#5e5ce6" },
    { id: "widgets", name: "Widgets", icon: "grid", color: "#0a84ff" },
    { id: "goals", name: "Goals & Streaks", icon: "flame", color: "#ff6a1f" },
    { id: "dock", name: "Dock & Apps", icon: "dock", color: "#30a46c" },
    { id: "standby", name: "Clock & Screensaver", icon: "clock", color: "#1c1c1e" },
    { id: "sound", name: "Bluetooth", icon: "bluetooth", color: "#0a84ff" },
    { id: "heart", name: "Heart Rate", icon: "heart", color: "#ff375f" },
    { id: "weather", name: "Weather", icon: "sun", color: "#40a8e0" },
    { id: "companion", name: "Companion", icon: "sync", color: "#30b0c7" },
    { id: "about", name: "Tablet", icon: "tablet", color: "#8e8e93" },
  ];
  const GLASS = ["clear", "standard", "frosted", "dark"];
  const IDLE = [[0, "Never"], [60, "1 min"], [300, "5 min"], [900, "15 min"], [1800, "30 min"]] as const;

  let sure = $state(false);
  let page = $derived(ui.settings);
  function set(change: () => void) { change(); save(); }
  function toggle<T>(list: T[], item: T) { const i = list.indexOf(item); if (i < 0) list.push(item); else list.splice(i, 1); save(); }
  function earlier<T>(list: T[], i: number) { if (i > 0) { [list[i - 1], list[i]] = [list[i]!, list[i - 1]!]; save(); } }

  let face = $derived(standbyFaces.find((f) => f.id === prefs.face) ?? standbyFaces[0]!);
  let mine = $derived(prefs.faces[face.id]);
  function edit(change: (f: NonNullable<typeof mine>) => void) { set(() => { prefs.faces[face.id] ??= { options: {} }; change(prefs.faces[face.id]!); }); }

  let radio = $state(bluetooth());
  let busy = $state("");
  $effect(() => {
    if (page !== "sound") return;
    const t = setInterval(() => { radio = bluetooth(); if (radio.devices.find((d) => d.id === busy)?.connected) busy = ""; }, 1000);
    return () => clearInterval(t);
  });
  function audioConnect(id: string, on: boolean) {
    busy = on ? id : "";
    if (!native.connect(id, on)) { busy = ""; native.openSystem("bluetooth"); }
    if (on) setTimeout(() => { if (busy === id) busy = ""; }, 12000);
  }

  let address = $state(companion.url.replace("http://", ""));
  let code = $state("");
  let pairing = $state(false);
  let said = $state<string | null>(null);
  async function pair() { pairing = true; said = await connect(address, code); pairing = false; code = ""; }

  let town = $state("");
  let found = $state<Awaited<ReturnType<typeof findPlaces>>>([]);
  let note = $state("");
  async function search() {
    note = "";
    try { found = await findPlaces(town); if (!found.length) note = "No town by that name."; } catch { note = "Could not reach the weather service."; }
  }
  const allApps = $derived([...Object.entries(SITES).map(([id, s]) => ({ id, name: s.name })), ...apps]);
  const HEART = { off: "Off", searching: "Looking for your band…", connecting: "Connecting…", live: "Connected", blocked: "Needs permission, or Location is off" };
</script>

<Sheet title="Settings" wide onclose={() => (ui.settings = null)}>
  <div class="split">
    <aside>
      <button class="who" class:chosen={page === "profile"} onclick={() => { sure = false; ui.settings = "profile"; }}><Avatar person={me()} size="2.75rem" /><span><b>{me().name}</b>Profile</span></button>
      {#each PAGES as p (p.id)}
        <button class:chosen={p.id === page} onclick={() => (ui.settings = p.id)}><span class="badge" style="background-color: {p.color}"><Icon name={p.icon} size="1.15rem" /></span>{p.name}</button>
      {/each}
    </aside>
    {#key page}
    <main>
      {#if page === "profile"}
        <div class="section">
          <div class="item"><span>Name</span><input type="text" maxlength="20" value={me().name} onchange={(e) => { const n = e.currentTarget.value.trim(); if (n) { me().name = n; keepPeople(); } else e.currentTarget.value = me().name; }} /></div>
          <button class="item" disabled={session.active} onclick={() => { ui.settings = null; people.choosing = true; }}><span>Switch or add a person</span><span class="value">{session.active ? "After this workout" : `${people.list.length} on this tablet`}</span></button>
        </div>
        <div class="group"><span class="label">Picture</span>
          <div class="faces">
            <button aria-label="My initial" aria-pressed={!me().avatar} onclick={() => { delete me().avatar; keepPeople(); }}><Avatar person={{ id: me().id, name: me().name }} size="4rem" /></button>
            {#each CHARACTERS as c (c.id)}<button aria-label={c.name} aria-pressed={me().avatar === `art:${c.id}`} onclick={() => { me().avatar = `art:${c.id}`; keepPeople(); }}><Avatar person={{ id: c.id, name: c.name, avatar: `art:${c.id}` }} size="4rem" /></button>{/each}
          </div>
        </div>
        {#if people.list.length > 1}
          <div class="section"><button class="item danger" disabled={session.active} onclick={() => { if (sure) { removePerson(people.current); sure = false; } else sure = true; }}><span>{sure ? `Tap again to delete ${me().name} and every workout` : `Delete ${me().name}`}</span></button></div>
        {/if}
        <p>Each person has their own look, widgets, goals, streaks, workouts and heart rate band. Audible, Spotify and Peloton stay signed in to one account for everyone.</p>
      {:else if page === "look"}
        <div class="group">
          <span class="label">Color</span>
          <div class="swatches">{#each TINTS as t (t.id)}<button class="swatch" style={tintStyle(t)} aria-label={t.name} aria-pressed={t.id === prefs.tint} onclick={() => set(() => (prefs.tint = t.id))}></button>{/each}</div>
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
            {#each prefs.widgets as id, i (id)}<div class="item"><span>{WIDGETS.find((w) => w.id === id)?.name}</span><span class="acts"><button class="mini" disabled={i === 0} aria-label="Move left" onclick={() => earlier(prefs.widgets, i)}><Icon name="up" size="1.1rem" /></button><button class="switch on" aria-label="Remove" onclick={() => toggle(prefs.widgets, id)}></button></span></div>{/each}
          </div>
        </div>
        {#if prefs.widgets.length < WIDGETS.length}
          <div class="group"><span class="label">More widgets</span>
            <div class="section">{#each WIDGETS.filter((w) => !prefs.widgets.includes(w.id)) as w (w.id)}<div class="item"><span>{w.name}</span><button class="switch" aria-label="Add {w.name}" onclick={() => toggle<WidgetId>(prefs.widgets, w.id)}></button></div>{/each}</div>
          </div>
        {/if}
      {:else if page === "goals"}
        <div class="pulse goal">{prefs.goal}<small>minutes a week</small></div>
        <div class="row">{#each [-30, -10, 10, 30] as n (n)}<button class="plain" onclick={() => set(() => (prefs.goal = Math.min(1500, Math.max(10, prefs.goal + n))))}>{n > 0 ? "+" : "−"}{Math.abs(n)}</button>{/each}</div>
        <div class="section">
          <div class="item"><span>Streak counts</span><div class="segments"><button aria-pressed={prefs.streak === "days"} onclick={() => set(() => (prefs.streak = "days"))}>Days in a row</button><button aria-pressed={prefs.streak === "weeks"} onclick={() => set(() => (prefs.streak = "weeks"))}>Weeks at goal</button></div></div>
          <button class="item" onclick={() => { ui.settings = null; ui.activity = true; }}><span>See past workouts</span></button>
        </div>
        <p>Weeks start on Monday. Weeks at goal leaves room for rest days. Workouts are kept only on this tablet.</p>
      {:else if page === "dock"}
        <div class="group"><span class="label">In the dock</span>
          <div class="section">{#each prefs.dock.filter((id) => allApps.some((a) => a.id === id)) as id (id)}<div class="item"><span class="app"><AppIcon {id} size="2.25rem" />{allApps.find((a) => a.id === id)?.name}</span><span class="acts"><button class="mini" disabled={prefs.dock.indexOf(id) === 0} aria-label="Move left" onclick={() => earlier(prefs.dock, prefs.dock.indexOf(id))}><Icon name="up" size="1.1rem" /></button><button class="switch on" aria-label="Remove" onclick={() => toggle(prefs.dock, id)}></button></span></div>{/each}</div>
        </div>
        <div class="group"><span class="label">Other apps</span>
          <div class="section">{#each allApps.filter((a) => !prefs.dock.includes(a.id)) as a (a.id)}<div class="item"><span class="app"><AppIcon id={a.id} size="2.25rem" />{a.name}</span><button class="switch" aria-label="Add {a.name}" onclick={() => toggle(prefs.dock, a.id)}></button></div>{/each}</div>
        </div>
      {:else if page === "standby"}
        <div class="preview"><FaceView {face} now={clock.now} /></div>
        <div class="section">
          <div class="item"><span>Starts after</span><div class="segments">{#each IDLE as [s, name] (s)}<button aria-pressed={prefs.idleSeconds === s} onclick={() => set(() => (prefs.idleSeconds = s))}>{name}</button>{/each}</div></div>
          <button class="item" onclick={() => { ui.settings = null; ui.standby = true; }}><span>Show it now</span><span class="value">Tap the screen to come back</span></button>
        </div>
        <div class="group"><span class="label">Face</span>
          <div class="chips">{#each standbyFaces as f (f.id)}<button aria-pressed={f.id === face.id} onclick={() => set(() => (prefs.face = f.id))}>{f.name}</button>{/each}</div>
        </div>
        {#if face.color}<div class="group"><span class="label">Color</span><div class="swatches">{#each TINTS as t (t.id)}<button class="swatch" style={tintStyle(t)} aria-label={t.name} aria-pressed={t.id === (mine?.tint ?? prefs.tint)} onclick={() => edit((f) => (f.tint = t.id))}></button>{/each}</div></div>{/if}
        {#if face.font}<div class="group"><span class="label">Typeface</span><div class="chips"><button aria-pressed={!mine?.font} onclick={() => edit((f) => delete f.font)}>Original</button>{#each FACE_FONTS as t (t.id)}<button aria-pressed={mine?.font === t.id} style="font-family: {t.stack}" onclick={() => edit((f) => (f.font = t.id))}>{t.name}</button>{/each}</div></div>{/if}
        {#each face.choices ?? [] as c (c.id)}<div class="group"><span class="label">{c.name}</span><div class="chips">{#each c.values as value (value.id)}<button aria-pressed={(mine?.options[c.id] ?? c.initial) === value.id} onclick={() => edit((f) => (f.options[c.id] = value.id))}>{value.name}</button>{/each}</div></div>{/each}
      {:else if page === "sound"}
        {#if !radio.on}<p>Bluetooth is off.</p>{/if}
        <div class="group"><span class="label">My devices</span>
          <div class="section">
            {#each radio.devices as d (d.id)}<button class="item" disabled={!d.audio} onclick={() => audioConnect(d.id, !d.connected)}><span>{d.name}</span><span class="value" class:good={d.connected}>{d.connected ? "Connected" : busy === d.id ? "Connecting…" : d.audio ? "Tap to connect" : "Not headphones"}</span></button>{:else}<div class="item">Nothing paired yet</div>{/each}
          </div>
        </div>
        <div class="section"><button class="item" onclick={() => native.openSystem("bluetooth")}><span>Pair something new</span><span class="value">Opens the tablet's own page</span></button></div>
        <p>Headphones play from one place at a time: this screen, or your phone.</p>
      {:else if page === "heart"}
        <div class="pulse">{pulse.state === "live" && pulse.bpm ? pulse.bpm : "--"}<small>BPM</small></div>
        <div class="section">
          <div class="item"><span>Show my heart rate</span><button class="switch" class:on={pulse.state !== "off"} aria-label="Heart rate" onclick={() => native.heartOn(pulse.state === "off")}></button></div>
          <div class="item"><span>{pulse.name || "Band"}</span><span class="value" class:good={pulse.state === "live"}>{HEART[pulse.state]}</span></div>
          {#if pulse.state === "blocked"}<button class="item" onclick={() => native.openSystem("location")}><span>Turn on Location</span><span class="value">Android needs it to look for Bluetooth bands</span></button>{/if}
        </div>
        {#if pulse.chosen}
          <div class="section"><button class="item" onclick={() => native.heartPick("")}><span>Use a different band</span></button></div>
        {:else if pulse.state === "searching"}
          <div class="group"><span class="label">Which one is yours?</span>
            <div class="section">{#each Object.entries(pulse.found) as [id, name] (id)}<button class="item" onclick={() => native.heartPick(id)}><span>{name}</span><span class="value">Tap to use</span></button>{:else}<div class="item"><span class="value">Looking nearby…</span></div>{/each}</div>
          </div>
        {/if}
        <div class="group"><span class="label">Getting your band ready</span>
          <div class="section">
            <div class="item"><span>WHOOP</span><span class="value">Turn on HR Broadcast in the WHOOP app</span></div>
            <div class="item"><span>Garmin</span><span class="value">Turn on Broadcast Heart Rate on the watch</span></div>
            <div class="item"><span>Peloton band, chest straps</span><span class="value">Just put it on</span></div>
            <div class="item"><span>Apple Watch</span><span class="value">Needs an iPhone app that broadcasts heart rate</span></div>
          </div>
        </div>
        <p>Each saved workout keeps your average and highest heart rate, only on this tablet.</p>
      {:else if page === "weather"}
        <div class="section"><div class="item"><span>Town</span><span class="value">{prefs.place?.name ?? "Not chosen"}</span></div></div>
        <form class="row" onsubmit={(e) => { e.preventDefault(); void search(); }}><input type="text" placeholder="Type your town" bind:value={town} /><button class="plain">Find</button></form>
        {#if note}<p>{note}</p>{/if}
        {#if found.length}<div class="section">{#each found as f (f.latitude + "," + f.longitude)}<button class="item" onclick={() => { set(() => (prefs.place = { name: f.name, latitude: f.latitude, longitude: f.longitude })); found = []; void refreshWeather(); }}><span>{f.name}</span><span class="value">{[f.admin1, f.country].filter(Boolean).join(", ")}</span></button>{/each}</div>{/if}
        <p>Your town is sent to Open-Meteo, a free weather service.</p>
      {:else if page === "companion"}
        {#if companion.key}
          <div class="section">
            <div class="item"><span>{companion.url.replace("http://", "")}</span><span class="value" class:good={!companion.trouble}>{companion.trouble ? "Not in step" : companion.last ? `In step at ${new Date(companion.last).toLocaleTimeString(undefined, { hour: "numeric", minute: "2-digit" })}` : "Connecting…"}</span></div>
            <button class="item danger" onclick={disconnect}><span>Disconnect</span></button>
          </div>
          {#if companion.trouble}<p>{companion.trouble}</p>{/if}
        {:else}
          <form class="row" onsubmit={(e) => { e.preventDefault(); void pair(); }}><input type="text" placeholder="Address, like 192.168.1.20" autocapitalize="off" bind:value={address} /><input class="code" type="text" inputmode="numeric" maxlength="6" placeholder="Code" bind:value={code} /><button class="plain" disabled={pairing || !address.trim() || code.trim().length !== 6}>{pairing ? "Trying…" : "Connect"}</button></form>
          {#if said}<p>{said}</p>{/if}
        {/if}
        <p>The companion is a small server you run at home. It keeps a copy of everyone's workouts and shows them on your phone. In the companion, open Settings, Tablets to get a code.</p>
      {:else if page === "about"}
        <div class="section">
          <button class="item" onclick={() => native.openSystem("wifi")}><span>Wi-Fi</span><span class="value">Opens the tablet's own page</span></button>
          <button class="item" onclick={() => native.openSystem("sound")}><span>Sound</span><span class="value">Opens the tablet's own page</span></button>
          <button class="item" onclick={() => native.openSystem("all")}><span>All tablet settings</span><span class="value">Opens the tablet's own page</span></button>
        </div>
      {/if}
    </main>
    {/key}
  </div>
</Sheet>

<style>
  .split { flex: 1; min-height: 0; display: grid; grid-template-columns: 17rem 1fr; gap: 1.5rem; }
  aside { display: flex; flex-direction: column; gap: 0.25rem; overflow-y: auto; scrollbar-width: none; }
  aside button { display: flex; align-items: center; gap: 0.8rem; min-height: 3.25rem; padding: 0 0.8rem; border-radius: 0.9rem; background: none; font-size: 1.0625rem; font-weight: 500; text-align: left; flex-shrink: 0; }
  aside .chosen { background: var(--accent); }
  aside .who { min-height: 4rem; margin-bottom: 0.4rem; }
  .who span:last-child { display: flex; flex-direction: column; font-size: 0.875rem; font-weight: 400; color: var(--label-2); }
  .who b { font-size: 1.125rem; color: #fff; }
  .faces { display: flex; flex-wrap: wrap; gap: 0.9rem; padding: 0.4rem; }
  .faces button { padding: 0; background: none; border-radius: 50%; }
  .faces [aria-pressed="true"] :global(.avatar) { outline: 2.5px solid #fff; outline-offset: 3px; }
  .badge { display: flex; align-items: center; justify-content: center; width: 2rem; height: 2rem; border-radius: 0.55rem; background-image: linear-gradient(rgba(255, 255, 255, 0.24), rgba(255, 255, 255, 0)); box-shadow: inset 0 0 0 0.5px rgba(255, 255, 255, 0.28), inset 0 1px 0 rgba(255, 255, 255, 0.3); }
  main { min-width: 0; overflow-y: auto; scrollbar-width: none; display: flex; flex-direction: column; gap: 1.2rem; padding: 0.3rem 0.3rem 1rem; animation: fade-in 200ms ease-out; }
  main > * { flex-shrink: 0; }
  .section { flex-shrink: 0; overflow: hidden; border-radius: 1rem; background: rgba(120, 120, 128, 0.14); }
  .item { box-sizing: border-box; width: 100%; min-height: 3.5rem; padding: 0.5rem 0.95rem; display: flex; align-items: center; justify-content: space-between; gap: 1rem; background: none; text-align: left; font-size: 1.0625rem; font-weight: 500; }
  .item + .item { box-shadow: inset 0 0.5px 0 rgba(255, 255, 255, 0.12); }
  button.item:active { background: rgba(120, 120, 128, 0.2); }
  .item .segments { flex: 0 1 70%; }
  .value { font-size: 0.9375rem; font-weight: 400; color: var(--label-2); }
  .good { color: var(--green); }
  .app, .acts { display: flex; align-items: center; gap: 0.8rem; }
  .mini { width: 2.75rem; height: 2.75rem; display: flex; align-items: center; justify-content: center; border-radius: 50%; background: var(--fill); }
  .mini:disabled { opacity: 0.25; }
  .switch { position: relative; width: 3.4rem; height: 2.1rem; flex-shrink: 0; border-radius: 999px; background: rgba(120, 120, 128, 0.4); transition: background 200ms ease; }
  .switch::before { content: ""; position: absolute; inset: -0.6rem; }
  .switch::after { content: ""; position: absolute; top: 0.15rem; left: 0.15rem; width: 1.8rem; height: 1.8rem; border-radius: 50%; background: #fff; box-shadow: 0 0.15rem 0.4rem rgba(0, 0, 0, 0.3); transition: transform 220ms var(--ease-out); }
  .switch.on { background: var(--green); }
  .switch.on::after { transform: translateX(1.3rem); }
  .grid { display: grid; grid-template-columns: repeat(5, 1fr); gap: 0.9rem 0.75rem; padding: 0.3rem; }
  .choice { padding: 0; background: none; display: flex; flex-direction: column; align-items: center; gap: 0.4rem; font-size: 0.875rem; color: var(--label-2); }
  .thumb { width: 100%; aspect-ratio: 1.6; border-radius: 0.8rem; }
  .choice[aria-pressed="true"] { color: #fff; font-weight: 600; }
  .choice[aria-pressed="true"] .thumb { box-shadow: 0 0 0 2.5px rgb(30, 30, 37), 0 0 0 4.5px #fff; }
  .chips { display: flex; flex-wrap: wrap; gap: 0.5rem; }
  .chips button { min-height: 2.75rem; padding: 0 1.05rem; border-radius: 0.8rem; background: var(--fill); font-size: 1rem; font-weight: 500; }
  .chips button[aria-pressed="true"] { background: #fff; color: #1c1c1e; }
  .preview { width: 26rem; aspect-ratio: 16 / 9; align-self: center; border-radius: 1.2rem; overflow: hidden; box-shadow: 0 0 0 1px var(--hairline); }
  .pulse { text-align: center; font-family: var(--font-rounded); font-size: 6rem; font-weight: 600; line-height: 1.1; color: #ff375f; }
  .goal { color: #fff; }
  .pulse small { margin-left: 0.5rem; font-size: 1.3rem; color: var(--label-2); }
  p { margin: 0; padding: 0 0.3rem; font-size: 0.9375rem; line-height: 1.45; color: var(--label-2); }
  form input { flex: 3; min-width: 0; }
  form .code { flex: 1; }
</style>
