<script lang="ts">
  import { prefersReducedMotion } from "svelte/motion";

  let { value }: { value: number | string } = $props();
  const text = $derived(String(value));

  // Align from the right so 99 → 100 keeps the units and tens in their slots.
  // The actual number remains one uninterrupted string for screen readers.
  function roll(read: () => string) {
    return (node: HTMLElement) => {
      let previous: string | undefined;
      $effect(() => {
        const next = read(), last = previous;
        previous = next;
        if (prefersReducedMotion.current || !last || last === next || !node.animate) return;
        const offset = next > last ? "65%" : "-65%";
        const animation = node.animate([
          { transform: `translateY(${offset})`, opacity: 0 },
          { transform: "translateY(0)", opacity: 1 },
        ], { duration: 230, easing: getComputedStyle(node).getPropertyValue("--ease-out").trim() });
        return () => animation.cancel();
      });
    };
  }
</script>

<span class="count"><span class="value">{text}</span>{#each text.split("") as char, i (text.length - i)}<i aria-hidden="true" data-digit={char} {@attach roll(() => char)}></i>{/each}</span>

<style>
  .count { position: relative; display: inline-flex; overflow: hidden; vertical-align: bottom; font-variant-numeric: tabular-nums; }
  .value { position: absolute; inset: 0; opacity: 0; }
  i::before { content: attr(data-digit); font-style: normal; }
</style>
