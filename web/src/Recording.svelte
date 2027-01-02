<script lang="ts">
  import { prefs, save } from "./lib/store.svelte";

  let { disabled = false }: { disabled?: boolean } = $props();
</script>

<div class="section">
  <div class="item"><span>Hands-free recording</span>
    <button class="switch" role="switch" aria-label="Hands-free recording" aria-checked={prefs.handsFree}
      {disabled} onclick={() => { prefs.handsFree = !prefs.handsFree; save(); }}></button>
  </div>
  <label class="item">Maximum heart rate (bpm)
    <input type="number" min="0" max="300" step="1" {disabled} placeholder="Off" value={prefs.maxBpm || ""}
      onchange={e => {
        const input = e.currentTarget;
        if (input.validity.valid) { prefs.maxBpm = Number(input.value); save(); }
        input.value = String(prefs.maxBpm || "");
      }} />
  </label>
</div>
<p>Leave blank to turn zones off. Zones 2–5 start at 60%, 70%, 80% and 90% of your maximum. Only observed heart rate counts.</p>
<p>This follows your profile across paired Treads that support recording. Changes apply to the next workout after sync.</p>
<p>Leave Stride open with Walk or Run selected. When Peloton shares speed, incline and distance, Stride can record even with another app in front. It saves after a measured stop and two minutes without progress. If no readings arrive, use Start walk or Start run instead.</p>
