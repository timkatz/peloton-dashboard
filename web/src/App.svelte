<script lang="ts">
  import Count from "./lib/Count.svelte";
  import Activity from "./Activity.svelte";
  import FreeRun from "./FreeRun.svelte";
  import Finish from "./Finish.svelte";
  import { buckets, cheer, dayStreak, thisWeek, total, weekStreak } from "./lib/activity";
  import Avatar from "./lib/Avatar.svelte";
  import { demo, me, people } from "./lib/people.svelte";
  import People from "./People.svelte";
  import "./lib/sync.svelte";
  import "./lib/keyboard";
  import AppIcon from "./lib/AppIcon.svelte";
  import { clock } from "./lib/clock.svelte";
  import { dateText, timeText } from "./lib/format";
  import { hold } from "./lib/hold";
  import Icon from "./lib/Icon.svelte";
  import { audio, heart, installed, isTread, native, readings } from "./lib/native";
  import Settings from "./Settings.svelte";
  import { endView, sharing, visibleDashboard } from "./lib/view.svelte";
  import { SITES } from "./lib/sites";
  import { checkAuto, elapsed, history, look, markLap, pauseSession, prefs, reviewSession, save, session, startSession, ui, weather, type WidgetId } from "./lib/store.svelte";
  import { GROUPS, type Video } from "./lib/videos";
  import { tintStyle } from "./lib/wallpapers";
  import { standbyFaces } from "./standby/faces";
  import FaceView from "./standby/FaceView.svelte";

  let apps = $state(installed());
  $effect(() => {
    if (sharing.joining && ui.settings !== "companion") endView();
    if (sharing.active && !visibleDashboard()) endView();
  });
  let details = $state(false);
  let bar = $state(false);
  function toggleBar() {
    bar = !bar;
    native.workoutBar?.(session.started, bar, elapsed(new Date()) * 1000);
  }
  $effect(() => {
    if (bar && (!session.on || ui.finish)) {
      bar = false;
      native.workoutBar?.(session.started, false, 0);
    }
  });
  function toggleTimer() { pauseSession(); tread = readings(); }
  let tread = $state(readings());
  let pulse = $state(heart());
  let sound = $state(audio());
  let current = $derived(look());
  let group = $derived(GROUPS[prefs.groups[prefs.mode] ?? 0] ?? GROUPS[0]!);
  let face = $derived(standbyFaces.find((f) => f.id === prefs.face) ?? standbyFaces[0]!);
  let docked = $derived(prefs.dock.filter((id) => id.startsWith("site:") || apps.some((a) => a.id === id)));
  let seconds = $derived(elapsed(clock.now));
  let timerText = $derived(
    (seconds >= 3600 ? `${Math.floor(seconds / 3600)}:${String(Math.floor(seconds / 60) % 60).padStart(2, "0")}` : `${Math.floor(seconds / 60)}`) + `:${String(seconds % 60).padStart(2, "0")}`,
  );

  // Today at noon: changes once a day, so the sums below are not redone every second.
  let dayKey = $derived(clock.now.toDateString());
  let today = $derived(new Date(new Date(dayKey).getTime() + 43_200_000));
  let done = $derived(total(thisWeek(history.list, today), "minutes"));
  let streak = $derived(prefs.streak === "days" ? dayStreak(history.list, today) : weekStreak(history.list, today, prefs.goal));
  let week = $derived(buckets(history.list, today, "days", "minutes").slice(-7));
  let most = $derived(Math.max(1, ...week.map((b) => b.walk + b.run + b.other)));
  let words = $derived(cheer(history.list, today, prefs.goal));
  // A workout under way always shows, even when its widget was turned off.
  let widgets = $derived<WidgetId[]>(session.active && !prefs.widgets.includes("start") ? ["start", ...prefs.widgets] : prefs.widgets);
  const START = { walk: "Start walk", run: "Start run", workout: "Start workout" };
  let liveStart = $derived(!demo && isTread && !!native.startLiveMetrics && !sharing.active &&
    !sharing.joining && !ui.away && (prefs.mode === "walk" || prefs.mode === "run"));
  function start(auto = false, timerOnly = false) {
    if (session.active) return;
    // Our own timer. We do not open Peloton: you walk and watch what you like.
    startSession(auto);
    if (liveStart && !auto && !timerOnly) native.startLiveMetrics?.(session.started);
    details = isTread;
    tread = readings();
  }

  // Idle: after a while with no touch, the chosen face takes over. Never behind a video or app.
  let touched = Date.now();
  window.addEventListener("pointerdown", () => (touched = Date.now()), true);
  window.dashAway = (away) => {
    ui.away = away;
    touched = Date.now();
    if (!away) { tread = readings(); checkAuto(tread); apps = installed(); sound = audio(); }
  };
  setInterval(() => {
    if (ui.away && !session.auto) return;
    tread = readings();
    checkAuto(tread);
    if (ui.away) return;
    pulse = heart();
    sound = audio();
    if (!session.active && prefs.idleSeconds && !ui.standby && !ui.finish && Date.now() - touched > prefs.idleSeconds * 1000) {
      ui.settings = null;
      ui.apps = false;
      ui.activity = false;
      people.choosing = false;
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
  const HEART_WORDS = { off: "Tap to connect", searching: "Looking for your band", connecting: "Connecting", live: "", blocked: "Tap to allow", bluetooth: "Waiting for Bluetooth" };
</script>

<div class="screen wp-{current.pattern} glass-{prefs.glass}" style={tintStyle(current.tint)}>
  <header>
    <div class="time">{timeText(clock.now)}</div>
    {#if sharing.active}
      <button class={["sharing", { above: details && session.active }]} onclick={() => endView()}>
        <i></i> {sharing.remaining}s <b>Stop sharing</b>
      </button>
    {:else}
      <div class="date">
        {dateText(clock.now)}
        {#if weather.temperature !== null && !prefs.widgets.includes("weather")}<span>{weather.temperature}° {weather.condition}</span>{/if}
      </div>
    {/if}
    {#if sound.open}
      <div class="playing glass-edge">
        <button class="what" aria-label="Open {sound.app}" onclick={() => native.audioDo("open")}>
          {#if sound.art}<img src={sound.art} alt="" />{:else}<AppIcon id="site:{sound.app}" size="2.75rem" />{/if}
          <span><b>{sound.title}</b><em>{sound.author}</em></span>
        </button>
        <button class="key" onclick={() => native.audioDo("back")}>{sound.app === "spotify" ? "Back" : "−30"}</button>
        <button class="key" aria-label={sound.playing ? "Pause" : "Play"} onclick={() => { sound.playing = !sound.playing; native.audioDo("toggle"); }}><Icon name={sound.playing ? "pause" : "play"} size="1.6rem" /></button>
        <button class="key" onclick={() => native.audioDo("next")}>{sound.app === "spotify" ? "Next" : "+30"}</button>
      </div>
    {/if}
    {#if isTread}
      <div class="modes glass-edge" data-mode={prefs.mode}>
        <button aria-pressed={prefs.mode === "walk"} disabled={session.active} onclick={() => { prefs.mode = "walk"; save(); }}>Walk</button>
        <button aria-pressed={prefs.mode === "run"} disabled={session.active} onclick={() => { prefs.mode = "run"; save(); }}>Run</button>
      </div>
    {/if}
    <button class="me" aria-label="{me().name}. Change person" disabled={session.active} onclick={() => (people.choosing = true)}><Avatar person={me()} size="3.25rem" /></button>
  </header>

  <section class="widgets" style="--n: {Math.min(5, widgets.length)}">
    {#each widgets as id (id)}
      {#if id === "start"}
        {#if session.active}
          <div class="tile on timer">
            {#if isTread}
              <button class="number" aria-label="Workout details" onclick={() => (details = true)}>{timerText}<small>↗</small></button>
            {:else}<span class="number">{timerText}</span>{/if}
            {#if session.auto}
              <span>{!session.on ? "Auto paused" : tread.autoState === "recording" ? "Auto recording" : "Waiting for distance"}</span>
            {:else if session.on && tread.mph != null && tread.grade != null}
              <span>{tread.mph.toFixed(1)} mph · {tread.grade.toFixed(1)}% incline</span>
            {:else if session.on && tread.grade != null}
              <span>{tread.grade.toFixed(1)}% incline · partial</span>
            {:else if session.on && tread.mph != null}
              <span>{tread.mph.toFixed(1)} mph · partial</span>
            {/if}
            <span class="buttons">
              <button class="round" aria-label={session.on ? "Pause timer" : "Resume timer"} onclick={toggleTimer}><Icon name={session.on ? "pause" : "play"} size="1.5rem" /></button>
              <button class="pill" onclick={reviewSession}>Finish</button>
            </span>
          </div>
        {:else}
          {#if !demo && isTread && native.recordAutomatic}
            <div class="tile on split-start">
              <button onclick={() => start()}><Icon name="play" size="1.6rem" />
                <span class="tile-label"><span class="tile-name">{START[prefs.mode]}</span><span class="tile-state">{liveStart ? "Timer + live metrics" : "Starts the timer"}</span></span>
              </button>
              <div class="start-options">
                {#if liveStart}<button onclick={() => start(false, true)}>Timer only</button>{/if}
                <button onclick={() => start(true)}>Auto record</button>
              </div>
            </div>
          {:else}
          <button class="tile on" onclick={() => start()}>
            <Icon name="play" />
            <span class="tile-label"><span class="tile-name">{START[prefs.mode]}</span><span class="tile-state">{liveStart ? "Timer + live metrics" : "Starts the timer"}</span></span>
          </button>
          {/if}
        {/if}
      {:else if id === "heart"}
        <button class="tile" onclick={() => (ui.settings = "heart")}>
          {#if pulse.state === "live" && pulse.bpm}
            <span class="number">{pulse.bpm}<small>BPM</small></span>
            <span class="beat" style="animation-duration: {60 / pulse.bpm}s"><svg viewBox="0 0 24 24" width="1.5rem" height="1.5rem" fill="#ff375f"><path d="M12 21S3 15.2 3 8.9A4.9 4.9 0 0 1 12 6.200 4.900 4.900 0 0 1 21 8.900C21 15.200 12 21 12 21z" /></svg></span>
          {:else}
            <Icon name="heart" />
            <span class="tile-label"><span class="tile-name">Heart rate</span><span class="tile-state">{pulse.state === "searching" && !pulse.chosen ? "Tap to pick your band" : HEART_WORDS[pulse.state]}</span></span>
          {/if}
        </button>
      {:else if id === "goal"}
        <button class="tile side" onclick={() => (ui.activity = true)}>
          <svg class="ring" viewBox="-50 -50 100 100" fill="none" stroke-width="13" stroke-linecap="round" transform="rotate(-90)">
            <circle r="42" stroke="rgba(255,255,255,0.22)" />{#if done}<circle r="42" stroke="#a6ff3d" pathLength="100" stroke-dasharray="{Math.min(100, (done / prefs.goal) * 100)} 200" />{/if}
          </svg>
          <span class="tile-label"><span class="number mid"><Count value={done} /></span><span class="tile-state">of {prefs.goal} min</span></span>
        </button>
      {:else if id === "streak"}
        <button class="tile" onclick={() => (ui.activity = true)}>
          <span class="number"><Count value={streak} /><small>{prefs.streak === "days" ? (streak === 1 ? "DAY" : "DAYS") : streak === 1 ? "WEEK" : "WEEKS"}</small></span>
          <span class="dots">{#each week as b (b.from.getTime())}<i class:did={b.count > 0}></i>{/each}</span>
          <span class="tile-state">Streak</span>
        </button>
      {:else if id === "trend"}
        <button class="tile" aria-label="Minutes each day this week" onclick={() => (ui.activity = true)}>
          <span class="bars">{#each week as b (b.from.getTime())}<span><i style="height: {((b.walk + b.run + b.other) / most) * 100}%"></i>{b.from.toLocaleDateString(undefined, { weekday: "narrow" })}</span>{/each}</span>
        </button>
      {:else if id === "cheer"}
        <button class="tile" onclick={() => (ui.activity = true)}><span class="tile-label"><span class="tile-name big">{words.title}</span><span class="tile-state">{words.text}</span></span></button>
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
        <button class={["pill", { chosen: g === group }]} aria-pressed={g === group} onclick={() => { prefs.groups[prefs.mode] = i; save(); }}>{g.name}</button>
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
            <span class="poster" aria-hidden="true"><Icon name="play" size="1.6rem" /></span>
            <img src={picture(v)} alt="" loading="lazy" onerror={event => (event.currentTarget.hidden = true)} />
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
  {#if ui.activity}<Activity />{/if}
  {#if details && session.active}
    <FreeRun {pulse} {tread} {seconds} {bar} {toggleBar} pause={toggleTimer} close={() => (details = false)} lap={markLap} />
  {/if}
  {#if ui.finish}<Finish {pulse} />{/if}
  {#if ui.settings}<Settings {apps} {pulse} />{/if}
  {#if people.choosing}<People />{/if}
  {#if ui.standby}
    <div class="standby" use:hold={{ onhold: () => { ui.standby = false; ui.settings = "standby"; }, ontap: () => { ui.standby = false; people.choosing = people.list.length > 1 && !session.active; } }}>
      <FaceView {face} now={clock.now} />
    </div>
  {/if}
</div>

<style>
  .sharing { align-self: center; white-space: nowrap; padding: .8rem 1.15rem; border-radius: 2rem; display: flex; align-items: center; gap: .65rem; background: #451223; border: 1px solid #ff8a98; font-variant-numeric: tabular-nums; box-shadow: 0 .3rem 1rem #0005; }
  .sharing.above { position: absolute; z-index: 8; top: 1.5rem; left: 50%; transform: translateX(-50%); }
  .sharing i { width: .7rem; height: .7rem; border-radius: 50%; background: #ff7082; }
  .screen::before { content: ""; position: absolute; inset: 0; z-index: -1; background: linear-gradient(#080d215e, #080d2115); }
  .screen { isolation: isolate; position: relative; box-sizing: border-box; height: 100%; padding: 1.5rem 2rem 1rem; display: flex; flex-direction: column; gap: 1.1rem; overflow: hidden; }
  header { display: flex; align-items: baseline; gap: 1.4rem; }
  .time { font-size: 5rem; line-height: 0.95; font-weight: 300; letter-spacing: -0.04em; font-variant-numeric: tabular-nums; }
  .date { white-space: nowrap; display: flex; gap: 1.2rem; font-size: 1.35rem; font-weight: 500; color: var(--ink-2); }
  .widgets { display: grid; grid-auto-flow: column; grid-auto-columns: calc((100% - (var(--n) - 1) * 1rem) / var(--n)); gap: 1rem; height: 9.75rem; flex-shrink: 0; margin: 0 -2rem -1.5rem; padding: 0 2rem 1.5rem; overflow-x: auto; scrollbar-width: none; }
  .widgets:empty { display: none; }
  .timer { gap: 0.35rem; padding: 0.45rem; }
  .split-start { padding: 0.4rem; gap: 0; }
  .split-start button { display: flex; align-items: center; justify-content: center; gap: 0.65rem; width: 100%; flex: 1; color: inherit; background: none; }
  .split-start .tile-label { text-align: left; }
  .start-options { display: flex; width: 100%; flex: 0 0 3rem; background: #1515300d; border-radius: 1.2rem; }
  .split-start .start-options button { font-size: .94rem; font-weight: 650; line-height: 1.1; }
  .start-options button + button { border-left: 1px solid #15153030; }
  .timer .number { font-size: 2.45rem; background: none; padding: 0; }
  .number { font-family: var(--font-rounded); font-size: 3.1rem; line-height: 1; font-weight: 600; letter-spacing: -0.03em; font-variant-numeric: tabular-nums; }
  .number small { margin-left: 0.3rem; font-size: 1rem; letter-spacing: 0; color: var(--ink-2); }
  .buttons { display: flex; align-items: center; gap: 0.7rem; }
  .playing { position: relative; margin-left: auto; align-self: center; display: flex; align-items: center; padding: 0.3rem; border-radius: 1.1rem; background: var(--glass); backdrop-filter: var(--blur); animation: fade-in 200ms var(--ease-out); }
  .playing + .modes { margin-left: 0; }
  .playing button { background: none; }
  .what { display: flex; align-items: center; gap: 0.7rem; padding: 0; text-align: left; }
  .what img { width: 2.75rem; height: 2.75rem; border-radius: 0.65rem; object-fit: cover; }
  .what span { width: 8.5rem; display: flex; flex-direction: column; }
  .what b, .what em { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; font-size: 0.9375rem; font-weight: 600; }
  .what em { font-size: 0.8125rem; font-style: normal; font-weight: 400; color: var(--ink-2); }
  .key { min-width: 2.75rem; height: 2.75rem; padding: 0 0.4rem; display: flex; align-items: center; justify-content: center; font-weight: 600; }
  .me { align-self: center; padding: 0; background: none; border-radius: 50%; }
  .date + .me, .sharing + .me { margin-left: auto; }
  .modes { position: relative; margin-left: auto; align-self: center; display: flex; padding: 0.25rem; border-radius: 999px; background: var(--glass); backdrop-filter: var(--blur); }
  .modes::after { content: ""; position: absolute; inset: 0.25rem auto 0.25rem 0.25rem; width: calc(50% - 0.25rem); border-radius: 999px; background: var(--tile-on); box-shadow: 0 1px 5px #0002; transition: transform var(--slide); }
  .modes[data-mode="run"]::after { transform: translateX(100%); }
  .modes button { position: relative; z-index: 1; min-height: 2.9rem; width: 5.5rem; padding: 0; border-radius: 999px; background: none; font-size: 1.0625rem; font-weight: 600; }
  .modes button[aria-pressed="true"] { color: var(--tint-ink); }
  .modes button:disabled:not([aria-pressed="true"]) { opacity: 0.4; }
  .side { flex-direction: row; gap: 1rem; }
  .ring { height: 6.2rem; flex-shrink: 0; }
  .mid { font-size: 2.4rem; }
  .big { font-size: 1.25rem; }
  .dots { display: flex; gap: 0.4rem; }
  .dots i { width: 0.7rem; height: 0.7rem; border-radius: 50%; background: rgba(255, 255, 255, 0.24); }
  .dots .did { background: #fff; }
  .bars { width: 100%; height: 100%; display: flex; justify-content: center; gap: 0.7rem; }
  .bars span { height: 100%; display: flex; flex-direction: column; justify-content: flex-end; align-items: center; gap: 0.3rem; font-size: 0.8125rem; font-weight: 600; color: var(--ink-2); }
  .bars i { width: 1rem; min-height: 2px; border-radius: 4px 4px 0 0; background: #fff; }
  .dial { height: 100%; }
  .red { color: #ff8078; }
  .beat { animation: beat ease-in-out infinite; }
  @keyframes beat { 15% { transform: scale(1.22); } 40% { transform: scale(1); } }
  .library { flex: 1; min-height: 0; display: flex; flex-direction: column; gap: 0.8rem; }
  nav { display: flex; gap: 0.6rem; }
  nav .pill { min-height: 2.75rem; padding: 0 1.2rem; font-size: 1.0625rem; font-weight: 600; }
  nav .pill { transition: transform var(--press); }
  nav .pill:active { transform: scale(0.96); }
  nav .chosen { background: var(--tile-on); color: var(--tint-ink); }
  .again { margin-left: auto; display: flex; align-items: center; gap: 0.5rem; }
  .row { flex: 1; min-height: 0; display: flex; gap: 1rem; margin: 0 -2rem; padding: 0 2rem; overflow-x: auto; scroll-snap-type: x proximity; scroll-padding: 2rem; scrollbar-width: none; animation: fade-in 200ms var(--ease-out); }
  .card { position: relative; flex: 0 0 24.5rem; padding: 0; overflow: hidden; border-radius: var(--radius-tile); background: rgba(0, 0, 0, 0.3); box-shadow: var(--glass-shadow); scroll-snap-align: start; text-align: left; transition: transform 180ms var(--ease-out); }
  .card:active { transform: scale(0.97); }
  .poster { position: absolute; inset: 0; display: grid; place-items: center; color: #fffd; background: radial-gradient(ellipse at 80% 5%, #ffffff24, transparent 55%), linear-gradient(135deg, var(--tint-deep), #081525); }
  .card:nth-child(2n) .poster { background: linear-gradient(155deg, #0d1b31, var(--tint-deep) 110%); }
  .card img { position: relative; width: 100%; height: 100%; object-fit: cover; }
  .caption { position: absolute; inset: auto 0 0; padding: 2.6rem 1.2rem 0.95rem; display: flex; flex-direction: column; background: linear-gradient(transparent, rgba(0, 0, 0, 0.78)); font-size: 0.9375rem; color: var(--ink-2); }
  .caption b { font-size: 1.2rem; color: #fff; }
  footer { display: flex; justify-content: center; }
  .dock { position: relative; display: flex; align-items: center; gap: 0.95rem; padding: 0.7rem 0.95rem; border-radius: 1.9rem; background: var(--glass); backdrop-filter: var(--blur); box-shadow: var(--glass-rim), var(--glass-shadow); }
  .dock i { width: 1px; height: 2.75rem; background: rgba(255, 255, 255, 0.28); }
  .dock button, .library-all button { padding: 0; background: none; transition: transform var(--press); }
  .dock button:active, .library-all button:active { transform: scale(0.9); }
  .library-all { position: absolute; inset: 0; z-index: 4; padding: 4rem 6rem; display: flex; flex-wrap: wrap; align-content: center; justify-content: center; gap: 2.2rem 2.6rem; background: rgba(10, 10, 20, 0.62); backdrop-filter: blur(30px); animation: fade-in 220ms ease-out; }
  .library-all button:not(.close) { width: 7rem; display: flex; flex-direction: column; align-items: center; gap: 0.6rem; font-size: 0.9375rem; }
  .library-all .close { position: absolute; top: 1.5rem; right: 2rem; min-height: 2.75rem; padding: 0 1.3rem; background: var(--fill-selected); }
  .standby { position: absolute; inset: 0; z-index: 9; background: #000; animation: fade-in 900ms ease-out; }
</style>
