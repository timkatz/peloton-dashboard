<script lang="ts">
  // Settings, laid out like a tablet's: sections on the left, the chosen one on the right.
  import { CHARACTERS } from "../../shared/characters";
  import Avatar from "./lib/Avatar.svelte";
  import { keepPeople, me, people } from "./lib/people.svelte";
  import { companion, connect, disconnect } from "./lib/sync.svelte";
  import Icon, { type IconName } from "./lib/Icon.svelte";
  import { bluetooth, isTablet, isTread, justRunStatus, justRunValues, justRunWaiting, native, type AppInfo, type Heart } from "./lib/native";
  import "./lib/settings.css";
  import Personal from "./Personal.svelte";
  import ShareDashboard from "./ShareDashboard.svelte";
  import Telemetry from "./Telemetry.svelte";
  import PhotoCrop from "./lib/PhotoCrop.svelte";
  import { toDataURL } from "./lib/photo";
  import Sheet from "./lib/Sheet.svelte";
  import { supportsDetection, prefs, removePerson, save, session, ui, type Page } from "./lib/store.svelte";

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

  let sure = $state(false);
  let cropFile = $state<File | null>(null);
  function choosePhoto(e: Event) { const i = e.currentTarget as HTMLInputElement; if (i.files?.[0]) cropFile = i.files[0]; i.value = ""; }
  async function usePhoto(blob: Blob) { me().photo = await toDataURL(blob); keepPeople(); cropFile = null; }
  let page = $derived(ui.settings);
  let reader = $state(justRunStatus());
  $effect(() => {
    if (page !== "about" || !isTablet || !isTread || ui.away) {
      reader = { connected: false, enabled: false };
      return;
    }
    reader = justRunStatus();
    const timer = setInterval(() => { reader = justRunStatus(); }, 1000);
    return () => clearInterval(timer);
  });
  function set(change: () => void) { change(); save(); }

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

  const HEART = { off: "Off", searching: "Looking for your band…", connecting: "Connecting…", live: "Connected", blocked: "Needs permission, or Location is off", bluetooth: "Waiting for Bluetooth" };
</script>

<Sheet title="Settings" wide onclose={() => (ui.settings = null)}>
  {#if cropFile}<div class="cropover"><PhotoCrop file={cropFile} onuse={usePhoto} oncancel={() => (cropFile = null)} /></div>{/if}
  <div class="split">
    <aside>
      <button class="who" class:chosen={page === "profile"} onclick={() => { sure = false; ui.settings = "profile"; }}><Avatar person={me()} size="2.75rem" /><span><b>{me().name}</b>Profile</span></button>
      {#each PAGES as p (p.id)}
        <button class:chosen={p.id === page} onclick={() => (ui.settings = p.id)}><span class="badge" style="background-color: {p.color}"><Icon name={p.icon} size="1.15rem" /></span>{p.name}</button>
      {/each}
    </aside>
    {#key page}
    <main class="set">
      {#if page === "profile"}
        <div class="section">
          <div class="item"><span>Name</span><input type="text" maxlength="20" value={me().name} onchange={(e) => { const n = e.currentTarget.value.trim(); if (n) { me().name = n; keepPeople(); } else e.currentTarget.value = me().name; }} /></div>
          <button class="item" disabled={session.active} onclick={() => { ui.settings = null; people.choosing = true; }}><span>Switch or add a person</span><span class="value">{session.active ? "After this workout" : `${people.list.length} on this tablet`}</span></button>
        </div>
        {#if supportsDetection}
          <div class="section">
            <div class="item"><span>Hands-free recording</span>
              <button class="switch" role="switch" aria-label="Hands-free recording" aria-checked={prefs.handsFree}
                disabled={session.active} onclick={() => set(() => prefs.handsFree = !prefs.handsFree)}></button>
            </div>
          </div>
          <p>On this Tread only. With {me().name} selected, Stride listens for speed and distance from Peloton, even while another app is open. It saves after a measured stop and two minutes without progress. If no readings arrive, use Start walk or Start run instead.</p>
        {/if}
        <div class="group"><span class="label">Picture</span>
          <div class="section">
            <label class="item blue"><span>{me().photo ? "Change photo" : "Upload a photo"}</span><input class="file" type="file" accept="image/*" onchange={choosePhoto} /></label>
            {#if me().photo}<button class="item danger" onclick={() => { delete me().photo; keepPeople(); }}><span>Remove photo</span></button>{/if}
          </div>
          <div class="faces">
            <button aria-label="My initial" aria-pressed={!me().avatar && !me().photo} onclick={() => { delete me().avatar; delete me().photo; keepPeople(); }}><Avatar person={{ id: me().id, name: me().name }} size="4rem" /></button>
            {#each CHARACTERS as c (c.id)}<button aria-label={c.name} aria-pressed={!me().photo && me().avatar === `art:${c.id}`} onclick={() => { me().avatar = `art:${c.id}`; delete me().photo; keepPeople(); }}><Avatar person={{ id: c.id, name: c.name, avatar: `art:${c.id}` }} size="4rem" /></button>{/each}
          </div>
        </div>
        {#if people.list.length > 1}
          <div class="section"><button class="item danger" disabled={session.active} onclick={() => { if (sure) { removePerson(people.current); sure = false; } else sure = true; }}><span>{sure ? `Tap again to delete ${me().name} and every workout` : `Delete ${me().name}`}</span></button></div>
        {/if}
        <p>Each person has their own look, widgets, goals, streaks, workouts and heart rate band. Audible, Spotify and Peloton stay signed in to one account for everyone.</p>
      {:else if page === "look" || page === "widgets" || page === "dock" || page === "standby" || page === "weather"}
        <Personal {page} {apps} />
      {:else if page === "goals"}
        <div class="pulse goal">{prefs.goal}<small>minutes a week</small></div>
        <div class="row">{#each [-30, -10, 10, 30] as n (n)}<button class="plain" onclick={() => set(() => (prefs.goal = Math.min(1500, Math.max(10, prefs.goal + n))))}>{n > 0 ? "+" : "−"}{Math.abs(n)}</button>{/each}</div>
        <div class="section">
          <div class="item"><span>Streak counts</span><div class="segments"><button aria-pressed={prefs.streak === "days"} onclick={() => set(() => (prefs.streak = "days"))}>Days in a row</button><button aria-pressed={prefs.streak === "weeks"} onclick={() => set(() => (prefs.streak = "weeks"))}>Weeks at goal</button></div></div>
          <button class="item" onclick={() => { ui.settings = null; ui.activity = true; }}><span>See past workouts</span></button>
        </div>
        <p>Weeks start on Monday. Weeks at goal leaves room for rest days.</p>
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
          <div class="item"><span>Show my heart rate</span><button class="switch" role="switch" aria-checked={pulse.state !== "off"} aria-label="Heart rate" onclick={() => native.heartOn(pulse.state === "off")}></button></div>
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
        <p>Each saved workout keeps your average and highest heart rate.</p>
      {:else if page === "companion"}
        {#if companion.key}
          <div class="section">
            <div class="item"><span>{companion.url.replace("http://", "")}</span><span class="value" class:good={!companion.trouble}>{companion.trouble ? "Not in step" : companion.last ? `In step at ${new Date(companion.last).toLocaleTimeString(undefined, { hour: "numeric", minute: "2-digit" })}` : "Connecting…"}</span></div>
            <button class="item danger" onclick={disconnect}><span>Disconnect</span></button>
          </div>
          {#if companion.trouble}<p>{companion.trouble}</p>{/if}
          {#if isTablet && native.dashboardFrame}<ShareDashboard />{/if}
        {:else}
          <form class="row" onsubmit={(e) => { e.preventDefault(); void pair(); }}><input type="text" placeholder="Address, like 192.168.1.20" autocapitalize="off" bind:value={address} /><input class="code" type="text" inputmode="numeric" maxlength="6" placeholder="Code" bind:value={code} /><button class="plain" disabled={pairing || !address.trim() || code.trim().length !== 6}>{pairing ? "Trying…" : "Connect"}</button></form>
          {#if said}<p>{said}</p>{/if}
        {/if}
        <p>The companion is a small server you run at home. It keeps everyone's workouts and settings, and you can see and change them from your phone. In the companion, open Settings, Tablets to get a code.</p>
      {:else if page === "about"}
        {#if isTablet && isTread}
          {#if !ui.away && native.treadTelemetry}<Telemetry />{/if}
          <div class="section">
            <div class="item">Just Run reader <span class="value">{reader.enabled ? "Reading enabled" : reader.connected ? "Connected · reading off" : "Off"}</span></div>
            {#if reader.connected && !ui.away}
              {#if reader.registration}
                <div class="item">Display events <span class="value">{!reader.registration.windows ? "Incomplete" : reader.registration.viewIds ? "Registered with field IDs" : "Registered without field IDs"}</span></div>
                <div class="item">Announcement events <span class="value">{reader.registration.announcements ? "Registered" : "Not registered"}</span></div>
                <p class="canvas-note">Android reported these subscriptions when the reader connected. Peloton may omit values and announcements. Key status remains unknown.</p>
              {:else}
                <p class="canvas-note">Android’s event registration could not be verified.</p>
              {/if}
            {/if}
            {#if !ui.away && reader.enabled && reader.display}
              <p class="canvas-note"><b>Last Just Run display · {reader.display.age}s ago</b><br />{justRunValues(reader.display)}<br />{reader.display.speed ? "Speed may be a target. " : ""}Stride keeps these screen values out of sensor readings and workout totals.</p>
            {:else if !ui.away && reader.enabled}
              <p class="canvas-note">{reader.waiting === "expired" ? "Last Just Run display expired." : reader.waiting === "values" ? justRunWaiting(reader) : "Waiting for Just Run. The Peloton bar over Stride is outside the reader’s view."}</p>
            {/if}
            {#if !ui.away && reader.enabled && reader.checks}
              {@const checks = reader.checks}
              <p class="canvas-note">This session · {checks.readable} of {checks.scans} scans readable · {checks.bothLabels} with both labels · {checks.pairs} with speed and incline values</p>
            {/if}
            {#if !ui.away && reader.enabled && reader.keyNotice}
              <p class="canvas-note"><b>Peloton announced key {reader.keyNotice.event} · {reader.keyNotice.age}s ago</b><br />Current key status is unknown. Peloton may omit announcements.</p>
            {/if}
            <p class="canvas-note">Android accessibility access lets Stride read screen text. When you opt in, it checks Just Run for speed, incline, distance and safety key announcements. The last display and key notice stay in memory for up to a minute. Neither is saved or synced.</p>
            <p class="canvas-note">In Android, select “Stride Just Run reader”. Then choose “Data sources” → “Read Just Run” in workout details for each session. Pausing clears both and turns reading off.</p>
            <button class="item" disabled={session.active} onclick={() => native.openSystem("accessibility")}>
              <span>Android accessibility settings</span><span class="value">{session.active ? "Available after Finish" : "Manage access"}</span>
            </button>
          </div>
        {/if}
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
  .cropover { position: absolute; inset: 0; z-index: 3; display: grid; place-items: center; padding: 1.5rem; border-radius: inherit; background: var(--material); backdrop-filter: var(--material-blur); }
  .faces { display: flex; flex-wrap: wrap; gap: 0.9rem; padding: 0.4rem; }
  .faces button { padding: 0; background: none; border-radius: 50%; }
  .faces [aria-pressed="true"] :global(.avatar) { outline: 2.5px solid #fff; outline-offset: 3px; }
  .badge { display: flex; align-items: center; justify-content: center; width: 2rem; height: 2rem; border-radius: 0.55rem; background-image: linear-gradient(rgba(255, 255, 255, 0.24), rgba(255, 255, 255, 0)); box-shadow: inset 0 0 0 0.5px rgba(255, 255, 255, 0.28), inset 0 1px 0 rgba(255, 255, 255, 0.3); }
  main { min-width: 0; overflow-y: auto; scrollbar-width: none; display: flex; flex-direction: column; gap: 1.2rem; padding: 0.3rem 0.3rem 1rem; animation: fade-in 200ms ease-out; }
  .pulse { text-align: center; font-family: var(--font-rounded); font-size: 6rem; font-weight: 600; line-height: 1.1; color: #ff375f; }
  .goal { color: #fff; }
  .pulse small { margin-left: 0.5rem; font-size: 1.3rem; color: var(--label-2); }
  form .code { flex: 1; }
</style>
