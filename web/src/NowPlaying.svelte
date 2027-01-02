<script lang="ts">
  import { song, type MusicAction, type Song } from "../../shared/music";
  import { companion, musicPost } from "./lib/sync.svelte";
  import { native } from "./lib/native";
  import { artwork } from "./lib/brands";
  import Icon from "./lib/Icon.svelte";

  let { person, enabled }: {person:string; enabled:boolean} = $props();
  let track = $state<Song | null>(null);
  let note = $state("Connecting…"), busy = $state(false), broken = $state("");
  let command: ((action:MusicAction) => void) | undefined;
  $effect(() => {
    const profile = person;
    track = null;
    busy = false;
    if (!enabled || !companion.key) {
      note = companion.key ? "Sharing paused" : "Pair a companion in Settings";
      return;
    }
    let stopped = false, revision = "", seq = 0, waiting = 0;
    let timer: ReturnType<typeof setTimeout>;
    const poll = async (action?: MusicAction) => {
      const request = ++seq;
      clearTimeout(timer);
      if (action) { busy = true; waiting = Date.now() + 3200; }
      try {
        const result = await musicPost({person:profile, action, revision});
        if (stopped || request !== seq) return;
        if (result.rejected) { waiting = 0; busy = false; }
        else {
          revision = result.revision;
          track = song(result.song);
          busy = result.pending || (track !== null && Date.now() < waiting);
          note = result.blocked ? "Check Spotify in Connected Accounts" : result.active ? "Waiting for Spotify playback" : "Share from Connected Accounts";
        }
      } catch {
        if (stopped || request !== seq) return;
        track = null;
        busy = false;
        note = "Companion unavailable";
      }
      timer = setTimeout(() => poll(), busy ? 800 : track ? 2500 : 4000);
    };
    command = action => { if (!busy && track) void poll(action); };
    void poll();
    return () => { stopped = true; command = undefined; clearTimeout(timer); };
  });
</script>

<div class="label"><img alt="" src={artwork.spotify} />Spotify<span>{track ? track.playing ? "Playing" : "Paused" : "Now Playing"}</span></div>
{#if track}
  <button class="song" aria-label="Open in Spotify" onclick={() => track && native.openSite(track.url)}>
    {#if track.image && broken !== track.image}
      <img class="cover" alt="" src={track.image} referrerpolicy="no-referrer" onerror={e => broken = e.currentTarget.src} />
    {/if}
    <span><b>{track.title}</b><small>{track.artist}</small></span>
  </button>
  <div class="transport">
    {#each ["previous", track.playing ? "pause" : "play", "next"] as action}
      <button class="round" aria-label="Spotify {action}" disabled={busy || !enabled}
        onclick={() => command?.(action as MusicAction)}><Icon name={action as MusicAction} size="1.55rem" /></button>
    {/each}
  </div>
{:else}
  <div class="empty">{note}</div>
{/if}

<style>
  .label,.song,.transport { display:flex; align-items:center; gap:.65rem; width:100%; }
  .label { font-weight:650; }
  .label img { width:1.7rem; border-radius:.4rem; }
  .label span { margin-left:auto; font-weight:500; font-size:.85rem; color:#dcffe9; }
  .song { flex:1; min-height:0; padding:0; background:none; text-align:left; }
  .cover { width:4.75rem; height:4.75rem; max-height:100%; object-fit:contain; border-radius:8px; }
  .song span { min-width:0; }
  b,small { display:block; overflow:hidden; text-overflow:ellipsis; white-space:nowrap; }
  b { font-size:1.14rem; }
  small { font-size:.93rem; margin-top:.22rem; color:#fffc; }
  .transport { justify-content:space-evenly; }
  .transport button { width:3.2rem; height:3.2rem; }
  .transport button:nth-child(2) { background:white; color:#11251e; }
  .transport button:disabled { opacity:.65; }
  .empty { flex:1; display:grid; place-content:center; line-height:1.4; padding:0 1rem; }
</style>
