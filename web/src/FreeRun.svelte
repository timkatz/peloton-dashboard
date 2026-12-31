<script lang="ts">
  import { session, ui } from "./lib/store.svelte";
  import type { Heart, Readings } from "./lib/native";
  import { duration } from "./lib/activity";

  let { pulse, tread, seconds, pause, close, lap }: {
    pulse: Heart; tread: Readings; seconds: number; pause: () => void; close: () => void; lap: () => void;
  } = $props();
  let previous = $derived(session.laps.at(-1) ?? 0);
  let live = $derived(session.on && tread.mph != null && tread.grade != null);
</script>

<section class="run" aria-label="Workout details">
  <header><strong>{session.mode === "run" ? "Free run" : "Free walk"}</strong>
    <button onclick={close}>Dashboard</button></header>
  <div class="body">
    <div class="time">
      <span>{session.on ? "Elapsed time" : "Timer paused"}</span>
      <b>{duration(seconds)}</b>
      <div>Lap {session.laps.length + 1} · {duration(Math.max(0, seconds - previous))}</div>
      {#if previous}<small>Last lap · {duration(previous - (session.laps.at(-2) ?? 0))}</small>{/if}
    </div>
    <div class="stats">
      <div><span>Heart rate</span><b>{pulse.state === "live" && pulse.bpm ? pulse.bpm : "—"}</b> bpm</div>
      <div><span>Observed miles</span><b>{tread.miles?.toFixed(2) ?? "—"}</b></div>
      <div><span>Speed</span><b>{live ? tread.mph?.toFixed(1) : "—"}</b> mph</div>
      <div><span>Incline</span><b>{live ? tread.grade?.toFixed(1) : "—"}</b> %</div>
    </div>
  </div>
  <p>{!live && session.on ? "No live Tread readings. Enter miles at Finish." : "Check distance at Finish."} Timer controls only. Use the Tread controls for the belt.</p>
  <footer>
    <button onclick={pause}>{session.on ? "Pause" : "Resume"} timer</button>
    <button disabled={!session.on || seconds <= previous} onclick={lap}>Mark lap</button>
    <button class="finish" onclick={() => (ui.finish = true)}>Finish</button>
  </footer>
</section>

<style>
  .run { position: absolute; inset: 0; z-index: 3; padding: 2rem 4rem 4rem; display: flex; flex-direction: column; background: linear-gradient(125deg, #103e3c, #0c202c 54%, #101622); color: white; font-variant-numeric: tabular-nums; }
  header, footer, .body { display: flex; justify-content: space-between; align-items: center; gap: 1rem; }
  header { font-size: 1.6rem; }
  .body { flex: 1; }
  .time { font-size: 1.6rem; }
  span, small, p { display: block; color: #c9dcd9; font-size: 1.1rem; }
  small { margin-top: 0.65rem; }
  .time b { display: block; font-size: 9vw; line-height: 1.2; letter-spacing: -0.05em; margin-bottom: 1rem; }
  .stats { display: grid; grid-template-columns: repeat(2, 1fr); gap: 0.8rem; width: 42%; }
  .stats div { padding: 1.3rem; background: #ffffff10; border-radius: 1.3rem; }
  .stats b { font-size: 3rem; }
  p { text-align: center; margin: 0 0 1.3rem; }
  button { padding: 1rem 1.8rem; background: #ffffff20; border-radius: 3rem; font-size: 1.2rem; font-weight: 600; color: white; }
  footer button { flex: 1; padding: 1.3rem; font-size: 1.4rem; }
  button:disabled { opacity: 0.45; }
  .finish { background: #a0f3d3; color: #08312c; }
</style>
