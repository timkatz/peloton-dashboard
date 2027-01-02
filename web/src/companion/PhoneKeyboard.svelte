<script lang="ts">
  import SignIn from "./SignIn.svelte";
  import { artwork } from "../lib/brands";
  import { SITES } from "../lib/sites";
  import type { Site } from "../../../shared/keyboard";
  let { site, code }: { site: Site; code: string } = $props();
  const id = $derived("site:" + site);
</script>

<main>
  <section>
    <header><img src={artwork[site]} alt="" /><div>Stride keyboard<h1>{SITES[id]!.name}</h1></div></header>
    <SignIn {id} brand={site} website={true} name={SITES[id]!.name} scanned={code} />
  </section>
</main>

<style>
  main { position:fixed; inset:0; overflow:auto; padding:clamp(1rem,10vh,7rem) 1rem 2rem; background:radial-gradient(ellipse at top,#17434a,#091520 72%); color:white; }
  section { margin:auto; max-width:28rem; border:1px solid #ffffff26; border-radius:1.5rem; overflow:hidden; background:#182330; box-shadow:0 1rem 4rem #0004; }
  header { display:flex; gap:1rem; align-items:center; padding:1.2rem; color:#99e4d5; font-size:.85rem; font-weight:600; }
  img { width:3rem; border-radius:.85rem; }
  h1 { color:white; font-size:1.5rem; margin:.2rem 0 0; }
  section :global(form) { flex-direction:column; align-items:stretch; }
  section :global(form label) { flex:auto; overflow-wrap:anywhere; }
</style>
