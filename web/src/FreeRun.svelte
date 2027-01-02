<script lang="ts">
  import RunCharts from "./RunCharts.svelte";
  let charts = $state(false);
  import { prefs, look, reviewSession, session, ui, useManualTimer } from "./lib/store.svelte";
  import { sharing } from "./lib/view.svelte";
  import { isTablet, isTread, justRunStatus, justRunValues, justRunWaiting, native, type Heart, type Readings, type PluginReadings } from "./lib/native";
  import { duration } from "./lib/activity";

  let { pulse, tread, seconds, pause, close, lap, bar, toggleBar }: {
    bar: boolean; toggleBar: () => void;
    pulse: Heart; tread: Readings; seconds: number; pause: () => void; close: () => void; lap: () => void;
  } = $props();
  let previous = $derived(session.laps.at(-1) ?? 0);
  let live = $derived(session.on && !ui.away && (tread.mph != null || tread.grade != null));
  const canCollect = !!(isTablet && isTread && native.collectMetrics && native.collectionState);
  let collection = $state("off");
  $effect(() => {
    if (!canCollect || session.auto || !session.on) return;
    function refresh() { collection = native.collectionState!(); }
    refresh();
    const poll = setInterval(refresh, 500);
    return () => clearInterval(poll);
  });
  let pace = $derived(live && tread.mph && tread.mph > 0 ? duration(Math.round(3600 / tread.mph)) : null);
  const hasRelay = !!(isTablet && isTread && native.listenToPlugin && native.pluginReadings);
  let relay = $state<PluginReadings>({ state: "off" });
  let listening = $derived(relay.state === "waiting" || relay.state === "listening");
  type Affer = { state: "off" | "waiting" | "connected" | "unavailable"; mph?: number; grade?: number };
  let affer = $state<Affer>({ state: "off" });
  const hasAffer = !!(isTablet && isTread && native.readAfferFree && native.afferFreeReadings);
  let requested = $state(false);
  let receiving = $derived(requested && session.on && !session.auto && !ui.away && !ui.finish &&
    !sharing.active && affer.state === "connected" && Number.isFinite(affer.mph) && Number.isFinite(affer.grade));
  function stopAffer() {
    requested = false;
    affer = { state: "off" };
    native.readAfferFree?.(false);
  }
  function toggleAffer() {
    if (requested) return stopAffer();
    affer = { state: "waiting" };
    requested = true;
    native.readAfferFree?.(true);
  }
  $effect(() => {
    if (!hasAffer || !requested) return;
    if (!session.on || session.auto || ui.away || ui.finish || sharing.active) return stopAffer();
    function visibility() { if (document.hidden) stopAffer(); }
    document.addEventListener("visibilitychange", visibility);
    const poll = setInterval(() => {
      try { affer = JSON.parse(native.afferFreeReadings!()); }
      catch { stopAffer(); affer = { state: "unavailable" }; }
      if (affer.state === "unavailable" || affer.state === "off") requested = false;
    }, 100);
    return () => {
      clearInterval(poll);
      document.removeEventListener("visibilitychange", visibility);
    };
  });
  $effect(() => () => { if (hasAffer) stopAffer(); });
  type PrismPair = { mph?: number; grade?: number };
  let prism = $state<PrismPair>({});
  let showPrism = $derived(!live && session.on && !session.auto && !ui.away && !ui.finish &&
    !sharing.active && Number.isFinite(prism.mph) && Number.isFinite(prism.grade));
  $effect(() => {
    if (!isTablet || !isTread || !native.prismReadings || live || !session.on ||
        session.auto || ui.away || ui.finish || sharing.active) return;
    function refresh() {
      if (document.hidden) { prism = {}; return; }
      try { prism = JSON.parse(native.prismReadings!()) ?? {}; }
      catch { prism = {}; }
    }
    refresh();
    const poll = setInterval(refresh, 150);
    document.addEventListener("visibilitychange", refresh);
    return () => {
      clearInterval(poll);
      document.removeEventListener("visibilitychange", refresh);
      prism = {};
    };
  });
  let forwarded = $derived(!live && !showPrism && !receiving && session.on && !ui.away && !ui.finish && !sharing.active &&
    relay.state === "listening" && relay.ageMs != null && relay.ageMs >= 0 && relay.ageMs <= 5000 &&
    Number.isFinite(relay.speed) && Number.isFinite(relay.incline));
  let speed = $derived(live ? tread.mph : showPrism ? prism.mph : receiving ? affer.mph : forwarded ? relay.speed : undefined);
  let incline = $derived(live ? tread.grade : showPrism ? prism.grade : receiving ? affer.grade : forwarded ? relay.incline : undefined);
  function toggleRelay() {
    native.listenToPlugin?.(!listening);
    relay = { state: listening ? "off" : "waiting" };
  }
  $effect(() => {
    if (!hasRelay) return;
    function stopRelay() {
      native.listenToPlugin?.(false);
      relay = { state: "off" };
    }
    if (!session.on || ui.away || ui.finish || sharing.active) return stopRelay();
    function refresh() {
      if (document.hidden) return;
      try { relay = JSON.parse(native.pluginReadings!()); }
      catch { relay = { state: "unavailable" }; native.listenToPlugin?.(false); }
    }
    function visibility() { if (document.hidden) stopRelay(); }
    document.addEventListener("visibilitychange", visibility);
    refresh();
    const poll = setInterval(refresh, 500);
    return () => {
      clearInterval(poll);
      document.removeEventListener("visibilitychange", visibility);
    };
  });
  $effect(() => () => { if (hasRelay) native.listenToPlugin?.(false); });
  let reader = $state(justRunStatus());
  $effect(() => {
    if (!isTablet || !isTread || ui.away || !session.on || session.auto) {
      reader = { connected: false, enabled: false };
      return;
    }
    reader = justRunStatus();
    const timer = setInterval(() => { reader = justRunStatus(); }, 1000);
    return () => clearInterval(timer);
  });
  let sourcesOpen = $state(false);
  let manual = $derived(session.on && !session.auto);
  let canShowSources = $derived(manual && (hasRelay && !sharing.active || reader.connected && (!sharing.active || reader.enabled)));
  let optionalActive = $derived(reader.enabled || listening || requested);
  $effect(() => {
    if (!canShowSources || ui.finish) sourcesOpen = false;
  });
  function toggleReader() {
    native.readJustRun(!reader.enabled);
    reader = justRunStatus();
  }
</script>

<section class="run wp-{look().pattern} glass-{prefs.glass}" aria-label="Workout details">
  <header><div class="title"><strong>{session.mode === "run" ? "Free run" : "Free walk"}</strong>{#if session.on && !session.auto}<span class="elapsed">Elapsed time</span>{/if}<div class="time">{duration(seconds)}</div></div>
    {#if canCollect && !session.auto && session.on && !ui.away && !sharing.active}
      <button class="bar" disabled={collection === "releasing"}
        aria-pressed={collection === "tracking"}
        onclick={() => native.collectMetrics?.(session.started, collection === "off")}>
        {collection === "off" ? "Enable live metrics" : collection === "connecting" ? "Connecting · Cancel" :
          collection === "tracking" ? "End live metrics" : collection === "releasing" ? "Releasing…" :
          collection === "unconfirmed" ? "Tracking unconfirmed · Dismiss" : "Metrics unavailable · Dismiss"}
      </button>
    {/if}
    {#if native.workoutBar && session.on}
      <button class="bar" aria-pressed={bar} onclick={toggleBar}>{bar ? "Hide Stride stats" : "Show Stride stats"}</button>
    {/if}
    {#if canShowSources}
      <button class="sources" aria-expanded={sourcesOpen} onclick={() => sourcesOpen = !sourcesOpen}>
        {#if optionalActive}<i aria-label="Optional source active" role="img"></i>{/if}
        Data sources
      </button>
    {/if}
    <button onclick={close}>Stride</button></header>
  <div class="body">
    {#if charts}<RunCharts />{:else}
    <div class="stats scene-glass">
      <div class="heart"><span>Heart rate</span><b>{pulse.state === "live" && pulse.bpm ? pulse.bpm : "—"}</b> bpm</div>
      <div class="orb glass-edge distance"><b>{tread.miles && tread.miles < .01 ? "<0.01" : tread.miles?.toFixed(2) ?? "—"}</b><span>Observed miles</span></div>
      <div class="orb glass-edge speed">
        <svg viewBox="0 0 100 100" aria-hidden="true">
          <circle cx="50" cy="50" r="46" pathLength="100" stroke="#ffffff35" stroke-dasharray="75 100"/>
          {#if live && speed != null && speed > 0}
            <circle cx="50" cy="50" r="46" pathLength="100" stroke="#69f4cf" stroke-dasharray="{75 * speed / Math.max(5,Math.ceil(speed/5)*5)} 100"/>
          {/if}
        </svg>
        <b>{speed?.toFixed(1) ?? "—"}</b><span>Speed{forwarded || showPrism ? "" : " · mph"}</span>
        {#if live && speed != null}<small>0 – {Math.max(5,Math.ceil(speed/5)*5)} mph</small>{/if}
      </div>
      <div class="orb glass-edge grade"><b>{incline?.toFixed(1) ?? "—"}</b><span>Incline{forwarded || showPrism ? "" : " · %"}</span></div>
      <div class="lap"><span>Lap {session.laps.length + 1}</span>{duration(Math.max(0,seconds-previous))}</div>
      <div class="pace"><span>Current pace</span>{pace ? pace+" / mi" : "—"}</div>
      <div class="last"><span>Last lap</span>{previous ? duration(previous - (session.laps.at(-2) ?? 0)) : "—"}</div>
    </div>
    {/if}
  </div>
  {#if session.handsFree}
    <p>{!session.on ? "Timer paused" : tread.confirmedRest ? "Hands-free · Saves after two minutes without progress" :
      tread.autoState === "recording" ? "Hands-free · Recording" : "Hands-free · Waiting for distance"}</p>
  {:else if !session.on || session.auto}
    <p>{!session.on ? "Timer paused" : tread.autoState === "recording" ? "Auto recording" : seconds ? "Auto paused · Waiting for distance" : "Auto record · Waiting for distance"}</p>
  {/if}
  {#if session.auto && !session.handsFree}
    <div class="reader">
      <div>
        <strong>Auto record · {session.on ? "This workout only" : "Paused"}</strong>
        <span>Time counts as distance advances with fresh speed and incline. After two minutes without progress, tap Resume timer to listen again.</span>
      </div>
      {#if !session.saved}
        <button onclick={() => { if (bar) toggleBar(); useManualTimer(); }}>Use manual timer</button>
      {/if}
    </div>
  {:else if sourcesOpen && manual && hasRelay && !sharing.active}
    <div class="reader" aria-label="Peloton readings">
      <div>
        <strong>{live ? "Workout Services" : showPrism ? "Prism" : receiving ? "AfferFree" : forwarded ? "Peloton relay" : "No current readings"} · Safety key unknown</strong>
        <span>
          {#if showPrism}
            Decoded on tablet · Units unverified · Display only
          {:else if affer.state === "unavailable"}
            AfferFree unavailable. Requires an already running service with read access.
          {:else if affer.state === "waiting"}
            Checking for AfferFree…
          {:else if affer.state === "connected" && !receiving}
            AfferFree connected · Waiting for fresh Tread data
          {:else if receiving && !live}
            USB readings · Units unverified · Display only
          {:else if relay.state === "unconfirmed"}
            Stride stopped reading. Peloton did not confirm listener removal.
          {:else if forwarded}
            Received {Math.floor(relay.ageMs! / 1000)}s ago · Units unverified · Display only
          {:else if live}
            {listening ? "Using direct readings while the relay listens." : "Using direct readings."} Units provisional.
          {:else if relay.state === "waiting"}
            Waiting for Peloton’s relay to connect.
          {:else if relay.state === "listening"}
            Relay connected · {relay.packets ?? 0} metric updates in {relay.updates ?? 0} messages · Waiting for a fresh pair
          {:else if relay.state === "unsupported"}
            This device or Peloton relay version is unsupported.
          {:else if relay.state === "unavailable"}
            The Peloton relay is unavailable.
          {:else}
            Listen for readings Peloton is already sending. Stops on pause or when you leave this screen.
          {/if}
        </span>
      </div>
      {#if hasAffer}
        <button aria-pressed={requested} onclick={toggleAffer}>
          {requested ? "Disconnect AfferFree" : "Read AfferFree"}
        </button>
      {/if}
      <button aria-pressed={listening} disabled={relay.state === "unconfirmed" || relay.state === "unsupported"} onclick={toggleRelay}>{listening ? "Stop listening" : "Listen to relay"}</button>
    </div>
  {/if}
  {#if sourcesOpen && manual && reader.connected && (!sharing.active || reader.enabled)}
    <div class="reader">
      <div>
        {#if sharing.active}
          <strong>Just Run data hidden while sharing</strong>
        {:else if reader.enabled && reader.display}
          <strong>{justRunValues(reader.display)}</strong>
          <span>Just Run display · {reader.display.age}s ago · {reader.display.speed ? "Speed may be a target. " : ""}Not saved.</span>
        {:else if reader.enabled && reader.waiting === "expired"}
          <strong>Last Just Run reading expired</strong>
          <span>No new reading in the past minute.</span>
        {:else if reader.enabled && reader.waiting === "values"}
          <strong>Just Run screen detected</strong>
          <span>{justRunWaiting(reader)}</span>
        {:else if reader.enabled}
          <strong>Waiting for the Just Run screen</strong>
          <span>The Peloton bar over Stride is outside the reader’s view.</span>
        {:else}
          <strong>Just Run reader off</strong>
          <span>Read displayed metrics and key announcements until you pause. Nothing is saved.</span>
        {/if}
      </div>
      {#if !sharing.active || reader.enabled}
        <button aria-pressed={reader.enabled} onclick={toggleReader}>{reader.enabled ? "Stop reading" : "Read Just Run"}</button>
      {/if}
    </div>
  {/if}
  {#if manual && reader.connected && reader.enabled}
    {#if sharing.active && !sourcesOpen}
      <p>Just Run data hidden while sharing</p>
    {:else if !sharing.active && reader.keyNotice}
      <p class="notice">Peloton announced key {reader.keyNotice.event} · {reader.keyNotice.age}s ago · Current key status unknown</p>
    {/if}
  {/if}
  {#if !sourcesOpen && manual && !sharing.active}
    {#if showPrism || (!live && receiving) || forwarded}
      <p>{showPrism ? "Prism" : receiving ? "AfferFree" : "Peloton relay"} · Units unverified · Display only</p>
    {/if}
    {#if relay.state === "unconfirmed"}
      <p>Stride stopped reading. Peloton did not confirm listener removal.</p>
    {/if}
  {/if}
  <p>
    {#if bar}Stride stats appear over Stride videos and in the return button. Peloton controls its own bar.
    {:else if session.auto}Experimental readings.
    {:else if sourcesOpen}{tread.miles != null ? "Check distance at Finish." : "Enter miles at Finish."}{/if}
    {#if live && (tread.mph == null || tread.grade == null)}Partial reading · display only.{/if}
    Timer controls only. Stride cannot verify belt motion or key status.
  </p>
  <footer>
    <button aria-pressed={charts} onclick={() => charts = !charts}>{charts ? "Gauges" : "Charts"}</button>
    <button onclick={pause}>{session.on ? "Pause" : "Resume"} timer</button>
    <button disabled={!session.on || seconds <= previous} onclick={lap}>Mark lap</button>
    <button class="finish" onclick={reviewSession}>Finish</button>
  </footer>
</section>

<style>
  .run {position:absolute;inset:0;isolation:isolate;z-index:3;padding:2.6vh 4vw 4vh;display:flex;flex-direction:column;overflow-y:auto;color:white;font-variant-numeric:tabular-nums;text-shadow:0 2px 10px #00152188}
  .run::before {content:"";position:fixed;inset:0;z-index:-1;background:linear-gradient(#0312229e,#06172042 34%,#03141bbd 68%,#021319ed)}
  header,footer,.reader {display:flex;align-items:center;gap:.8rem}
  .sources {display:flex;align-items:center;gap:.5rem}
  .sources i {width:.55rem;height:.55rem;border-radius:50%;background:#83f6cf;box-shadow:0 0 0 1px #082e29}
  .sources[aria-expanded="true"] {background:#e3fff5;color:#082e29}
  .notice {color:#ffe5a6;font-weight:600}
  .title {margin-right:auto;font-size:1.15rem}
  .elapsed {display:inline;margin-left:.6rem;font-size:.9rem}
  .time {font-size:3rem;line-height:1.05;letter-spacing:-.04em}
  button,.reader {background:linear-gradient(145deg,#ffffff26,#ffffff08),#0c1a2640;backdrop-filter:blur(14px);box-shadow:inset 0 0 0 1px #ffffff50,0 7px 22px #04122227}
  button {padding:.85rem 1.35rem;border-radius:3rem;font-size:1.05rem;font-weight:600;color:white;white-space:nowrap}
  button:disabled {opacity:.52}
  button[aria-pressed="true"],.finish {background:#adf7dc;color:#082e29}
  .body {flex:1;display:grid;place-items:center;padding:.5rem 0}
  .stats {display:grid;grid-template-columns:repeat(12,1fr);width:min(72vw,128vh);align-items:center;justify-items:center;row-gap:1.4vh;text-align:center;font-size:1.5rem}
  .stats div {grid-column:span 3}
  .stats .orb {grid-row:1;grid-column:span 4;border-radius:50%;width:min(17vw,29vh);aspect-ratio:1;display:flex;flex-direction:column;justify-content:center;position:relative}
  .stats .grade {grid-column:1/5}
  .stats .speed {grid-column:5/9;width:min(23vw,39vh)}
  .stats .distance {grid-column:9/13}
  .orb b {font-size:min(5vw,9vh);font-weight:350;letter-spacing:-.055em}
  .distance b {font-size:min(4.15vw,7.4vh)}
  .speed b {font-size:min(7.8vw,13vh)}
  svg {position:absolute;inset:0;width:100%;fill:none;stroke-width:1.9;stroke-linecap:round;transform:rotate(135deg)}
  span,small {display:block;font-size:1rem;color:#ffffffdc}
  small {font-size:.8rem;margin-top:.4rem}
  .heart b {color:#ffadc1;font-weight:500}
  .reader {border-radius:1.25rem;padding:.6rem 1rem;margin-top:.4rem;font-size:1rem}
  .reader div {margin-right:auto}
  .reader span {font-size:.89rem}
  p {margin:.6rem 0;text-align:center;color:#fffe;font-size:.9rem}
  footer {justify-content:center}
  footer button {min-width:12rem;font-size:1.14rem}
  @media(max-height:600px) { .run {padding-block:1vh} .time {font-size:2rem} button {padding:.65rem 1rem} }
</style>
