<script lang="ts">
  import { music, shareMusic, stopMusic } from "./music.svelte";
  import { prefs, save } from "../lib/store.svelte";
  import type { All } from "./types";
  import { onMount } from "svelte";
  import { artwork } from "../lib/brands";
  import { SpotifyError } from "./spotifyLimits";
  import { manageSpotify, rememberGrant, type Remembered, canConnect, authorize, configured, connected, disconnect, finishLogin, player, redirect, type Action } from "./spotify";
  let { tablets, person }: {tablets: All["tablets"]; person?: All["people"][number]} = $props();
  let saved = $state<Remembered>({});
  let saving = $state(false), saveError = $state("");
  function addWidget() {
    if (!prefs.widgets.includes("spotify")) {
      prefs.widgets.splice(prefs.widgets[0] === "start" ? 1 : 0, 0, "spotify");
      save();
    }
  }
  async function manage(action:"status"|"remove"|"retry"|"enable") {
    if (location.protocol !== "https:" || saving) return;
    saving = true;
    saveError = "";
    try {
      if (action === "enable") {
        if (!tablet || !person || music.tablet) return;
        const owner = person.id;
        saved = await rememberGrant(tablet.id,owner);
        linked = false;
        link = undefined;
        note = "";
        if (person?.id === owner) addWidget();
      } else saved = await manageSpotify(action);
    } catch {
      saveError = "Couldn’t check or change sharing. Allow cookies, stop any temporary share and refresh to check status.";
    } finally { saving = false; }
  }
  let automatic = $state(false);
  let target = $state("");
  let tablet = $derived(tablets.find(t => t.id === target) ?? tablets[0]);
  let id = $state(configured()), linked = $state(connected()), busy = $state(true), note = $state("");
  let link = $state<string>();
  let copied = $state(false);
  async function copyRedirect() {
    try { await navigator.clipboard.writeText(redirect); copied = true; }
    catch { note = "Select the redirect URI and copy it manually."; }
  }
  const activation = [
    ["Plex", "https://plex.tv/link"], ["Netflix", "https://www.netflix.com/tv2"],
    ["Hulu", "https://www.hulu.com/activate"], ["Disney+", "https://www.disneyplus.com/begin"],
    ["HBO Max", "https://www.hbomax.com/signin"]
  ] as const;
  const controls = ["previous", "play", "pause", "next"] as const;

  async function run(action?: Action) {
    busy = true;
    try {
      link = undefined;
      if (action) {
        const result = await player(action);
        note = result.text;
        link = result.url;
      } else note = await finishLogin();
      if (!note && connected()) {
        if (action) await new Promise(resolve => setTimeout(resolve, 500));
        const status = await player("currently-playing");
        note = status.text;
        link = status.url;
      }
    } catch (error) { note = error instanceof SpotifyError ? error.message : "Couldn’t reach Spotify. Check the connection and app settings."; }
    finally { linked = connected(); busy = false; }
  }
  $effect(() => { if (music.status && !connected()) linked = false; });
  onMount(() => { void run(); void manage("status"); });
</script>

<div class="section accounts">
  <div class="item"><span class="app"><img src={artwork.spotify} alt="" />Spotify</span>
    <span class={["value", {good: linked}]}>{saved.tablet ? "Remembered" : linked ? "Connected" : "Not connected"}</span>
  </div>
  <div class="body">
    {#if saveError}<p role="alert">{saveError}</p>{/if}
    {#if saved.tablet}
      <strong>Sharing with {tablets.find(t => t.id === saved.tablet)?.name ?? "paired tablet"}</strong>
      <p>{saved.person === person?.id ? "Enabled for " + person?.name : "Enabled for another profile"}. Works with Chrome closed. Anyone using that profile on this tablet can control playback. Removing sharing deletes the saved authorization.</p>
      {#if saved.note}<p role="status">{saved.note}</p>{/if}
      <div class="controls">
        <button disabled={saving} onclick={() => manage(saved.retry ? "retry" : "status")}>{saved.retry ? "Retry" : "Check status"}</button>
        <button disabled={saving} onclick={() => manage("remove")}>Remove sharing</button>
      </div>
    {:else if saved.occupied}
      <p>Another browser manages remembered sharing. Use that browser to remove it.</p>
    {/if}
    {#if linked}
      <strong>Active Spotify device</strong>
      <div class="controls">
        {#each controls as action}
          <button disabled={busy || saving} onclick={() => run(action)}>{action}</button>
        {/each}
      </div>
    {:else if saved.tablet}
      <small>Use the Now Playing widget on the Tread to control Spotify.</small>
    {:else if !canConnect}
      <p>Use the companion’s HTTPS address. For local testing, use 127.0.0.1 with a port instead of localhost.</p>
    {:else}
      <strong>Control Spotify from this tab</strong>
      <p>Personal apps require a Premium owner. Add up to five other listeners in User Management. Playback controls require Premium. This won’t sign in the tablet’s web player.</p>
      <details open={!id}>
        <summary>Set up Spotify</summary>
        <p>In the <a href="https://developer.spotify.com/dashboard" target="_blank" rel="noopener noreferrer">Spotify developer dashboard ↗</a>, create or open your Web API app. Check the app’s tier in Overview. For Personal, add this exact address under Settings → Redirect URIs, including the final slash.</p>
        <code>{redirect}</code>
        <button class="copy" onclick={copyRedirect}>{copied ? "Copied" : "Copy redirect URI"}</button>
        <p>Save your Spotify app settings. Copy the Client ID from the app overview and paste it below. Spotify will ask you to approve playback access.</p>
      </details>
      <label>Public Client ID<input bind:value={id} autocomplete="off" autocapitalize="none" spellcheck="false" placeholder="32 characters" /></label>
      <small>Never enter a client secret or password here.</small>
      <button class="connect" disabled={busy || !/^[a-zA-Z0-9]{32}$/.test(id)}
        onclick={async () => { busy = true; try { await authorize(id); } catch { busy = false; note = "Couldn’t start sign-in. Check browser storage and HTTPS."; } }}>Connect Spotify</button>
    {/if}
    <span role="status">
      {#if busy}Checking Spotify…
      {:else if link}<a class="app" href={link} target="_blank" rel="noopener noreferrer"><img src={artwork.spotify} alt="Spotify" />{note}</a>
      {:else}{note}{/if}
    </span>
    {#if linked}
      <div class="controls">
        <button disabled={busy || saving} onclick={() => run("currently-playing")}>Refresh</button>
        <button disabled={busy || saving} onclick={() => { stopMusic(); disconnect(); link = undefined; linked = false; note = "Disconnected from this tab."; }}>Disconnect</button>
      </div>
      {#if saved.tablet === tablet?.id && saved.tablet}
        <p>Remove remembered sharing before using this tablet with another account.</p>
      {:else if person && tablet}
        <div class="share">
          <strong>Now Playing for {person.name}</strong>
          {#if music.tablet}
            <small>{music.automatic ? "Sharing while this tab stays open, including after refresh." : "Sharing for up to two hours."}</small>
            <button onclick={() => stopMusic()}>Stop sharing</button>
          {:else}
            {#if tablets.length > 1}
              <select aria-label="Spotify tablet" bind:value={target}>
                {#each tablets as t, i}<option value={t.id}>{t.name} · {i+1}</option>{/each}
              </select>
            {/if}
            <p>Share titles, artwork and playback controls with {tablet.name} for {automatic ? "as long as this tab stays open" : "up to two hours"}. Keep this tab open. Music stays on the active Spotify device.</p>
            <label><input type="checkbox" bind:checked={automatic} /> Keep sharing past two hours and resume on refresh</label>
            <button class="connect" disabled={busy || saving} onclick={() => {
              addWidget();
              shareMusic(tablet!.id, person!.id, automatic);
            }}>{prefs.widgets.includes("spotify") ? "Share with tablet" : "Add widget and share"}</button>
            {#if saved.available}
              <details>
                <summary>Share with Chrome closed</summary>
                <p>Move Spotify authorization from this tab to encrypted storage on the companion for {person.name} on {tablet.name}. Anyone using this tablet profile can control playback. Use this browser to remove access. Audio stays on your Spotify device.</p>
                <button disabled={saving || busy} onclick={() => manage("enable")}>Remember on this tablet</button>
              </details>
            {/if}
          {/if}
          <small role="status">{music.status}</small>
        </div>
      {:else}
        <p>Pair a tablet and select a profile to use the Now Playing widget.</p>
      {/if}
    {/if}
  </div>
</div>
<p>{#if linked}Anyone using this tab can control playback across Stride profiles. Disconnect before sharing. {/if}To revoke Spotify access completely, visit <a href="https://www.spotify.com/account/apps/" target="_blank" rel="noopener noreferrer">Spotify apps ↗</a>.</p>
<div class="section"><div class="item"><span class="app"><img src={artwork.netflix} alt="" />Netflix</span><span class="value">Tablet sign-in</span></div></div>
<p>Sign in directly in the Netflix Android mobile app. Use the code Netflix sends by email or text, or enter your password.</p>
<div class="section">
  <details class="body">
    <summary>Have a TV activation code?</summary>
    <p>Use these links only when the streaming app displays its own code. If it shows a QR code, scan it directly. Stride keyboard codes only work in Stride.</p>
    {#each activation as [service, url]}
      <a class="item" href={url} target="_blank" rel="noopener noreferrer">{service} <span>{new URL(url).hostname.replace(/^www\./, "")} ↗</span></a>
    {/each}
  </details>
</div>

<style>
  img { width: 2rem; height: 2rem; border-radius: .5rem; }
  .body { display: grid; gap: .8rem; padding: 1rem; border-top: 1px solid #ffffff18; }
  .body p, small { margin: 0; color: var(--label-2); line-height: 1.45; }
  .share { display:grid; gap:.65rem; border-top:1px solid #fff2; padding-top:1rem; }
  .share input { display:inline-block; width:1.15rem; height:1.15rem; vertical-align:middle; margin:0 .35rem 0 0; accent-color:#1ed760; }
  .share button { text-transform:none; }
  .controls { display: grid; grid-template-columns: repeat(auto-fit,minmax(6.5rem,1fr)); gap: .5rem; }
  .body button, input, code { background: #8883; color: inherit; padding: .75rem 1rem; border-radius: .8rem; text-transform: capitalize; }
  .body .copy { text-transform: none; margin: .5rem 0; }
  .body button:disabled { opacity: .5; }
  .body .connect { background: #1ed760; color: #06180c; font-weight: 650; text-transform: none; }
  input, code { display: block; margin-top: .5rem; width: 100%; box-sizing: border-box; text-transform: none; overflow-wrap: anywhere; border: none; }
  summary { cursor: pointer; }
  a { overflow-wrap: anywhere; color: #81c6ff; }
</style>
