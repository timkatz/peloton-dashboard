<script lang="ts">
  import AppIcon from "./lib/AppIcon.svelte";
  import { catalog } from "./lib/catalog";
  import { PLEZY, SITES, dockTarget, LANDSCAPE, YOUTUBE } from "./lib/sites";
  import { native, type AppInfo } from "./lib/native";
  import { prefs, save } from "./lib/store.svelte";
  let { apps, remote, close }: {apps:AppInfo[]; remote:boolean; close:()=>void} = $props();
  let search = $state(""), readyOnly = $state(false);
  let entries = $derived(catalog.map(item => {
    const destination = dockTarget(item.id, apps);
    const installed = apps.some(a => a.id === destination);
    const web = destination.startsWith("site:") || (item.id === PLEZY && !installed);
    const pin = item.id === PLEZY && !(installed && prefs.dock.includes(PLEZY)) ? "site:plex" : item.id;
    return {item, installed, web, pin, destination};
  }).filter(({item,installed,web}) => (!readyOnly || installed || web) &&
    (item.name+" "+(item.id === PLEZY ? "Plezy" : item.id === YOUTUBE ? "ViewTube Landscape" : "")).toLowerCase().includes(search.trim().toLowerCase())));
  function toggle(id:string) {
    prefs.dock = prefs.dock.includes(id) ? prefs.dock.filter(k=>k!==id) : [...prefs.dock,id];
    save();
  }
</script>

<div class="catalog">
  <div class="tools">
    <input type="search" placeholder="Find a streaming app" aria-label="Find a streaming app" bind:value={search} />
    <button aria-pressed={readyOnly} onclick={()=>readyOnly=!readyOnly}>Available</button>
  </div>
  <p>{remote ? "Based on the most recent tablet app list. Dock changes sync with this profile." : "Pin a shortcut or open an app here."} Installing apps is separate.</p>
  <div class="shelf">
    {#each entries as {item,installed,web,pin,destination} (item.id)}
      <article class={{available:installed || web}}>
        <header>
          {#if "mark" in item}<b style:color={item.color}>{item.mark}</b>
          {:else}<AppIcon id={item.id} size="2.9rem" />{/if}
          <div><strong>{destination === LANDSCAPE ? "YouTube · ViewTube Landscape" : item.name}</strong><small>{web ? "Website" : installed ? item.id===PLEZY ? "Plezy installed" : "Installed" : "Not detected"}</small></div>
        </header>
        <p>{destination === LANDSCAPE ? "In this unofficial player, choose You → Sign in and scan the QR code. For the website, use All apps → YouTube Web." : item.id===PLEZY && web ? "Choose email sign-in and tap Keyboard for a phone QR. Install Plezy separately for direct Plex approval." : item.help}</p>
        <footer>
          {#if installed || web}
            {#if !remote}
              <button class="open" onclick={() => { close(); if (web) native.openSite(SITES[pin]!.url); else native.openApp(destination); }}>Open</button>
            {/if}
            <button aria-label="{prefs.dock.includes(pin) ? 'Unpin' : 'Pin'} {item.name}" aria-pressed={prefs.dock.includes(pin)} onclick={() => toggle(pin)}>{prefs.dock.includes(pin) ? "Pinned ✓" : "+ Dock"}</button>
          {/if}
          {#if remote && "url" in item}
            <a href={item.url} target="_blank" rel="noopener noreferrer">TV code ↗</a>
          {/if}
        </footer>
      </article>
    {:else}<p>No matching apps.</p>{/each}
  </div>
</div>
<style>
  .catalog {display:grid;gap:.85rem}
  .tools,header,footer {display:flex;align-items:center;gap:.65rem;flex-wrap:wrap}
  .tools input {flex:1;min-width:9rem;padding:.8rem;border-radius:.8rem;background:#ffffff12;color:white;border:1px solid #ffffff20;font:inherit}
  .shelf {display:grid;grid-template-columns:repeat(auto-fit,minmax(min(100%,15rem),1fr));gap:.8rem}
  article {display:flex;flex-direction:column;gap:.8rem;padding:1rem;background:linear-gradient(145deg,#ffffff12,transparent),#ffffff06;border:1px solid #ffffff19;border-radius:1.2rem}
  article.available {background:linear-gradient(145deg,#50d8c622,transparent),#ffffff08}
  b {display:grid;place-items:center;background:#10151d;width:2.9rem;height:2.9rem;border-radius:.7rem;font-size:.9rem;letter-spacing:-.04em}
  strong,small {display:block}
  small {margin-top:.18rem;color:#b5bac4}
  .available small {color:#9ef3da}
  .catalog article p {font-size:.88rem;padding:0;color:#d1d5dd}
  footer {margin-top:auto}
  button,a {font-size:.9rem;font-weight:600;border-radius:2rem;background:#ffffff14;padding:.75rem 1rem}
  button[aria-pressed=true],.open {color:#082422;background:#96efd4}
  a {color:#9cd6ff;text-decoration:none}
</style>
