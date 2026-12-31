<script lang="ts">
  import AppIcon from "./lib/AppIcon.svelte";
  import { clock } from "./lib/clock.svelte";
  import { dateText, timeText } from "./lib/format";
  import { hold } from "./lib/hold";
  import Icon from "./lib/Icon.svelte";
  import { heart, installed, native } from "./lib/native";
  import Settings from "./Settings.svelte";
  import { SITES } from "./lib/sites";
  import { elapsed, look, prefs, resetTimer, save, timer, toggleTimer, ui, weather } from "./lib/store.svelte";
  import { GROUPS, type Video } from "./lib/videos";
  import { tintStyle } from "./lib/wallpapers";
  import { standbyFaces } from "./standby/faces";
  import FaceView from "./standby/FaceView.svelte";

  let apps = $state(installed());
  let pulse = $state(heart());
  let current = $derived(look());
  let group = $derived(GROUPS[prefs.group] ?? GROUPS[0]!);
  let face = $derived(standbyFaces.find((f) => f.id === prefs.face) ?? standbyFaces[0]!);
  let docked = $derived(prefs.dock.filter((id) => id.startsWith("site:") || apps.some((a) => a.id === id)));
  let seconds = $derived(elapsed(clock.now));
  let timerText = $derived(
    (seconds >= 3600 ? `${Math.floor(seconds / 3600)}:${String(Math.floor(seconds / 60) % 60).padStart(2, "0")}` : `${Math.floor(seconds / 60)}`) + `:${String(seconds % 60).padStart(2, "0")}`,
  );

  // Idle: after a while with no touch, the chosen face takes over. Never behind a video or app.
  let touched = Date.now();
  window.addEventListener("pointerdown", () => (touched = Date.now()), true);
  window.dashAway = (away) => {
    ui.away = away;
    touched = Date.now();
    if (!away) apps = installed();
  };
  setInterval(() => {
    if (ui.away) return;
    pulse = heart();
    if (prefs.idleSeconds && !ui.standby && Date.now() - touched > prefs.idleSeconds * 1000) {
      ui.settings = null;
      ui.apps = false;
      ui.standby = true;
    }
  }, 1000);

  function open(id: string) {
    ui.apps = false;
    if (id.startsWith("site:")) native.openSite(SITES[id]!.url);
    else native.openApp(id);
  }
  function play(video: { id: string; title: string }) {
    prefs.last = { id: video.id, title: video.title };
    save();
    native.openVideo(video.id, video.title);
  }
  const nameOf = (id: string) => SITES[id]?.name ?? apps.find((a) => a.id === id)?.name ?? "";
  const picture = (v: Video) => `https://i.ytimg.com/vi/${v.id}/hq720.jpg`;
  const HEART_WORDS = { off: "Tap to connect", searching: "Looking for your band", connecting: "Connecting", live: "", blocked: "Tap to allow" };
</script>

<div class="screen wp-{current.pattern} glass-{prefs.glass}" style={tintStyle(current.tint)}>
  <header>
    <div class="time">{timeText(clock.now)}</div>
    <div class="date">
      {dateText(clock.now)}
      {#if weather.temperature !== null}<span>{weather.temperature}° {weather.condition}</span>{/if}
    </div>
  </header>

  <section class="widgets" style="--n: {prefs.widgets.length}">
    {#each prefs.widgets as id (id)}
      {#if id === "start"}
        <button class="tile on" onclick={() => native.openApp("com.peloton.activity")}>
          <Icon name="play" />
          <span class="tile-label"><span class="tile-name">{native.startLabel()}</span><span class="tile-state">Opens Peloton</span></span>
        </button>
      {:else if id === "heart"}
        <button class="tile" onclick={() => (ui.settings = "heart")}>
          {#if pulse.state === "live" && pulse.bpm}
            <span class="number">{pulse.bpm}<small>BPM</small></span>
            <span class="beat" style="animation-duration: {60 / pulse.bpm}s"><svg viewBox="0 0 24 24" width="1.5rem" height="1.5rem" fill="#ff375f"><path d="M12 21S3 15.2 3 8.9A4.9 4.9 0 0 1 12 6.200 4.900 4.900 0 0 1 21 8.900C21 15.200 12 21 12 21z" /></svg></span>
          {:else}
            <svg viewBox="0 0 24 24" width="2.300rem" height="2.300rem" fill="currentColor"><path d="M12 21S3 15.200 3 8.900A4.900 4.900 0 0 1 12 6.200 4.900 4.900 0 0 1 21 8.900C21 15.200 12 21 12 21z" /></svg>
            <span class="tile-label"><span class="tile-name">Heart rate</span><span class="tile-state">{pulse.state === "searching" && !pulse.chosen ? "Tap to pick your band" : HEART_WORDS[pulse.state]}</span></span>
          {/if}
        </button>
      {:else if id === "timer"}
        <div class="tile">
          <span class="number">{timerText}</span>
          <span class="buttons">
            <button class="round" aria-label={timer.on ? "Pause timer" : "Start timer"} onclick={toggleTimer}><Icon name={timer.on ? "pause" : "play"} size="1.5rem" /></button>
            {#if seconds}<button class="pill" onclick={resetTimer}>Reset</button>{/if}
          </span>
        </div>
      {:else if id === "weather"}
        <button class="tile" onclick={() => (ui.settings = "weather")}>
          {#if weather.temperature !== null}
            <span class="number">{weather.temperature}°</span>
            <span class="tile-label"><span class="tile-name">{weather.condition}</span><span class="tile-state">{prefs.place?.name}</span></span>
          {:else}
            <Icon name="sun" /><span class="tile-label"><span class="tile-name">Weather</span><span class="tile-state">Tap to choose your town</span></span>
          {/if}
        </button>
      {:else if id === "analog"}
        {@const m = clock.now.getMinutes() + clock.now.getSeconds() / 60}
        <button class="tile" aria-label="Clock faces" onclick={() => (ui.settings = "standby")}>
          <svg class="dial" viewBox="-50 -50 100 100" stroke="#fff" stroke-linecap="round">
            {#each Array(12) as _, i (i)}<line y1="-44" y2="-37" stroke-width="2.6" transform="rotate({i * 30})" />{/each}
            <line y2="-24" stroke-width="4.5" transform="rotate({(clock.now.getHours() % 12) * 30 + m / 2})" />
            <line y2="-36" stroke-width="3.2" transform="rotate({m * 6})" />
            <line y1="8" y2="-40" stroke="#ffd60a" stroke-width="1.2" transform="rotate({clock.now.getSeconds() * 6})" />
          </svg>
        </button>
      {:else if id === "date"}
        <div class="tile">
          <span class="tile-name red">{clock.now.toLocaleDateString(undefined, { weekday: "long" })}</span>
          <span class="number">{clock.now.getDate()}</span>
          <span class="tile-state">{clock.now.toLocaleDateString(undefined, { month: "long" })}</span>
        </div>
      {/if}
    {/each}
  </section>

  <section class="library">
    <nav>
      {#each GROUPS as g, i (g.name)}
        <button class="pill" class:chosen={g === group} onclick={() => { prefs.group = i; save(); }}>{g.name}</button>
      {/each}
      {#if prefs.last}
        {@const last = prefs.last}
        <button class="pill again" onclick={() => play(last)}><Icon name="play" size="0.9rem" />Resume {last.title}</button>
      {/if}
    </nav>
    {#key group}
      <div class="row">
        {#each group.videos as v (v.id)}
          <button class="card glass-edge" onclick={() => play(v)}>
            <img src={picture(v)} alt="" loading="lazy" />
            <span class="caption"><b>{v.title}</b>{v.length}</span>
          </button>
        {/each}
      </div>
    {/key}
  </section>

  <footer>
    <div class="dock glass-edge">
      {#each docked as id (id)}<button aria-label={nameOf(id)} onclick={() => open(id)}><AppIcon {id} /></button>{/each}
      <i></i>
      <button aria-label="All apps" onclick={() => (ui.apps = true)}><AppIcon id="all" /></button>
      <button aria-label="Settings" onclick={() => (ui.settings = "look")}><AppIcon id="settings" /></button>
    </div>
  </footer>

  {#if ui.apps}
    <!-- svelte-ignore a11y_click_events_have_key_events, a11y_no_static_element_interactions -->
    <div class="library-all" onclick={(e) => { if (e.target === e.currentTarget) ui.apps = false; }}>
      {#each [...Object.keys(SITES), ...apps.map((a) => a.id)] as id (id)}
        <button onclick={() => open(id)}><AppIcon {id} /><span>{nameOf(id)}</span></button>
      {/each}
      <button class="pill close" onclick={() => (ui.apps = false)}>Close</button>
    </div>
  {/if}
  {#if ui.settings}<Settings {apps} {pulse} />{/if}
  {#if ui.standby}
    <div class="standby" use:hold={{ onhold: () => { ui.standby = false; ui.settings = "standby"; }, ontap: () => (ui.standby = false) }}>
      <FaceView {face} now={clock.now} />
    </div>
  {/if}
</div>

<style>
  .screen { position: relative; box-sizing: border-box; height: 100%; padding: 1.5rem 2rem 1rem; display: flex; flex-direction: column; gap: 1.1rem; overflow: hidden; }
  header { display: flex; align-items: baseline; gap: 1.4rem; }
  .time { font-size: 5rem; line-height: 0.95; font-weight: 300; letter-spacing: -0.04em; font-variant-numeric: tabular-nums; }
  .date { display: flex; gap: 1.2rem; font-size: 1.35rem; font-weight: 500; color: var(--ink-2); }
  .widgets { display: grid; grid-template-columns: repeat(var(--n), minmax(0, 1fr)); gap: 1rem; height: 9.75rem; flex-shrink: 0; }
  .widgets:empty { display: none; }
  .number { font-family: var(--font-rounded); font-size: 3.1rem; line-height: 1; font-weight: 600; letter-spacing: -0.03em; font-variant-numeric: tabular-nums; }
  .number small { margin-left: 0.3rem; font-size: 1rem; letter-spacing: 0; color: var(--ink-2); }
  .buttons { display: flex; align-items: center; gap: 0.7rem; }
  .dial { height: 100%; }
  .red { color: #ff8078; }
  .beat { animation: beat ease-in-out infinite; }
  @keyframes beat { 15% { transform: scale(1.22); } 40% { transform: scale(1); } }
  .library { flex: 1; min-height: 0; display: flex; flex-direction: column; gap: 0.8rem; }
  nav { display: flex; gap: 0.6rem; }
  nav .pill { min-height: 2.75rem; padding: 0 1.2rem; font-size: 1.0625rem; font-weight: 600; }
  nav .chosen { background: var(--tile-on); color: var(--tint-ink); }
  .again { margin-left: auto; display: flex; align-items: center; gap: 0.5rem; }
  .row { flex: 1; min-height: 0; display: flex; gap: 1rem; margin: 0 -2rem; padding: 0 2rem; overflow-x: auto; scroll-snap-type: x proximity; scroll-padding: 2rem; scrollbar-width: none; animation: fade-in 260ms ease-out; }
  .card { position: relative; flex: 0 0 24.5rem; padding: 0; overflow: hidden; border-radius: var(--radius-tile); background: rgba(0, 0, 0, 0.3); box-shadow: var(--glass-shadow); scroll-snap-align: start; text-align: left; transition: transform 180ms var(--ease-out); }
  .card:active { transform: scale(0.97); }
  .card img { width: 100%; height: 100%; object-fit: cover; }
  .caption { position: absolute; inset: auto 0 0; padding: 2.6rem 1.2rem 0.95rem; display: flex; flex-direction: column; background: linear-gradient(transparent, rgba(0, 0, 0, 0.78)); font-size: 0.9375rem; color: var(--ink-2); }
  .caption b { font-size: 1.2rem; color: #fff; }
  footer { display: flex; justify-content: center; }
  .dock { position: relative; display: flex; align-items: center; gap: 0.95rem; padding: 0.7rem 0.95rem; border-radius: 1.9rem; background: var(--glass); backdrop-filter: var(--blur); box-shadow: var(--glass-rim), var(--glass-shadow); }
  .dock i { width: 1px; height: 2.75rem; background: rgba(255, 255, 255, 0.28); }
  .dock button, .library-all button { padding: 0; background: none; transition: transform 160ms cubic-bezier(0.3, 1.4, 0.5, 1); }
  .dock button:active, .library-all button:active { transform: scale(0.9); }
  .library-all { position: absolute; inset: 0; z-index: 4; padding: 4rem 6rem; display: flex; flex-wrap: wrap; align-content: center; justify-content: center; gap: 2.2rem 2.6rem; background: rgba(10, 10, 20, 0.62); backdrop-filter: blur(30px); animation: fade-in 220ms ease-out; }
  .library-all button:not(.close) { width: 7rem; display: flex; flex-direction: column; align-items: center; gap: 0.6rem; font-size: 0.9375rem; }
  .library-all .close { position: absolute; top: 1.5rem; right: 2rem; min-height: 2.75rem; padding: 0 1.3rem; background: var(--fill-selected); }
  .standby { position: absolute; inset: 0; z-index: 9; background: #000; animation: fade-in 900ms ease-out; }
</style>
