<script lang="ts" module>
  /** A square with continuous corners, on a 100-unit grid. */
  export const SQUIRCLE = "M100.00 50.00L99.96 66.80L99.83 72.14L99.61 76.01L99.31 79.12L98.92 81.75L98.44 84.05L97.87 86.08L97.20 87.89L96.44 89.52L95.58 91.00L94.61 92.33L93.53 93.53L92.33 94.61L91.00 95.58L89.52 96.44L87.89 97.20L86.08 97.87L84.05 98.44L81.75 98.92L79.12 99.31L76.01 99.61L72.14 99.83L66.80 99.96L50.00 100.00L33.20 99.96L27.86 99.83L23.99 99.61L20.88 99.31L18.25 98.92L15.95 98.44L13.92 97.87L12.11 97.20L10.48 96.44L9.00 95.58L7.67 94.61L6.47 93.53L5.39 92.33L4.42 91.00L3.56 89.52L2.80 87.89L2.13 86.08L1.56 84.05L1.08 81.75L0.69 79.12L0.39 76.01L0.17 72.14L0.04 66.80L0.00 50.00L0.04 33.20L0.17 27.86L0.39 23.99L0.69 20.88L1.08 18.25L1.56 15.95L2.13 13.92L2.80 12.11L3.56 10.48L4.42 9.00L5.39 7.67L6.47 6.47L7.67 5.39L9.00 4.42L10.48 3.56L12.11 2.80L13.92 2.13L15.95 1.56L18.25 1.08L20.88 0.69L23.99 0.39L27.86 0.17L33.20 0.04L50.00 0.00L66.80 0.04L72.14 0.17L76.01 0.39L79.12 0.69L81.75 1.08L84.05 1.56L86.08 2.13L87.89 2.80L89.52 3.56L91.00 4.42L92.33 5.39L93.53 6.47L94.61 7.67L95.58 9.00L96.44 10.48L97.20 12.11L97.87 13.92L98.44 15.95L98.92 18.25L99.31 20.88L99.61 23.99L99.83 27.86L99.96 33.20Z";
  let count = 0;
</script>

<script lang="ts">
  import { artwork, brandFor } from "./brands";
  import { isTablet } from "./native";
  let { id, size = "4rem" }: { id: string; size?: string } = $props();
  const uid = `i${count++}`;
  const brand = $derived(brandFor(id));
  // The companion only receives package IDs and names. Use distinct local
  // glyphs for system utilities without uploading tablet artwork.
  const utilities: Record<string, [string, string]> = {
    "com.android.gallery3d": ["#2678ae","M14 73 37 42 55 63 68 50 86 73Z M68 24a9 9 0 1 0 .1 0"],
    "com.android.soundrecorder": ["#c73b52","M18 45v10 M31 32v36 M44 18v64 M57 35v30 M70 25v50 M83 43v14"],
    "org.codeaurora.snapcam": ["#45566e","M16 34h17l6-10h22l6 10h17v42H16Z M65 54a15 15 0 1 0-30 0 15 15 0 1 0 30 0"],
    "com.qualcomm.qti.sva": ["#6854c6","M39 28a11 11 0 0 1 22 0v18a11 11 0 0 1-22 0Z M26 45a24 24 0 0 0 48 0 M50 69v12 M39 81h22"],
    "com.qualcomm.wfd.client": ["#007c79","M17 39V24H83V73H60 M16 51a29 29 0 0 1 29 29 M16 65a15 15 0 0 1 15 15 M16 79h1"],
  };
  const utility = $derived(!isTablet ? utilities[id] : undefined);
  const FILLS: Record<string, [string, string]> = {
    settings: ["#e3e4e9", "#9b9da6"],
    all: ["#7f8cff", "#3f3fd0"],
  };
  let fill = $derived(FILLS[id] ?? ["#ffffff", "#e6e6eb"]);
  const DOTS = ["#ff6b61", "#ffb340", "#ffe04a", "#5fe07a", "#ffffff", "#5ad1f0", "#7db4ff", "#c79bff", "#ff8fc0"];
</script>

<svg class="icon" viewBox="0 0 100 100" style="width: {size}; height: {size}" aria-hidden="true">
  <defs>
    <linearGradient id="{uid}f" x2="0" y2="1"><stop stop-color={fill[0]} /><stop offset="1" stop-color={fill[1]} /></linearGradient>
    <linearGradient id="{uid}e" x2="0.6" y2="1"><stop stop-color="#fff" stop-opacity="0.85" /><stop offset="0.35" stop-color="#fff" stop-opacity="0.12" /><stop offset="0.7" stop-color="#fff" stop-opacity="0.04" /><stop offset="1" stop-color="#fff" stop-opacity="0.45" /></linearGradient>
    <linearGradient id="{uid}m" x2="0" y2="1"><stop stop-color="#5b5d66" /><stop offset="1" stop-color="#2e2f35" /></linearGradient>
    <clipPath id="{uid}c"><path d={SQUIRCLE} /></clipPath>
  </defs>
  <g clip-path="url(#{uid}c)">
    <rect width="100" height="100" fill="url(#{uid}f)" />
    {#if brand === "firefox"}
      <rect width="100" height="100" fill="#21133f" />
      <image href={artwork.firefox} x="7" y="7" width="86" height="86" />
    {:else if brand}
      <image href={artwork[brand]} width="100" height="100" />
    {:else if utility}
      <rect width="100" height="100" fill={utility[0]} />
      <path d={utility[1]} fill="none" stroke="white" stroke-linecap="round" stroke-linejoin="round" stroke-width="6" />
    {:else if id === "settings" || (!isTablet && id === "com.android.settings")}
      <path fill="url(#{uid}m)" fill-rule="evenodd" d="M81.37 47.17L85.93 47.77L85.93 52.23L81.37 52.83L81.04 55.39L85.28 57.15L84.13 61.45L79.57 60.85L78.58 63.24L82.23 66.03L80.00 69.90L75.76 68.14L74.18 70.18L76.98 73.83L73.83 76.98L70.18 74.18L68.14 75.76L69.90 80.00L66.03 82.23L63.24 78.58L60.85 79.57L61.45 84.13L57.15 85.28L55.39 81.04L52.83 81.37L52.23 85.93L47.77 85.93L47.17 81.37L44.61 81.04L42.85 85.28L38.55 84.13L39.15 79.57L36.76 78.58L33.97 82.23L30.10 80.00L31.86 75.76L29.82 74.18L26.17 76.98L23.02 73.83L25.82 70.18L24.24 68.14L20.00 69.90L17.77 66.03L21.42 63.24L20.43 60.85L15.87 61.45L14.72 57.15L18.96 55.39L18.63 52.83L14.07 52.23L14.07 47.77L18.63 47.17L18.96 44.61L14.72 42.85L15.87 38.55L20.43 39.15L21.42 36.76L17.77 33.97L20.00 30.10L24.24 31.86L25.82 29.82L23.02 26.17L26.17 23.02L29.82 25.82L31.86 24.24L30.10 20.00L33.97 17.77L36.76 21.42L39.15 20.43L38.55 15.87L42.85 14.72L44.61 18.96L47.17 18.63L47.77 14.07L52.23 14.07L52.83 18.63L55.39 18.96L57.15 14.72L61.45 15.87L60.85 20.43L63.24 21.42L66.03 17.77L69.90 20.00L68.14 24.24L70.18 25.82L73.83 23.02L76.98 26.17L74.18 29.82L75.76 31.86L80.00 30.10L82.23 33.97L78.58 36.76L79.57 39.15L84.13 38.55L85.28 42.85L81.04 44.61ZM24 50a26 26 0 1 0 52 0a26 26 0 1 0 -52 0Z" />
      <g stroke="url(#{uid}m)" stroke-width="5" fill="none"><circle cx="50" cy="50" r="7.500" /><path d="M50.00 41.00L50.00 23.00" stroke="#43454d" /><path d="M57.79 54.50L73.38 63.50" stroke="#43454d" /><path d="M42.21 54.50L26.62 63.50" stroke="#43454d" /></g>
    {:else if id === "all"}
      {#each DOTS as color, i (i)}<rect x={20 + (i % 3) * 22} y={20 + Math.floor(i / 3) * 22} width="16" height="16" rx="5" fill={color} />{/each}
    {:else if isTablet}
      <image href="/icon/{id}" width="100" height="100" preserveAspectRatio="xMidYMid slice" />
    {:else}
      <!-- Any other app: a plain window. -->
      <rect x="22" y="26" width="56" height="48" rx="10" fill="#7f8cff" /><path d="M22 41V36a10 10 0 0 1 10-10h36a10 10 0 0 1 10 10v5z" fill="#4b4fd6" /><g fill="#fff"><circle cx="31.500" cy="33.500" r="2.600" /><circle cx="39.500" cy="33.500" r="2.600" /></g>
    {/if}
  </g>
  <path d={SQUIRCLE} fill="none" stroke="url(#{uid}e)" stroke-width="1.300" stroke-opacity="0.42" transform="translate(0.900 0.900) scale(0.982)" />
</svg>

<style>
  .icon { display: block; flex-shrink: 0; overflow: visible; filter: drop-shadow(0 0.3rem 0.45rem rgba(0, 0, 20, 0.3)); }
</style>
