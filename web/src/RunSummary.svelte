<script lang="ts">
  import { duration } from "./lib/activity";
  let { more }: {more?: Record<string,number|string>} = $props();
  const parse = (v?:string|number) => v ? String(v).split(",").map(Number) : [];
  let splits = $derived(parse(more?.mile_splits));
  let zones = $derived(parse(more?.zone_seconds));
</script>
{#if splits.length || zones.length}
  <details>
    <summary>{splits.length ? "Mile splits" : ""}{splits.length && zones.length ? " · " : ""}{zones.length ? "Heart rate zones" : ""}</summary>
    {#if splits.length}<div>Observed miles {#each splits as s,i}<span>Mi {i+1} · {s ? duration(s) : "—"}</span>{/each}</div>{/if}
    {#if zones.length}<div>Max {more?.zone_max} bpm {#each zones as s,i}<span>Z{i+1} · {duration(s)}</span>{/each}</div>{/if}
  </details>
{/if}
<style>
  details {font-size:.87rem;padding:.45rem 1rem;max-height:8rem;overflow:auto;flex-shrink:0}
  summary {cursor:pointer;color:#77e8ce}
  div {display:flex;align-items:center;gap:.4rem;flex-wrap:wrap;margin-top:.4rem}
  span {background:#ffffff15;padding:.25rem .55rem;border-radius:.45rem}
</style>
