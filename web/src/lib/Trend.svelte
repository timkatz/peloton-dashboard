<script lang="ts">
  // Minutes or miles as stacked columns, heart rate as dots. Drag or tap to read a column.
  import { COLORS, type Bucket, type Kind, type Measure, type Span } from "./activity";
  let { data, span, measure, goal, fill = false }: { data: Bucket[]; span: Span; measure: Measure; goal?: number; /** As tall as what it sits in, rather than a fixed height. */ fill?: boolean } = $props();

  // Drawn at its real width, so the words are the same size on a phone and on the tablet.
  let W = $state(1000);
  let tall = $state(250);
  let H = $derived(fill ? Math.max(110, tall) : 250);
  const LEFT = 54, BOTTOM = 26, TOP = 14;
  const UNITS = { minutes: "min", miles: "mi", bpm: "BPM" };
  let picked = $state<number | null>(null);
  let dots = $derived(measure === "bpm");
  let raw = $derived(Math.max(goal ?? 0, ...data.map((b) => (dots ? Math.max(b.walk, b.run, b.other) : b.walk + b.run + b.other))));
  let step = $derived([0.5, 1, 2, 5, 10, 20, 30, 50, 60, 100, 150, 200, 300, 500, 1000, 2000, 5000, 10000, 20000].find((s) => (raw - (dots ? 60 : 0)) / s <= 4) ?? 50000);
  let low = $derived(dots ? 60 : 0);
  let high = $derived(Math.max(low + step, low + Math.ceil((raw - low) / step) * step));
  let ticks = $derived(Array.from({ length: Math.round((high - low) / step) + 1 }, (_, i) => low + i * step));
  const y = (v: number) => H - BOTTOM - ((v - low) / (high - low)) * (H - BOTTOM - TOP);
  let band = $derived((W - LEFT) / data.length);
  let bar = $derived(Math.min(24, band * 0.62));
  const x = (i: number) => LEFT + band * (i + 0.5);
  const show = (v: number) => (measure === "miles" ? v.toFixed(1) : Math.round(v).toLocaleString());
  // Rounded on top, square where it sits.
  const column = (i: number, from: number, to: number) => {
    const l = x(i) - bar / 2, r = Math.min(4, to - from > 0 ? (y(from) - y(to)) : 0);
    return `M${l} ${y(from)}V${y(to) + r}q0 ${-r} ${r} ${-r}h${bar - 2 * r}q${r} 0 ${r} ${r}V${y(from)}z`;
  };
  const KINDS: Kind[] = ["walk", "run", "other"];
  /** The pieces of one column, bottom up. */
  const pieces = (b: Bucket) => { let from = 0; return KINDS.filter((k) => b[k]).map((k, n) => ({ k, n, from, to: (from += b[k]) })); };
  const every = $derived(span === "days" ? 7 : W < 560 && data.length > 8 ? 3 : span === "weeks" ? 2 : 1);
  function read(e: PointerEvent) {
    const box = (e.currentTarget as Element).getBoundingClientRect();
    const i = Math.floor((((e.clientX - box.left) / box.width) * W - LEFT) / band);
    picked = i >= 0 && i < data.length ? i : null;
  }
  let hit = $derived(picked === null ? undefined : data[picked]);
</script>

<div class="chart" class:fill bind:clientWidth={W} bind:clientHeight={tall}>
  <svg viewBox="0 0 {W} {H}" role="img" aria-label="{UNITS[measure]} over time" onpointerdown={read} onpointermove={read} onpointerleave={() => (picked = null)}>
    {#each ticks as t (t)}
      <line x1={LEFT} x2={W} y1={y(t)} y2={y(t)} class="grid" /><text x={LEFT - 10} y={y(t) + 5} text-anchor="end">{t.toLocaleString()}</text>
    {/each}
    {#if picked !== null}<rect x={LEFT + band * picked} y={TOP} width={band} height={H - BOTTOM - TOP} rx="6" class="cursor" />{/if}
    {#each data as b, i (b.from.getTime())}
      {#if dots}{#each KINDS as k (k)}{#if b[k]}<circle cx={x(i)} cy={y(b[k])} r="6" fill={COLORS[k]} class="ring" />{/if}{/each}
      {:else}{#each pieces(b) as p (p.k)}<path d={column(i, p.from, p.to)} fill={COLORS[p.k]} transform={p.n ? `translate(0 ${-2 * p.n})` : undefined} />{/each}{/if}
      {#if (data.length - 1 - i) % every === 0}<text x={i === data.length - 1 && band < 64 ? W : x(i)} y={H - 6} text-anchor={i === data.length - 1 && band < 64 ? "end" : "middle"}>{b.from.toLocaleDateString(undefined, span === "years" ? { year: "numeric" } : span === "months" ? { month: "short" } : { month: "short", day: "numeric" })}</text>{/if}
    {/each}
    {#if goal}<line x1={LEFT} x2={W} y1={y(goal)} y2={y(goal)} class="goal" /><text x={W} y={y(goal) - 7} text-anchor="end">Goal {goal}</text>{/if}
  </svg>
  {#if hit && picked !== null}
    <div class="tip" style="left: {(x(picked) / W) * 100}%; transform: translateX({picked < data.length / 4 ? '0' : picked > (data.length * 3) / 4 ? '-100%' : '-50%'})">
      <b>{hit.name}</b>
      {#each KINDS as k (k)}{#if hit[k]}<span><i style="background: {COLORS[k]}"></i>{show(hit[k])} {UNITS[measure]}{k === "other" ? " other" : ""}</span>{/if}{/each}
      {#if !hit.count}<span>Nothing recorded</span>{/if}
    </div>
  {/if}
</div>

<style>
  .chart { position: relative; }
  svg { display: block; width: 100%; height: 250px; touch-action: pan-y; }
  /* Lifted out of the flow, so the drawing never decides the height it is measured from. */
  .fill { height: 100%; }
  .fill svg { position: absolute; inset: 0; height: 100%; }
  text { font-size: 14px; fill: var(--label-2); font-variant-numeric: tabular-nums; }
  .grid { stroke: rgba(255, 255, 255, 0.09); }
  .goal { stroke: var(--label-2); stroke-width: 1.5; stroke-dasharray: 6 4; }
  .cursor { fill: rgba(255, 255, 255, 0.06); }
  .ring { stroke: var(--material); stroke-width: 2; }
  .tip { position: absolute; top: 0; pointer-events: none; display: flex; flex-direction: column; gap: 0.15rem; padding: 0.55rem 0.8rem; border-radius: 0.8rem; background: #3a3a44; box-shadow: 0 0.5rem 1.4rem rgba(0, 0, 0, 0.45); font-size: 0.9375rem; white-space: nowrap; }
  .tip span { display: flex; align-items: center; gap: 0.45rem; }
  .tip i { width: 0.6rem; height: 0.6rem; border-radius: 50%; }
</style>
