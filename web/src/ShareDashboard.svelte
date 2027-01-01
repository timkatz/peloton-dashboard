<script lang="ts">
  import { shareDashboard, sharing } from "./lib/view.svelte";
  let code = $state("");
</script>

<h3>Share dashboard</h3>
<p>In the companion, open Settings → Tablets → View dashboard. Enter the viewing code below. Only share with someone you trust. The dashboard and workout details can show names, photos, location and heart rate.</p>
<div class="row">
  <input type="text" aria-label="Viewing code" placeholder="10-digit viewing code" inputmode="numeric"
    autocomplete="off" maxlength="10" bind:value={code} disabled={sharing.joining} />
  <button class="plain" onclick={() => void shareDashboard(code)} disabled={sharing.joining || !/^\d{10}$/.test(code)}>
    {sharing.joining ? "Connecting…" : "Share for 2 minutes"}
  </button>
</div>
{#if sharing.message}<p role="status">{sharing.message}</p>{/if}
<p>View only. Leaving Stride or opening settings ends sharing. Never enter a Tread Lock code here.</p>

<style>
  h3 { margin: .5rem 0 0; }
  input { flex: 1.2; min-width: 0; font-variant-numeric: tabular-nums; }
  .row button:enabled { background: var(--blue); }
</style>
