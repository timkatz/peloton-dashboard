<script lang="ts">
  import { sample as sampleRun } from "./lib/run";
  import { trend } from "./lib/store.svelte";
  import NowPlaying from "./NowPlaying.svelte";
  import Weather from "./Weather.svelte";
  import { fromAction } from "svelte/attachments";
  import { arrange } from "./lib/arrange";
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
  import { SITES, dockTarget, YOUTUBE, MOBILE_VIEWTUBE } from "./lib/sites";
  import { checkAuto, claimWorkout, detection, supportsDetection, elapsed, history, look, markLap, pauseSession, prefs, reviewSession, save, session, startSession, ui, weather, type WidgetId } from "./lib/store.svelte";
  import { GROUPS, type Video } from "./lib/videos";
  import { tintStyle } from "./lib/wallpapers";
  import { standbyFaces } from "./standby/faces";
  import FaceView from "./standby/FaceView.svelte";

  let apps = $state(installed());
  $effect(() => {
    if (sharing.joining && ui.settings !== "companion") endView();
    if (sharing.active && !visibleDashboard()) endView();
  });
  let explore = $state(false);
  let librarySearch = $state("");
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
  let weekly = $derived(thisWeek(history.list, today));
  let weeklyMiles = $derived(total(weekly, "miles"));
  let cards = $derived([...widgets.filter(id => id !== "heart" && id !== "weather"), ...(widgets.includes("trails") ? [] : ["trails" as const])]);
  let chips = $derived(widgets.filter(id => id === "heart" || id === "weather"));
  let forecastOpen = $state(false);
  let editing = $state(false);
  let locked = $derived(session.active || ui.away || ui.standby || !!ui.settings || ui.apps || ui.activity || people.choosing || explore || forecastOpen || sharing.active);
  $effect(() => { if (locked) editing = false; });
  function layout(ids:string[], dock = false) {
    return { ids, disabled:locked, editing, dock, edit:() => editing = true,
      move(from:string,to:string) {
        if (locked) return;
        const list:string[] = dock ? [...prefs.dock] : [...prefs.widgets];
        if (!dock && !list.includes("trails")) list.push("trails");
        const i = list.indexOf(from), j = list.indexOf(to);
        if (i < 0 || j < 0 || i === j) return;
        list.splice(i,1);
        list.splice(j,0,from);
        if (dock) prefs.dock = list;
        else prefs.widgets = list as WidgetId[];
        save();
      }
    };
  }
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

  let watchOwner = $derived(supportsDetection && prefs.handsFree && !session.active &&
    (prefs.mode === "walk" || prefs.mode === "run") && !people.choosing && !ui.standby &&
    !ui.settings && !ui.activity && !ui.finish && !sharing.active && !sharing.joining
      ? people.current + "/" + prefs.mode : "");
  $effect(() => {
    // Never transfer pending evidence between profiles or workout modes.
    if (!watchOwner) return;
    native.watchMovement?.(true);
    return () => native.watchMovement?.(false);
  });
  $effect(() => {
    if (!detection.saved) return;
    const timeout = setTimeout(() => detection.saved = "", 8000);
    return () => clearTimeout(timeout);
  });
  function refreshWorkout() {
    tread = readings();
    if (watchOwner && claimWorkout(tread)) {
      details = true;
      explore = forecastOpen = ui.apps = false;
    }
    if (session.active) touched = Date.now();
    checkAuto(tread);
    if (!session.active) details = false;
  }

  // Idle: after a while with no touch, the chosen face takes over. Never behind a video or app.
  let touched = Date.now();
  window.addEventListener("pointerdown", () => (touched = Date.now()), true);
  window.dashAway = (away) => {
    if (away) trend.interrupted = true;
    ui.away = away;
    touched = Date.now();
    if (!away) { refreshWorkout(); apps = installed(); sound = audio(); }
  };
  setInterval(() => {
    if (ui.away && !session.auto && !watchOwner) return;
    refreshWorkout();
    if (ui.away) return;
    pulse = heart();
    if (session.on && !ui.finish && !document.hidden) {
      sampleRun(trend, elapsed(new Date()), tread, pulse.state === "live" ? pulse.bpm : undefined);
    }
    sound = audio();
    if (!session.active && prefs.idleSeconds && !ui.standby && !ui.finish && Date.now() - touched > prefs.idleSeconds * 1000) {
      ui.settings = null;
      explore = false;
      ui.apps = false;
      ui.activity = false;
      people.choosing = false;
      forecastOpen = false;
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
    <div class="clock-block"><div class="time">{timeText(clock.now)}</div>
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
    </div>
    <div class="status scene-glass" {@attach fromAction(arrange, () => layout(chips))}>
      {#each chips as chip (chip)}
      {#if chip === "weather"}
        <button class="chip glass-edge" onclick={() => { endView(); forecastOpen = true; }}><Icon name="sun" size="1.35rem" />{weather.temperature !== null ? weather.temperature + "° " + (weather.failed ? "Offline" : weather.condition) : "Weather"}</button>
      {:else}
        <button class="chip glass-edge" onclick={() => ui.settings = "heart"}>
          <span class="pulse"><Icon name="heart" size="1.32rem" /></span>
          {pulse.state === "live" && pulse.bpm ? pulse.bpm + " bpm" : pulse.state === "off" ? "Heart rate" : HEART_WORDS[pulse.state]}
        </button>
      {/if}
      {/each}
    </div>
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

  {#if detection.saved && !session.active}
    <button class="saved" onclick={() => { detection.saved = ""; ui.activity = true; }}>{detection.saved} · View activity</button>
  {/if}
  {#if editing}
    <div class="editor">Drag within a row to move · Tap a favorite to unpin
      <button onclick={() => ui.settings = "widgets"}>Widgets</button>
      <button onclick={() => ui.settings = "dock"}>Dock &amp; Apps</button>
      <button onclick={() => editing = false}>Done</button>
    </div>
  {/if}
  <section {@attach fromAction(arrange, () => layout(cards))} class="widgets scene-glass" aria-label="Workout shortcuts">
    {#each cards as id (id)}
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
          <div class="tile feature">
            <h2>{prefs.mode === "run" ? "Free run" : prefs.mode === "walk" ? "Free walk" : "Workout"}</h2>
            <span class="sub">{weekly.length} {weekly.length === 1 ? "workout" : "workouts"} this week · {weeklyMiles > 0 && weeklyMiles < .01 ? "<0.01" : weeklyMiles.toFixed(weeklyMiles > 0 && weeklyMiles < .1 ? 2 : 1)} mi</span>
            <div class="actions">
              <button class="go" onclick={() => start()}><Icon name="play" size="1.12rem" />{START[prefs.mode]}</button>
              {#if !demo && isTread && native.recordAutomatic}
                <button class="auto" onclick={() => start(true)}>Auto record</button>
              {/if}
            </div>
            <div class="hint"><span>{watchOwner ? (tread.detectionReady ? "Hands-free · Ready" : "Hands-free · No feed") : liveStart ? "Timer + live metrics" : "Starts the timer"}</span>
              {#if liveStart}<button onclick={() => start(false, true)}>Timer only</button>{/if}
            </div>
          </div>
        {/if}
      {:else if id === "spotify"}
        <div class="tile spotify">
          <NowPlaying person={people.current} enabled={!editing && !ui.away && !ui.standby && !ui.settings && !ui.apps && !ui.activity && !ui.finish && !people.choosing && !details && !explore && !forecastOpen && !sharing.active && !sharing.joining} />
        </div>
      {:else if id === "goal"}
        <button class="tile progress-card" onclick={() => ui.activity = true}>
          <span class="heading">Weekly goal <span>↗</span></span>
          <span class="progress-total"><strong><Count value={done} /></strong> / {prefs.goal} min</span>
          <span class="meter"><i style:width={Math.min(100, done * 100 / prefs.goal) + "%"}></i></span>
          <span class="sub">{done >= prefs.goal ? "Goal reached" : (prefs.goal - done) + " min to go"}</span>
        </button>
      {:else if id === "streak"}
        <button class="tile streak" onclick={() => ui.activity = true}>
          <span class="heading">Streak <span class="fire"><Icon name="flame" size="1.55rem" /></span></span>
          <span class="progress-total"><strong>{streak}</strong> {prefs.streak === "days" ? (streak === 1 ? "day" : "days") : streak === 1 ? "week" : "weeks"}</span>
          <span class="weekdots">{#each week as b (b.from.getTime())}<span><i class={{did:b.count > 0}}></i>{b.from.toLocaleDateString(undefined,{weekday:"narrow"})}</span>{/each}</span>
        </button>
      {:else if id === "trend"}
        <button class="tile" aria-label="Minutes each day this week" onclick={() => (ui.activity = true)}>
          <span class="bars">{#each week as b (b.from.getTime())}<span><i style="height: {((b.walk + b.run + b.other) / most) * 100}%"></i>{b.from.toLocaleDateString(undefined, { weekday: "narrow" })}</span>{/each}</span>
        </button>
      {:else if id === "cheer"}
        <button class="tile" onclick={() => (ui.activity = true)}><span class="tile-label"><span class="tile-name big">{words.title}</span><span class="tile-state">{words.text}</span></span></button>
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
      {:else if id === "trails"}
    <button class="tile trails" onclick={() => { librarySearch = ""; explore = true; }}>
      <span class="heading">Scenic routes <span>↗</span></span>
      <span class="sub">{GROUPS.reduce((n,g) => n + g.videos.length, 0)} videos · {GROUPS.length} collections</span>
      <svg viewBox="0 0 320 110" preserveAspectRatio="none" aria-hidden="true">
        <path fill="#8adcca" d="M0 88 64 34 112 75 198 3 224 25 245 19 320 83V110H0Z"/>
        <path fill="#e9fff6" d="m157 37 41-34 26 22 21-6 20 17-21-7-16 10-20-14-9 12-12-13Z"/>
        <path fill="#279c8b" d="M0 46 67 86 124 59 171 82 252 44 320 75V110H0Z"/>
        <path fill="#0c5959" d="M0 70 45 94 78 83 126 98 195 67 225 78 320 46V110H0Z"/>
        <path stroke="#ffe39b" stroke-linecap="round" fill="none" stroke-dasharray="2 8" stroke-width="4" d="M12 90 Q61 60 103 81T185 67T250 56L301 32"/>
        <circle cx="301" cy="32" r="6" fill="#ffe39b" />
      </svg>
    </button>
      {/if}
    {/each}
  </section>

  {#if explore}
  <section class="library" aria-label="Scenic routes">
    <div class="library-head"><h2>Scenic routes</h2>
      <input type="search" aria-label="Search all routes" placeholder="Find a route" bind:value={librarySearch} />
      <button class="pill" onclick={() => explore = false}>Close</button></div>
    <nav>
      {#each GROUPS as g, i (g.name)}
        <button class={["pill", { chosen: !librarySearch && g === group }]} aria-pressed={!librarySearch && g === group} onclick={() => { librarySearch = ""; prefs.groups[prefs.mode] = i; save(); }}>{g.name}</button>
      {/each}
      {#if prefs.last}
        {@const last = prefs.last}
        <button class="pill again" onclick={() => play(last)}><Icon name="play" size="0.9rem" />Resume {last.title}</button>
      {/if}
    </nav>
    {#key group}
      <div class="row">
        {#each (librarySearch.trim() ? GROUPS.flatMap(g => g.videos).filter(v => v.title.toLowerCase().includes(librarySearch.trim().toLowerCase())) : group.videos) as v (v.id)}
          <button class="card glass-edge" onclick={() => play(v)}>
            <span class="poster" aria-hidden="true"><Icon name="play" size="1.6rem" /></span>
            <img src={picture(v)} alt="" loading="lazy" onerror={event => (event.currentTarget.hidden = true)} />
            <span class="caption"><b>{v.title}</b>{v.length}</span>
          </button>
        {:else}<p>No routes match that search.</p>{/each}
      </div>
    {/key}
  </section>
  {/if}

  <footer>
    <div class="dock glass-edge" {@attach fromAction(arrange, () => layout(docked,true))}>
      {#each docked as id (id)}<button class={{unpin:editing}} aria-label={editing ? "Unpin "+nameOf(id) : nameOf(id)} onclick={() => {
        if (!editing) return open(id === "site:plex" || id === YOUTUBE ? dockTarget(id, installed()) : id);
        prefs.dock = prefs.dock.filter(app => app !== id);
        save();
      }}><AppIcon {id} /><span>{nameOf(id)}</span></button>{/each}
      <i></i>
      <button aria-label="Activity" onclick={() => ui.activity = true}><span class="activity-icon"><Icon name="calendar" size="2rem" /></span><span>Activity</span></button>
      <button aria-label="All apps" onclick={() => (ui.apps = true)}><AppIcon id="all" /><span>All apps</span></button>
      <button aria-label="Settings" onclick={() => (ui.settings = "look")}><AppIcon id="settings" /><span>Settings</span></button>
    </div>
  </footer>

  {#if ui.apps}
    <!-- svelte-ignore a11y_click_events_have_key_events, a11y_no_static_element_interactions -->
    <div class="library-all" onclick={(e) => { if (e.target === e.currentTarget) ui.apps = false; }}>
      {#each [...Object.keys(SITES), ...apps.filter(a => a.id !== MOBILE_VIEWTUBE).map((a) => a.id)] as id (id)}
        <button onclick={() => open(id)}><AppIcon {id} /><span>{id === YOUTUBE ? "YouTube Web" : dockTarget(id, apps) !== id ? "Plex Web" : nameOf(id)}</span></button>
      {/each}
      <button class="pill close" onclick={() => (ui.apps = false)}>Close</button>
    </div>
  {/if}
  {#if ui.activity}<Activity />{/if}
  {#if details && session.active}
    <FreeRun {pulse} {tread} {seconds} {bar} {toggleBar} pause={toggleTimer} close={() => (details = false)} lap={markLap} />
  {/if}
  {#if ui.finish}<Finish {pulse} />{/if}
  {#if forecastOpen && !ui.settings}<Weather close={() => forecastOpen = false} />{/if}
  {#if ui.settings}<Settings {apps} {pulse} />{/if}
  {#if people.choosing}<People />{/if}
  {#if ui.standby}
    <div class="standby" use:hold={{ onhold: () => { ui.standby = false; ui.settings = "standby"; }, ontap: () => { ui.standby = false; people.choosing = people.list.length > 1 && !session.active; } }}>
      <FaceView {face} now={clock.now} />
    </div>
  {/if}
</div>

<style>
  .saved {align-self:center;background:#0b312eeb;color:#bdffe8;border-radius:2rem;padding:.8rem 1.4rem}
  .editor { display:flex;align-items:center;gap:.7rem;align-self:center;background:#071d28df;padding:.5rem .5rem .5rem 1.3rem;border-radius:3rem; }
  .editor button { padding:.8rem 1rem;background:#ffffff24;border-radius:2rem; }
  .editor button:last-child { background:white;color:#143431; }
  .unpin { position:relative; }
  .unpin::before {content:"×";position:absolute;left:0;top:-.4rem;border-radius:50%;width:1.55rem;line-height:1.55rem;font-size:1.3rem;color:#162728;background:white;z-index:1}
  .screen :global(.moving) {scroll-snap-type:none;cursor:grabbing}
  .screen :global(.lift) {position:relative;z-index:2;opacity:.82;transition:none!important;outline:2px solid white}
  .screen :global(.drop) {outline:3px solid #76ffd1;outline-offset:-3px}

  .sharing { align-self: center; white-space: nowrap; padding: .8rem 1.15rem; border-radius: 2rem; display: flex; align-items: center; gap: .65rem; background: #451223; border: 1px solid #ff8a98; font-variant-numeric: tabular-nums; box-shadow: 0 .3rem 1rem #0005; }
  .sharing.above { position: absolute; z-index: 8; top: 1.5rem; left: 50%; transform: translateX(-50%); }
  .sharing i { width: .7rem; height: .7rem; border-radius: 50%; background: #ff7082; }
  .widgets:empty { display: none; }
  .timer { gap: 0.35rem; padding: 0.45rem; }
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

  .modes { position: relative; margin-left: auto; align-self: center; display: flex; padding: 0.25rem; border-radius: 999px; background: var(--glass); backdrop-filter: var(--blur); }
  .modes::after { content: ""; position: absolute; inset: 0.25rem auto 0.25rem 0.25rem; width: calc(50% - 0.25rem); border-radius: 999px; background: var(--tile-on); box-shadow: 0 1px 5px #0002; transition: transform var(--slide); }
  .modes[data-mode="run"]::after { transform: translateX(100%); }
  .modes button { position: relative; z-index: 1; min-height: 2.9rem; width: 5.5rem; padding: 0; border-radius: 999px; background: none; font-size: 1.0625rem; font-weight: 600; }
  .modes button[aria-pressed="true"] { color: var(--tint-ink); }
  .modes button:disabled:not([aria-pressed="true"]) { opacity: 0.4; }
  .big { font-size: 1.25rem; }
  .bars { width: 100%; height: 100%; display: flex; justify-content: center; gap: 0.7rem; }
  .bars span { height: 100%; display: flex; flex-direction: column; justify-content: flex-end; align-items: center; gap: 0.3rem; font-size: 0.8125rem; font-weight: 600; color: var(--ink-2); }
  .bars i { width: 1rem; min-height: 2px; border-radius: 4px 4px 0 0; background: #fff; }
  .dial { height: 100%; }
  .red { color: #ff8078; }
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
  .screen::before { content: ""; position: absolute; inset: 0; z-index: -1; background: linear-gradient(180deg,#02182544,transparent 35%,#04171c38 56%,#02131799); }
  .screen { isolation: isolate; position: relative; box-sizing: border-box; height: 100%; display:flex; flex-direction:column; overflow:hidden; padding: 2.1rem 2.5rem 1.55rem; gap: 1.2rem; }
  header { display:flex; align-items: center; gap: .9rem; }
  .clock-block { align-self: start; text-shadow: 0 2px 18px #001c2777; }
  .time { font-weight:300; font-variant-numeric:tabular-nums; font-size: 5.55rem; letter-spacing: -.065em; line-height: 1; }
  .date { font-size: 1.17rem; margin-top: .45rem; color: #fff; }
  .clock-block { flex-shrink:0; }
  .status .chip { --surface-tint:#061b2254; max-width:12.8rem; overflow:hidden; }
  .status { display: flex; gap: .7rem; margin-left: auto; }
  .modes, .dock {
    background: linear-gradient(145deg,#ffffff2b,#ffffff06 63%,#ffffff12),#061b224d;
    border-radius: 1.95rem; backdrop-filter: blur(13px) saturate(155%);
    box-shadow: inset 0 1px 0 #ffffff50, inset 0 -1px 0 #ffffff21, 0 .7rem 1.9rem #030e1633;
  }
  .widgets .tile:not(.timer), .chip { border-radius:1.95rem; }
  .chip { display: flex; align-items:center; gap:.5rem; position:relative; height:3.4rem; padding:0 1.1rem; font-weight:600; white-space:nowrap; }
  .pulse, .fire { display:flex; color:#ff758b; }
  .fire { color: #ffb16d; }
  .modes { margin-left:0; }
  .widgets { height:16.6rem; margin: auto -2.5rem -1.3rem; padding: .5rem 2.5rem 1.3rem; display:flex; box-sizing:border-box; flex-shrink:0; overflow-x:auto; scrollbar-width:none; gap:1rem; scroll-snap-type:x proximity; scroll-padding:2.5rem; }
  .widgets .tile { flex:1 0 14rem; width:auto; padding:1.4rem; scroll-snap-align:start; }
  .widgets .feature, .widgets .timer { flex:1.45 0 20rem; }
  .widgets .progress-card, .widgets .trails { flex:1.15 0 16.5rem; }
  .widgets .spotify { flex:1.3 0 18rem; min-width:0; padding:1.1rem 1.3rem; gap:.6rem; background-image:linear-gradient(135deg,#21ba7333,transparent 74%); }
  .widgets .streak { flex:1 0 12.8rem; }
  .feature, .progress-card, .streak, .trails { align-items:stretch; justify-content:flex-start; gap:.48rem; text-align:left; }
  h2 { font-size:2.25rem; font-weight:500; margin:0; letter-spacing:-.045em; line-height:1.16; }
  .heading { display:flex; align-items:center; justify-content:space-between; font-weight:600; font-size:1.48rem; letter-spacing:-.035em; }
  .heading span { color:#ffffffbe; }
  .heading .fire { color:#ffb16d; }
  .sub, .hint { font-size:1rem; color:#ffffffe0; }
  .actions, .hint { display:flex; align-items:center; justify-content:space-between; gap:.55rem; }
  .actions { margin-top:auto; }
  .actions button { border-radius:3rem; font-weight:650; min-height:3.55rem; display:flex; align-items:center; justify-content:center; }
  .go { background:#fafff7; color:#0d352e; flex:1; gap:.45rem; font-size:1.15rem; }
  .auto { background:#ffffff24; font-size:.93rem; padding:0 .8rem; }
  .hint { min-height:1.9rem; }
  .hint button { padding:.3rem .2rem; background:transparent; font-size:.9rem; text-decoration:underline; }
  .progress-total { margin:auto 0; color:#ffffffcf; font-size:1.15rem; }
  .progress-total strong { color:white; font-size:3.7rem; font-weight:450; letter-spacing:-.06em; }
  .meter { background:#ffffff35; border-radius:1rem; height:.65rem; overflow:hidden; }
  .meter i { display:block; height:100%; border-radius:inherit; background:linear-gradient(90deg,#64e4bd,#d8fa86); }
  .weekdots { display:flex; justify-content:space-between; text-align:center; font-size:.8rem; color:#fffd; }
  .weekdots i { display:block; background:#ffffff35; border-radius:50%; width:.84rem; height:.84rem; margin-bottom:.42rem; }
  .weekdots i.did { background:#ffa366; box-shadow:0 0 10px #ee8b4266; }
  .trails svg { position:absolute; bottom:0; left:0; width:100%; height:51%; z-index:-1; }
  .dock { padding:.85rem 1.3rem; gap:1.15rem; max-width:100%; overflow-x:auto; scrollbar-width:none; }
  .dock button { display:flex; align-items:center; flex-direction:column; gap:.42rem; font-size:.84rem; font-weight:550; min-width:5rem; }
  .dock button span:last-child { max-width:5.6rem; overflow:hidden; white-space:nowrap; text-overflow:ellipsis; }
  .activity-icon { display:grid; place-items:center; width:4rem; height:4rem; background:linear-gradient(155deg,#39bea9,#0b605e); border-radius:1.05rem; box-shadow:inset 0 1px 1px #fffa; }
  .library { position:absolute; inset:0; z-index:4; padding:2.5rem; gap:1.5rem; background:#04171ace; backdrop-filter:blur(28px); }
  .library-head { display:flex; align-items:center; gap:1rem; }
  .library-head input { margin-left:auto; background:#ffffff20; border:1px solid #ffffff55; border-radius:3rem; color:white; font:inherit; padding:.8rem 1.3rem; }
  .library-head input::placeholder { color:#fffb; }
  .library-head .pill { padding:.85rem 1.45rem; }
  .library nav { overflow-x:auto; white-space:nowrap; flex:none; }
  .library .row { margin:0; padding:0; display:grid; grid-template-columns:repeat(3,1fr); grid-auto-rows:14rem; overflow:auto; }
  @media (max-aspect-ratio: 3/2) { .screen { font-size: .9rem; } .widgets { height:17.2rem; } }
  @media (max-height: 600px) { .widgets { height:15.6rem; } .screen { padding-block:1rem; } }
</style>
