<script lang="ts">
  import { trend, session } from "./lib/store.svelte";
  import { duration } from "./lib/activity";
  const series = [{key:"mph",label:"Speed",unit:"mph",color:"#6df4cc"},{key:"grade",label:"Incline",unit:"%",color:"#ffc87c"}] as const;
  let last = $derived(trend.points.at(-1));
  function graph(key:"mph"|"grade") {
    const vals = trend.points.map(p=>p[key] ?? 0);
    const low = Math.min(0,...vals), high = Math.max(1,Math.ceil(Math.max(...vals)));
    let pen=false, path="";
    for (const p of trend.points) {
      const n=p[key];
      if (n == null) { pen=false; continue; }
      const x=119-(last!.at-p.at), y=98-96*(n-low)/(high-low);
      path += (pen && !p.gap ? "L":"M")+x+" "+y+"h0.01";
      pen=true;
    }
    return {low,high,path};
  }
</script>
<div class="charts">
  {#each series as line}
    {@const plot = graph(line.key)}
    <section style:color={line.color}>
      <strong>{line.label} · {session.on ? last?.[line.key]?.toFixed(1) ?? "—" : "Paused"} {line.unit}</strong>
      <small>Last 2 min · {plot.low} to {plot.high} {line.unit}</small>
      <svg viewBox="0 0 120 100" preserveAspectRatio="none" aria-label={line.label}>
        <path d="M0 2H120 M0 50H120 M0 98H120" stroke="#ffffff40" vector-effect="non-scaling-stroke"/>
        <path d={plot.path} fill="none" stroke="currentColor" stroke-width="4" stroke-linecap="round" stroke-linejoin="round" vector-effect="non-scaling-stroke"/>
      </svg>
    </section>
  {/each}
  <section><strong>{trend.splits.length ? "Mile "+trend.splits.length+" · "+(trend.splits.at(-1) ? duration(trend.splits.at(-1)!) : "—") : "First mile in progress"}</strong><small>Observed mile splits</small></section>
  <section><strong>{session.on && last?.zone ? "Zone "+last.zone : "Heart rate zones"}</strong>
    <small>{trend.max ? trend.zones.map((s,i)=> "Z"+(i+1)+" "+duration(s)).join(" · ") : "Set maximum bpm in Recording to enable"}</small>
  </section>
</div>
<style>
  .charts {width:92%;display:grid;grid-template-columns:1fr 1fr;gap:1rem}
  section {padding:1rem 1.4rem;background:#0a15248c;border:1px solid #ffffff38;border-radius:1.6rem}
  strong,small {display:block}
  strong {font-size:1.35rem}
  small {color:#ffffffcb;margin-top:.3rem}
  svg {display:block;width:100%;height:19vh;margin-top:.8rem}
</style>
