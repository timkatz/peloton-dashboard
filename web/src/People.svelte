<script lang="ts">
  // "Who's this?" Everyone who uses this tablet, and adding someone new.
  import { CHARACTERS } from "../../shared/characters";
  import Avatar from "./lib/Avatar.svelte";
  import { people } from "./lib/people.svelte";
  import { addPerson, switchTo } from "./lib/store.svelte";
  import PhotoCrop from "./lib/PhotoCrop.svelte";
  import { toDataURL } from "./lib/photo";
  let adding = $state(false);
  let name = $state("");
  let avatar = $state<string | undefined>(undefined);
  let photo = $state<string | undefined>(undefined);
  let cropFile = $state<File | null>(null);
  function choosePhoto(e: Event) { const i = e.currentTarget as HTMLInputElement; if (i.files?.[0]) cropFile = i.files[0]; i.value = ""; }
  async function usePhoto(blob: Blob) { photo = await toDataURL(blob); cropFile = null; }
  function add() {
    if (name.trim()) addPerson(name.trim(), avatar, photo);
  }
</script>

<div class="picker" class:adding role="dialog" aria-label="Who's this?">
  {#if cropFile}<div class="cropover"><PhotoCrop file={cropFile} onuse={usePhoto} oncancel={() => (cropFile = null)} /></div>{/if}
  {#if adding}
    <!-- Kept near the top, clear of the on-screen keyboard. -->
    <form onsubmit={(e) => { e.preventDefault(); add(); }}>
      <Avatar person={{ id: name || "?", name: name || "?", avatar, photo }} size="4.5rem" />
      <!-- svelte-ignore a11y_autofocus -->
      <input placeholder="Name" maxlength="20" autocomplete="off" bind:value={name} autofocus />
      <button class="go" disabled={!name.trim()}>Add</button>
      <button type="button" class="quiet" onclick={() => (adding = false)}>Cancel</button>
    </form>
    <label class="upload"><input type="file" accept="image/*" onchange={choosePhoto} />{photo ? "Change photo" : "Upload a photo"}</label>
    <div class="characters">
      {#each CHARACTERS as c (c.id)}<button aria-label={c.name} aria-pressed={!photo && avatar === `art:${c.id}`} onclick={() => { avatar = avatar === `art:${c.id}` ? undefined : `art:${c.id}`; photo = undefined; }}><Avatar person={{ id: c.id, name: c.name, avatar: `art:${c.id}` }} size="5rem" /></button>{/each}
    </div>
  {:else}
    <h1>Who's this?</h1>
    <div class="people">
      {#each people.list as person (person.id)}
        <button class="person" aria-pressed={person.id === people.current} onclick={() => switchTo(person.id)}><Avatar {person} size="8rem" />{person.name}</button>
      {/each}
      <button class="person" onclick={() => { adding = true; name = ""; avatar = undefined; }}><span class="plus">+</span>Add</button>
    </div>
    <button class="quiet" onclick={() => (people.choosing = false)}>Cancel</button>
  {/if}
</div>

<style>
  .cropover { position: fixed; inset: 0; z-index: 6; display: grid; place-items: center; padding: 1.5rem; background: rgba(8, 8, 12, 0.82); backdrop-filter: blur(12px); }
  .upload { display: inline-flex; align-items: center; justify-content: center; min-height: 2.75rem; padding: 0 1.1rem; border-radius: 0.85rem; background: var(--fill); font-size: 0.9375rem; font-weight: 600; cursor: pointer; }
  .upload input { position: absolute; width: 1px; height: 1px; opacity: 0; }
  .picker { position: absolute; inset: 0; z-index: 8; display: flex; flex-direction: column; align-items: center; justify-content: center; gap: 2.4rem; padding: 2rem; background: radial-gradient(120% 90% at 50% 0%, #23243a, #0b0b12); overflow-y: auto; animation: fade-in 220ms ease; }
  .adding { justify-content: flex-start; gap: 1.6rem; }
  h1 { margin: 0; font-size: 3rem; font-weight: 700; letter-spacing: -0.02em; }
  .people { display: flex; flex-wrap: wrap; justify-content: center; gap: 1.6rem 2.6rem; }
  .person { padding: 0; background: none; display: flex; flex-direction: column; align-items: center; gap: 0.9rem; font-size: 1.25rem; font-weight: 600; color: rgba(255, 255, 255, 0.75); transition: transform 180ms var(--ease-out); }
  .person:active { transform: scale(0.95); }
  .person[aria-pressed="true"] { color: #fff; }
  .person[aria-pressed="true"] :global(.avatar), .characters [aria-pressed="true"] :global(.avatar) { outline: 3px solid #fff; outline-offset: 4px; }
  .plus { width: 8rem; height: 8rem; display: grid; place-items: center; border-radius: 50%; background: rgba(255, 255, 255, 0.12); font-size: 3rem; font-weight: 300; }
  form { display: flex; align-items: center; gap: 0.9rem; }
  input { width: 18rem; height: 3.5rem; padding: 0 1.1rem; border: 0; border-radius: 1rem; background: rgba(255, 255, 255, 0.12); color: #fff; font: inherit; font-size: 1.375rem; }
  .go, .quiet { min-height: 3.5rem; padding: 0 1.5rem; border-radius: 1rem; background: var(--accent); font-size: 1.125rem; font-weight: 600; }
  .go:disabled { opacity: 0.4; }
  .quiet { background: none; color: rgba(255, 255, 255, 0.7); }
  .characters { display: flex; flex-wrap: wrap; justify-content: center; gap: 1.2rem; max-width: 60rem; padding: 0.5rem; }
  .characters button { padding: 0; background: none; border-radius: 50%; }
</style>
