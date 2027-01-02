<script lang="ts">
  import { prefs, save } from "./lib/store.svelte";

  let { disabled = false }: { disabled?: boolean } = $props();
</script>

<div class="section">
  <div class="item"><span>Hands-free recording</span>
    <button class="switch" role="switch" aria-label="Hands-free recording" aria-checked={prefs.handsFree}
      {disabled} onclick={() => { prefs.handsFree = !prefs.handsFree; save(); }}></button>
  </div>
</div>
<p>This follows your profile across paired Treads that support recording. Changes apply to the next workout after sync.</p>
<p>Leave Stride open with Walk or Run selected. When Peloton shares speed, incline and distance, Stride can record even with another app in front. It saves after a measured stop and two minutes without progress. If no readings arrive, use Start walk or Start run instead.</p>
