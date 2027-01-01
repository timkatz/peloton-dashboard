<script lang="ts">
  import { reviewSession, session, ui, useManualTimer } from "./lib/store.svelte";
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
  function toggleReader() {
    native.readJustRun(!reader.enabled);
    reader = justRunStatus();
  }
</script>

<section class="run" aria-label="Workout details">
  <header><strong>{session.mode === "run" ? "Free run" : "Free walk"}</strong>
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
    <button onclick={close}>Stride</button></header>
  <div class="body">
    <div class="time">
      <span>{!session.on ? "Timer paused" : !session.auto ? "Elapsed time" :
        tread.autoState === "recording" ? "Auto recording" : seconds ? "Auto paused · Waiting for distance" : "Auto record · Waiting for distance"}</span>
      <b>{duration(seconds)}</b>
      {#if pace}<div>{pace} / mi · Current pace</div>{/if}
      <div>Lap {session.laps.length + 1} · {duration(Math.max(0, seconds - previous))}</div>
      {#if previous}<small>Last lap · {duration(previous - (session.laps.at(-2) ?? 0))}</small>{/if}
    </div>
    <div class="stats">
      <div><span>Heart rate</span><b>{pulse.state === "live" && pulse.bpm ? pulse.bpm : "—"}</b> bpm</div>
      <div><span>Observed miles</span><b>{tread.miles?.toFixed(2) ?? "—"}</b></div>
      <div><span>Speed</span><b>{speed?.toFixed(1) ?? "—"}</b>{forwarded ? "" : " mph"}</div>
      <div><span>Incline</span><b>{incline?.toFixed(1) ?? "—"}</b>{forwarded ? "" : " %"}</div>
    </div>
  </div>
  {#if session.auto}
    <div class="reader">
      <div>
        <strong>Auto record · {session.on ? "This workout only" : "Paused"}</strong>
        <span>Time counts as distance advances with fresh speed and incline. After two minutes without progress, tap Resume timer to listen again.</span>
      </div>
      {#if !session.saved}
        <button onclick={() => { if (bar) toggleBar(); useManualTimer(); }}>Use manual timer</button>
      {/if}
    </div>
  {:else if session.on && hasRelay && !sharing.active}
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
  {#if !session.auto && session.on && reader.connected}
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
        {#if !sharing.active && reader.enabled && reader.keyNotice}
          <span>Peloton announced key {reader.keyNotice.event} · {reader.keyNotice.age}s ago · Current key status unknown</span>
        {/if}
      </div>
      {#if !sharing.active || reader.enabled}
        <button aria-pressed={reader.enabled} onclick={toggleReader}>{reader.enabled ? "Stop reading" : "Read Just Run"}</button>
      {/if}
    </div>
  {/if}
  <p>{#if bar}Stride stats appear over Stride videos and in the return button. Peloton controls its own bar.{:else}{live && (tread.mph == null || tread.grade == null) ? "Partial reading · display only. " : ""}{session.auto ? "Experimental readings." : tread.miles != null ? "Check distance at Finish." : "Enter miles at Finish."} Timer controls only.{/if} Stride cannot verify belt motion or key status.</p>
  <footer>
    <button onclick={pause}>{session.on ? "Pause" : "Resume"} timer</button>
    <button disabled={!session.on || seconds <= previous} onclick={lap}>Mark lap</button>
    <button class="finish" onclick={reviewSession}>Finish</button>
  </footer>
</section>

<style>
  .run { position: absolute; inset: 0; z-index: 3; padding: 2rem 4rem 4rem; display: flex; flex-direction: column; overflow-y: auto; background: linear-gradient(125deg, #103e3c, #0c202c 54%, #101622); color: white; font-variant-numeric: tabular-nums; }
  header, footer, .body { display: flex; justify-content: space-between; align-items: center; gap: 1rem; }
  header { font-size: 1.6rem; }
  .bar { margin-left: auto; font-size: 1.05rem; }
  .bar + .bar { margin-left: 0; }
  .bar[aria-pressed="true"] { background: #a0f3d3; color: #08312c; }
  .body { flex: 1; }
  .time { font-size: 1.6rem; }
  span, small, p { display: block; color: #c9dcd9; font-size: 1.1rem; }
  small { margin-top: 0.65rem; }
  .time b { display: block; font-size: 9vw; line-height: 1.2; letter-spacing: -0.05em; margin-bottom: 1rem; }
  .stats { display: grid; grid-template-columns: repeat(2, 1fr); gap: 0.8rem; width: 42%; }
  .stats div { padding: 1.3rem; background: #ffffff10; border-radius: 1.3rem; }
  .stats b { font-size: 3rem; }
  .reader { display: flex; align-items: center; justify-content: space-between; gap: 1rem; padding: 0.8rem 1.2rem; margin-bottom: 1rem; border-radius: 1.3rem; background: #a0f3d311; }
  .reader strong { font-size: 1.2rem; }
  .reader span { margin-top: 0.25rem; font-size: 1rem; }
  .reader button { flex-shrink: 0; font-size: 1.05rem; }
  .reader button[aria-pressed="true"] { background: #a0f3d3; color: #08312c; }
  @media (max-height: 43rem) {
    .run { padding-block: 1rem; overflow-y: auto; }
    .stats div { padding: 0.75rem; }
    .stats b { font-size: 2.1rem; }
    .time b { font-size: 7vw; }
  }
  p { text-align: center; margin: 0 0 1.3rem; }
  button { padding: 1rem 1.8rem; background: #ffffff20; border-radius: 3rem; font-size: 1.2rem; font-weight: 600; color: white; }
  footer button { flex: 1; padding: 1.3rem; font-size: 1.4rem; }
  button:disabled { opacity: 0.45; }
  .finish { background: #a0f3d3; color: #08312c; }
</style>
