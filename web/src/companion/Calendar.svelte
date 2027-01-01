<script lang="ts">
  import { total, type Workout } from "../lib/activity";
  let { month, day = $bindable(), list, shift }: {
    month:Date; day:number; list:Workout[]; shift:(delta:number)=>void
  } = $props();
  let days = $derived(new Date(month.getFullYear(),month.getMonth()+1,0).getDate());
  let totals = $derived.by(() => {
    const result = Array<number>(32).fill(0);
    for (const w of list) {
      const d = new Date(w.at).getDate();
      result[d] = result[d]! + w.minutes;
    }
    return result;
  });
  let most = $derived(Math.max(1,...totals));
</script>
<header>
  <button aria-label="Previous month" onclick={() => shift(-1)}>‹</button>
  <button onclick={() => day = 0}>{month.toLocaleDateString("en-US",{month:"long",year:"numeric"})}</button>
  <button aria-label="Next month" onclick={() => shift(1)}>›</button>
</header>
<div class="month">
  {#each ["Mon","Tue","Wed","Thu","Fri","Sat","Sun"] as label}<span>{label}</span>{/each}
  {#each Array(days) as _,i}
    {const minutes = $derived(totals[i+1]!)}
    <button style:grid-column={i === 0 ? (month.getDay()+6)%7+1 : undefined}
      style:background={minutes ? "rgba(25,174,144,"+(.32+.55*minutes/most)+")" : undefined}
      aria-pressed={day === i+1} onclick={() => day = day === i+1 ? 0 : i+1}>
      {i+1}{#if minutes}<small>{minutes} min</small>{/if}
    </button>
  {/each}
</div>
<footer>{list.length} workouts · {total(list,"minutes")} min · {total(list,"miles").toFixed(2)} mi</footer>
<style>
  header {display:flex;justify-content:space-between;align-items:center;margin:.4rem 0}
  button {border-radius:.7rem;background:#ffffff10;padding:.25rem;font-weight:600}
  header button {min-width:2.75rem;min-height:2.75rem;font-size:1.1rem}
  header button:nth-child(2) {background:none}
  .month {display:grid;grid-template-columns:repeat(7,minmax(0,1fr));grid-template-rows:auto;grid-auto-rows:minmax(3rem,1fr);gap:.32rem;text-align:center;flex:1}
  button[aria-pressed=true] {outline:2px solid white;outline-offset:-2px}
  span,footer,small {font-size:.82rem;color:#fffd}
  small {display:block;font-size:clamp(.58rem,1.2vw,.76rem)}
  footer {margin-top:.75rem;text-align:center}
</style>
