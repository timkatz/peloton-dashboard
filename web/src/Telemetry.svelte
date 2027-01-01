<script lang="ts">
  import { onMount } from "svelte";
  import { native, type TreadTelemetry, type TreadReceipts, type RelayReport } from "./lib/native";
  import { duration } from "./lib/activity";

  const messages = {
    unsupported: "Unsupported Workout Services version",
    unavailable: "Workout Services unavailable",
    waiting: "Waiting for Peloton’s service",
    listening: "Connected · waiting for readings",
    invalid: "No usable reading in the last update",
    expired: "Last reading expired",
    received: "Update received",
  };
  let data = $state<TreadTelemetry>({ state: "unavailable" });
  let report = $state<TreadReceipts | null>(null);
  let relay = $state<RelayReport | null>(null);
  let callbacks = $derived(report ? report.PAIR + report.SINGLE + report.DEFAULTS + report.INVALID +
    report.MISSING_MAP + report.OTHER + report.UNREADABLE : 0);

  onMount(() => {
    let timer: ReturnType<typeof setInterval>;
    function close() {
      clearInterval(timer);
      data = { state: "unavailable" };
      native.closeTreadTelemetry?.();
    }
    function refresh() {
      try {
        data = JSON.parse(native.treadTelemetry!());
      } catch {
        data = { state: "unavailable" };
      }
    }
    function visibility() {
      if (document.hidden) return close();
      try { report = JSON.parse(native.treadReceipts?.() ?? "null"); }
      catch { report = null; }
      try { relay = JSON.parse(native.relayReport?.() ?? "null"); }
      catch { relay = null; }
      refresh();
      timer = setInterval(refresh, 1000);
    }
    visibility();
    document.addEventListener("visibilitychange", visibility);
    return () => {
      document.removeEventListener("visibilitychange", visibility);
      close();
    };
  });
</script>

{#snippet keyFields(counts: TreadReceipts | RelayReport)}
  {#if counts.treadMaps > 0}
    <p class="canvas-note">Possible safety-key field · {counts.keyFieldMaps} of {counts.treadMaps} Tread messages.
      Key position remains unknown.</p>
  {/if}
{/snippet}

<section class="section" aria-label="Tread telemetry">
  <div class="item"><b>Tread telemetry</b><span class="value">{messages[data.state]}{data.ageMs != null ? ` · ${Math.floor(data.ageMs / 1000)}s ago` : ""}</span></div>
  <div class="metrics">
    <div>Speed<strong>{data.mph == null ? "—" : data.mph.toFixed(1) + " mph"}</strong></div>
    <div>Incline<strong>{data.grade == null ? "—" : data.grade.toFixed(1) + "%"}</strong></div>
    <div>Safety key<strong>Unknown</strong></div>
  </div>
  {#if data.state === "waiting"}
    <p class="canvas-note">Peloton’s Workout Services hasn’t connected to Stride. Dashes mean no data. The Stride timer cannot start this feed.</p>
  {:else if data.state === "listening"}
    <p class="canvas-note">The listener is connected. Speed and incline appear when Peloton sends a usable reading.</p>
  {:else if data.state === "received"}
    <p class="canvas-note">Units are provisional. The time shows when Stride received this update.</p>
  {:else if data.state === "expired"}
    <p class="canvas-note">No update in the last five seconds. Stride cleared the old values.</p>
  {/if}
  <p class="canvas-note">This feed does not report the safety key. Never use these readings to judge whether the belt is safe.</p>
</section>

{#if relay}
  <section class="section" aria-label="Last relay check">
    <div class="item"><b>Last relay check</b><span class="value">{relay.updates} messages</span></div>
    <p class="canvas-note">
      {#if relay.outcome === "unconfirmed"}
        Stride stopped reading. Peloton didn’t confirm listener removal.
      {:else if relay.outcome === "unavailable"}
        The relay became unavailable.
      {:else if !relay.registrations}
        The check ended before the listener connected.
      {:else if !relay.updates}
        The relay connected but sent no messages.
      {:else if !relay.metrics}
        No readable metric updates arrived.
      {:else if !relay.pairs}
        Metric updates arrived without a usable speed and incline pair.
      {:else}
        Speed and incline arrived together in {relay.pairs} of {relay.metrics} metric updates.
      {/if}
    </p>
    <details>
      <summary>Relay details</summary>
      <p class="canvas-note">Connections {relay.registrations} · Disconnects {relay.disconnects}<br />
        Metric updates {relay.metrics} · Usable pairs {relay.pairs} · Unreadable messages {relay.unreadable}<br />
        Counts clear on the next check or when Stride restarts.</p>
      {@render keyFields(relay)}
    </details>
  </section>
{/if}

{#if native.treadReceipts}
  <section class="section" aria-label="Background listener">
    <div class="item"><b>Last time away from Stride</b>
      {#if report}<span class="value">{duration(report.seconds)}</span>{/if}
    </div>
    {#if report}
      <p class="canvas-note">
        {#if report.PAIR}
          Speed and incline arrived together in {report.PAIR} of {callbacks} messages.
        {:else if report.SINGLE}
          Speed or incline arrived alone in {report.SINGLE} messages. No paired readings.
        {:else if callbacks}
          Stride received messages without usable speed or incline.
        {:else if report.initial === "listening" || report.registrations}
          The listener connected but received no messages.
        {:else}
          No listener connection during this interval.
        {/if}
      </p>
      <details>
        <summary>Listener details</summary>
        <p class="canvas-note">At departure · {messages[report.initial]}<br />
          New connections {report.registrations} · Disconnects {report.disconnects} · Failures {report.failures}<br />
          Pairs {report.PAIR} · Single fields {report.SINGLE} · Defaults {report.DEFAULTS} · Invalid {report.INVALID}<br />
          No Tread map {report.MISSING_MAP} · Other messages {report.OTHER} · Unreadable {report.UNREADABLE}</p>
        {@render keyFields(report)}
      </details>
    {:else}
      <p class="canvas-note">No background report yet. Restarting Stride clears the report.</p>
    {/if}
  </section>
{/if}

<style>
  .metrics { display: grid; grid-template-columns: repeat(3, 1fr); margin: 0 .95rem .9rem; gap: .5rem; }
  .metrics div { color: var(--label-2); font-size: .9rem; }
  strong { display: block; margin-top: .25rem; color: var(--ink); font-size: 1.38rem; font-variant-numeric: tabular-nums; }
  .value { text-align: right; }
  summary { padding: .75rem .95rem; cursor: pointer; }
</style>
