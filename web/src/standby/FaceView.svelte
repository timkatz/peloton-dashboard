<script lang="ts">
  // One face drawn with its own color, typeface and choices.
  import { prefs, weather } from "../lib/store.svelte";
  import { tintById, tintStyle } from "../lib/wallpapers";
  import type { StandbyFace } from "./faces";
  import { fontStyle } from "./fonts";

  let { face, now }: { face: StandbyFace; now: Date } = $props();
  let mine = $derived(prefs.faces[face.id]);
  let options = $derived({ ...Object.fromEntries((face.choices ?? []).map((c) => [c.id, c.initial])), ...mine?.options });
  let tint = $derived(tintById(mine?.tint ?? prefs.tint));
  let Face = $derived(face.component);
  let also = $derived(
    options.also === "date" ? now.toLocaleDateString(undefined, { weekday: "long", month: "long", day: "numeric" })
    : options.also === "weather" ? (weather.temperature === null ? "Weather not set up" : `${weather.temperature}° ${weather.condition}`)
    : "",
  );
</script>

<div class="face" style="{tintStyle(tint)};{face.font ? fontStyle(mine?.font) : ''}">
  <Face {now} context={{ options, tinted: !!mine?.tint }} />
  {#if also}<span class="also">{also}</span>{/if}
</div>

<style>
  .face { position: relative; width: 100%; height: 100%; container-type: size; overflow: hidden; }
  .also { position: absolute; left: 0; right: 0; bottom: 5cqh; text-align: center; font-size: max(3.6cqh, 0.6rem); font-weight: 600; color: rgba(255, 255, 255, 0.92); text-shadow: 0 0.2cqh 1.4cqh rgba(0, 0, 0, 0.55); }
</style>
