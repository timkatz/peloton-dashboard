<script lang="ts">
  // An app's own icon on a rounded square, so they all share one shape.
  import { isTablet } from "./native";
  let { id, size = "4rem" }: { id: string; size?: string } = $props();
</script>

<span class="icon {id.replace(/[^a-z]/g, '-')}" style="--size: {size}">
  {#if id === "site:youtube"}
    <svg viewBox="0 0 24 24" fill="#fff"><path d="M9 7.200v9.600l8-4.800z" /></svg>
  {:else if id === "site:plex"}
    <svg viewBox="0 0 24 24" fill="#1f2326"><path d="M8.500 4.500h4.200l4.800 7.500-4.800 7.500H8.500l4.700-7.500z" /></svg>
  {:else if id === "site:audible"}
    <svg viewBox="0 0 24 24" fill="none" stroke="#fff" stroke-width="1.700" stroke-linecap="round" stroke-linejoin="round"><path d="M3.500 11.500L12 17l8.500-5.500M7 10.500c2.800-3.600 7.200-3.600 10 0M9.600 12.400c1.400-1.600 3.400-1.600 4.800 0" /></svg>
  {:else if id === "site:spotify"}
    <svg viewBox="0 0 24 24" fill="none" stroke="#10351d" stroke-linecap="round"><path stroke-width="2.200" d="M5 9c4.800-1.500 10-1 14 1.400" /><path stroke-width="1.900" d="M6 12.700c4-1.200 8.200-.8 11.500 1.200" /><path stroke-width="1.600" d="M7 16.100c3.300-.9 6.500-.6 9.200 1" /></svg>
  {:else if id === "settings"}
    <svg viewBox="0 0 24 24" fill="none" stroke="#fff" stroke-width="1.700" stroke-linecap="round"><path d="M4 8h8M18 8h2M4 16h2M12 16h8" /><circle cx="15" cy="8" r="2.600" /><circle cx="9" cy="16" r="2.600" /></svg>
  {:else if id === "all"}
    <svg viewBox="0 0 24 24" fill="#fff">{#each [6, 12, 18] as x (x)}{#each [6, 12, 18] as y (y)}<circle cx={x} cy={y} r="1.800" />{/each}{/each}</svg>
  {:else if isTablet}
    <img src="/icon/{id}" alt="" />
  {:else}
    <b>{id.split(".").pop()?.[0]?.toUpperCase()}</b>
  {/if}
</span>

<style>
  .icon { display: flex; align-items: center; justify-content: center; width: var(--size); height: var(--size); border-radius: calc(var(--size) * 0.235); overflow: hidden; background: #fff; box-shadow: inset 0 0 0 1px rgba(255, 255, 255, 0.14), 0 0.4rem 0.9rem -0.3rem rgba(0, 0, 0, 0.45); }
  .site-youtube { background: linear-gradient(#ff4b45, #e3120b); }
  .site-plex { background: linear-gradient(#f8c548, #e5a00d); }
  .site-audible { background: linear-gradient(#ffa51f, #f07800); }
  .site-spotify { background: linear-gradient(#3be477, #1db954); }
  .settings { background: linear-gradient(#9a9ca5, #5f616b); }
  .all { background: linear-gradient(#6d7ff2, #4146c9); }
  svg { width: 72%; height: 72%; }
  img { width: 100%; height: 100%; object-fit: cover; }
  b { color: #333; font-size: 1.6rem; }
</style>
