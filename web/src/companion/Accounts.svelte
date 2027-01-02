<script lang="ts">
  import { onMount } from "svelte";
  import { artwork } from "../lib/brands";
  import { authorize, configured, connected, disconnect, finishLogin, player, redirect, type Action } from "./spotify";
  let id = $state(configured()), linked = $state(connected()), busy = $state(true), note = $state("");
  let copied = $state(false);
  async function copyRedirect() {
    try { await navigator.clipboard.writeText(redirect); copied = true; }
    catch { note = "Select the redirect URI and copy it manually."; }
  }
  const controls = ["previous", "play", "pause", "next"] as const;

  async function run(action?: Action) {
    busy = true;
    try {
      note = action ? await player(action) : await finishLogin();
      if (!note && connected()) {
        if (action) await new Promise(resolve => setTimeout(resolve, 500));
        note = await player("currently-playing");
      }
    } catch { note = "Couldn’t reach Spotify. Check the connection and app settings."; }
    finally { linked = connected(); busy = false; }
  }
  onMount(() => { void run(); });
</script>

<div class="section accounts">
  <div class="item"><span class="app"><img src={artwork.spotify} alt="" />Spotify</span>
    <span class={["value", {good: linked}]}>{linked ? "Connected" : "Not connected"}</span>
  </div>
  <div class="body">
    {#if linked}
      <strong>Active Spotify device</strong>
      <div class="controls">
        {#each controls as action}
          <button disabled={busy} onclick={() => run(action)}>{action}</button>
        {/each}
      </div>
    {:else if !window.isSecureContext}
      <p>Open the companion over HTTPS to connect.</p>
    {:else}
      <strong>Control Spotify from this tab</strong>
      <p>Requires Spotify Premium and a registered Spotify Web API app. This won’t sign in the tablet’s web player.</p>
      <details open={!id}>
        <summary>Set up Spotify</summary>
        <p>In the <a href="https://developer.spotify.com/dashboard" target="_blank" rel="noopener noreferrer">Spotify developer dashboard ↗</a>, create or open your Web API app. Save this exact redirect URI, including the final slash.</p>
        <code>{redirect}</code>
        <button class="copy" onclick={copyRedirect}>{copied ? "Copied" : "Copy redirect URI"}</button>
        <p>Save your Spotify app settings. Copy the Client ID from the app overview and paste it below. Spotify will ask you to approve playback access.</p>
      </details>
      <label>Public Client ID<input bind:value={id} autocomplete="off" autocapitalize="none" spellcheck="false" placeholder="32 characters" /></label>
      <small>Never enter a client secret or password here.</small>
      <button class="connect" disabled={busy || !/^[a-zA-Z0-9]{32}$/.test(id)}
        onclick={async () => { busy = true; try { await authorize(id); } catch { busy = false; note = "Couldn’t start sign-in. Check browser storage and HTTPS."; } }}>Connect Spotify</button>
    {/if}
    <span role="status">{busy ? "Checking Spotify…" : note}</span>
    {#if linked}
      <div class="controls">
        <button disabled={busy} onclick={() => run("currently-playing")}>Refresh</button>
        <button disabled={busy} onclick={() => { disconnect(); linked = false; note = "Disconnected from this tab."; }}>Disconnect</button>
      </div>
    {/if}
  </div>
</div>
<p>Anyone using this tab can control playback across Stride profiles. Disconnect before sharing. To revoke Spotify access completely, visit <a href="https://www.spotify.com/account/apps/" target="_blank" rel="noopener noreferrer">Spotify apps ↗</a>.</p>
<div class="section"><div class="item"><span class="app"><img src={artwork.netflix} alt="" />Netflix</span><span class="value">Tablet sign-in</span></div></div>
<p>Sign in directly in the Netflix Android mobile app. TV linking requires a code from a supported TV app.</p>

<style>
  img { width: 2rem; height: 2rem; border-radius: .5rem; }
  .body { display: grid; gap: .8rem; padding: 1rem; border-top: 1px solid #ffffff18; }
  .body p, small { margin: 0; color: var(--label-2); line-height: 1.45; }
  .controls { display: grid; grid-template-columns: repeat(auto-fit,minmax(6.5rem,1fr)); gap: .5rem; }
  .body button, input, code { background: #8883; color: inherit; padding: .75rem 1rem; border-radius: .8rem; text-transform: capitalize; }
  .body .copy { text-transform: none; margin: .5rem 0; }
  .body button:disabled { opacity: .5; }
  .body .connect { background: #1ed760; color: #06180c; font-weight: 650; text-transform: none; }
  input, code { display: block; margin-top: .5rem; width: 100%; box-sizing: border-box; text-transform: none; overflow-wrap: anywhere; border: none; }
  summary { cursor: pointer; }
  a { color: #81c6ff; }
</style>
