<script lang="ts">
  import Sheet from "./lib/Sheet.svelte";
  import { weather, prefs, refreshWeather, ui } from "./lib/store.svelte";
  import { onMount } from "svelte";
  let { close }: { close: () => void } = $props();
  onMount(() => { if (!weather.loading) void refreshWeather(); });
  function hour(time:string) {
    const h = Number(time.slice(11,13));
    return prefs.clock24 ? time.slice(11,16) : (h%12 || 12) + (h<12 ? " AM" : " PM");
  }
</script>

<Sheet wide title={prefs.place?.name ?? "Weather"} onclose={close}>
  <div class="controls">
    <button onclick={() => ui.settings = "weather"}>{prefs.place ? "Change town" : "Choose a town"}</button>
    <span role="status">{weather.loading ? "Refreshing…" : weather.failed ? (weather.data ? "Offline · Last forecast" : "Forecast unavailable") : weather.data ? "Local forecast · " + weather.data.time.replace("T"," ") : "Select a town for live weather"}</span>
    {#if prefs.place}<button disabled={weather.loading} onclick={refreshWeather}>Refresh</button>{/if}
  </div>
  {#if weather.data}
    {const current = $derived(weather.data)}
    <div class="now">
      <strong>{current.temperature}°F</strong>
      <div>{current.condition}<small>Feels like {current.feels}</small></div>
      <div>{current.wind}<small>Wind</small></div>
      <div>{current.humidity}<small>Humidity</small></div>
    </div>
    <h3>Next eight hours</h3>
    <div class="hours">
      {#each current.hours as h}
        <div>{hour(h.time)}<b>{h.temp}</b><span>{h.condition === "Clear" && !h.day ? "Clear night" : h.condition}</span><em>{h.rain}</em></div>
      {/each}
    </div>
    <h3>Seven days</h3>
    <div class="week">
      {#each current.days as d,i}
        <div>{i ? new Date(d.date+"T12:00").toLocaleDateString("en-US",{weekday:"short"}) : "Today"}<b>{d.high} <small>{d.low}</small></b><span>{d.condition}</span><em>{d.rain}</em></div>
      {/each}
    </div>
  {/if}
  <small>Open-Meteo · Times local to town · Percentages show the chance of precipitation</small>
</Sheet>

<style>
  .controls,.now {display:flex;align-items:center;justify-content:space-between;gap:1rem}
  button {background:#ffffff21;border-radius:2rem;padding:.8rem 1.2rem}
  .now {padding:1rem 2rem;border-radius:1.4rem;background:linear-gradient(120deg,#165b82,#338779);font-size:1.35rem}
  strong {font-size:3.3rem;font-weight:450}
  small,span {display:block;color:#ffffffcd;font-size:.9rem}
  h3 {margin:0 0 -.6rem}
  .hours,.week {display:grid;grid-template-columns:repeat(8,1fr);gap:.45rem}
  .week {grid-template-columns:repeat(7,1fr)}
  .hours div,.week div {display:flex;flex-direction:column;text-align:center;gap:.45rem;background:#ffffff12;padding:.7rem .1rem;border-radius:.9rem}
  b {font-size:1.35rem} b small {display:inline;font-weight:400}
  em {color:#8cdcff;margin-top:auto;font-style:normal}
</style>
