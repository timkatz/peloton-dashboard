<script lang="ts">
  import { onMount, tick } from "svelte";
  import { fieldCode, sealField, validTarget, type Target } from "../../../shared/keyboard";
  import { LANDSCAPE, PLEZY } from "../lib/sites";
  import type { Brand } from "../lib/brands";

  let { id, brand, website, name, scanned }: { scanned?: string; id: string; brand: Brand; website: boolean; name: string } = $props();
  // Only the provider can link a native session. A web shortcut is a separate browser.
  const links: Partial<Record<Brand, string>> = {
    spotify: "https://www.spotify.com/pair", plex: "https://plex.tv/link",
    netflix: "https://www.netflix.com/tv2", youtube: "https://yt.be/activate",
    audible: "https://www.amazon.com/code", firefox: "https://firefox.com/pair",
  };
  const url = $derived(id === "com.netflix.mediaclient" || (brand === "spotify" && id !== "com.spotify.tv.android") ? undefined : links[brand]);
  let panel: HTMLElement, entry: HTMLInputElement | undefined = $state();
  let code = $state(""), busy = $state(false), note = $state("");
  let target = $state.raw<Target | null>(null);
  let generation = 0;
  let timeout: ReturnType<typeof setTimeout>;
  function reset(message = "") {
    generation++;
    clearTimeout(timeout);
    if (entry) entry.value = "";
    busy = false;
    code = "";
    target = null;
    note = message;
  }
  onMount(() => {
    if (scanned && window.isSecureContext && window.crypto.subtle) { code = scanned; void submit(); }
    panel.scrollIntoView({ block: "nearest" });
    const clear = () => reset();
    window.addEventListener("pagehide", clear);
    return () => { window.removeEventListener("pagehide", clear); reset(); };
  });

  async function relay(action: "lookup" | "send", data = {}) {
    const response = await fetch("/api/keyboard/" + action, {
      method: "POST", redirect: "error", cache: "no-store", referrerPolicy: "no-referrer",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ code, site: brand, ...data }), signal: AbortSignal.timeout(8000),
    });
    if (!response.ok) throw new Error();
    return response.json();
  }
  async function submit() {
    if (busy) return;
    const current = ++generation;
    busy = true;
    note = "";
    try {
      if (!target) {
        const peer: Target = await relay("lookup");
        if (!validTarget(peer) || peer.site !== brand || await fieldCode(peer) !== code) throw new Error();
        if (generation !== current) return;
        target = peer;
        timeout = setTimeout(() => reset("Code expired. Request a new one on the tablet."), 90_000);
        await tick();
        entry?.focus();
        panel.scrollIntoView({ block: "nearest" });
      } else if (entry) {
        const value = entry.value;
        entry.value = "";
        const letter = await sealField(target, code, value);
        if (generation !== current) return;
        const result = await relay("send", letter);
        if (!result?.queued) throw new Error();
        if (generation === current) reset("Sent. Tap Insert on your tablet. Use a new code for the next field.");
      }
    } catch {
      if (generation === current) reset("Couldn’t connect. Check the app and request a new code on your tablet.");
    } finally {
      if (generation === current) busy = false;
    }
  }
</script>

<div class="signin" bind:this={panel}>
  {#if brand === "spotify" && !scanned}
    <a href="#accounts">Connect Spotify for playback controls →</a>
  {/if}
  {#if id === LANDSCAPE}
    <strong>Sign in with ViewTube Landscape</strong>
    <p>On the Tread, tap YouTube in the dock. In ViewTube Landscape choose <b>You → Sign in</b>. Scan the QR code with your phone and review Google’s permissions before approving.</p>
    <small>This is an unofficial player. You can also watch signed out. All apps → YouTube Web has a separate login.</small>
  {:else if id === PLEZY}
    <strong>Sign in with Plex on your phone</strong>
    <p>On the Tread, open Plezy and tap <b>Show QR Code</b>. Scan it with your phone and approve on Plex’s website. Plezy will open your library.</p>
    <small>For browser sign-in, open All apps → Plex Web on the Tread. It uses a separate session.</small>
  {:else if id === "com.netflix.mediaclient"}
    <p>Sign in directly on the tablet. Enter your email or phone number and use the code Netflix sends you, or choose your password.</p>
  {:else if website}
    <strong>Type from this device</strong>
    {#if !window.isSecureContext || !window.crypto.subtle}
      <p>Open the companion over HTTPS to use the keyboard.</p>
    {:else}
      {#if scanned && !target}
        {#if busy}<p>Connecting to the Tread…</p>
        {:else}<p>For another field, tap Keyboard on the Tread and scan the new QR code.</p>{/if}
      {:else if !target}
        <ol>
          <li>On the Tread, open {name} and choose {brand === "plex" ? "the email sign-in option" : "Sign in"}.</li>
          <li>Tap <b>Keyboard</b> on the Stride toolbar, then tap inside the email or password box.</li>
          <li>Scan the QR code with your phone or enter the <b>10-digit Stride code</b> shown at the top of the Tread. It lasts 90 seconds.</li>
        </ol>
        <details><summary>No code?</summary>
          <p>Finish any Stride timer and check Settings → Companion on the tablet. Tap directly inside the sign-in box. If the site uses a separate window or another provider, use the on-screen keyboard instead.</p>
        </details>
      {:else}
        <p>Check the address, send one field, then tap <b>Insert</b> on the Tread. Repeat with a new code for the next field.</p>
      {/if}
      {#if !scanned || target}
      <form onsubmit={e => { e.preventDefault(); void submit(); }} autocomplete="off">
        {#if target}
          <label>{target.kind === "password" ? "Password" : "Email or username"} for {target.host}
            <input bind:this={entry} type={target.kind === "password" ? "password" : "text"} required maxlength="256"
              autocapitalize="off" spellcheck="false" autocomplete="off" disabled={busy} data-1p-ignore data-lpignore="true" />
          </label>
          <button class="action" disabled={busy}>Send to tablet</button>
          <button type="button" class="cancel" onclick={() => reset()}>Cancel</button>
        {:else}
          <label>Stride code from the Tread
            <input type="text" inputmode="numeric" placeholder="10 digits" value={code} disabled={busy}
              oninput={e => { code = e.currentTarget.value.replace(/\s/g, ""); }} required autocomplete="off" />
          </label>
          <button class="action" disabled={busy || !/^\d{10}$/.test(code)}>Connect</button>
        {/if}
      </form>
      {/if}
      <div role="status">{note}</div>
      <small>Encrypted for the tablet. Stride doesn’t save what you type. Website sign-ins are shared across profiles.</small>
    {/if}
  {:else if brand === "peloton"}
    <p>Use Peloton’s own sign-in screen. If it shows a QR code, scan it with your phone. Stride can’t type into the Peloton app.</p>
  {:else if brand === "firefox"}
    <p>Open the link in Firefox on your computer, then scan the QR code with Firefox on your tablet if a camera is available. Review what you sync on a shared device.</p>
  {:else}
    <p>Choose <b>Sign in</b> in the {name} app on the tablet. If it shows a device code, enter it on {name}’s site. Otherwise, sign in directly in the app.</p>
  {/if}
  {#if url && !website && id !== PLEZY}
    <a href={url} target="_blank" rel="noopener noreferrer" referrerpolicy="no-referrer">
      {brand === "firefox" ? "Pair Firefox" : "Enter a device code"}
      <span>{new URL(url).hostname.replace(/^www\./, "")} ↗</span>
    </a>
  {/if}
</div>

<style>
  .signin { padding: .9rem 1.1rem 1rem; background: #0a84ff0b; display: grid; gap: .63rem; box-shadow: inset 0 1px 0 #ffffff12; }
  ol { padding-left:1.2rem; margin:0; line-height:1.45; font-size:.95rem; }
  li+li { margin-top:.35rem; }
  summary { cursor:pointer; color:#86caff; }
  .signin strong { font-weight: 620; }
  .signin p, .signin small { color: #c4c5cd; padding: 0; margin: 0; line-height: 1.45; font-size: .92rem; }
  .signin small { font-size: .82rem; color: var(--label-2); }
  form { display: flex; align-items: flex-end; gap: .55rem; flex-wrap: wrap; }
  label { display: grid; flex: 1 1 11rem; gap: .35rem; min-width: 0; font-size: .85rem; }
  .signin input { box-sizing: border-box; width: 100%; min-height: 2.8rem; border-radius: .75rem; border: 1px solid #ffffff27; background: #0003; color: white; font: inherit; font-size: 1rem; padding: .55rem .8rem; }
  .signin button { padding: 0 1rem; min-height: 2.8rem; border-radius: .8rem; font-size: .94rem; font-weight: 600; }
  .action { background: #0077e6; }
  .cancel { background: var(--fill); }
  .action:disabled { opacity: .48; }
  [role=status] { font-size: .9rem; }
  [role=status]:empty { display: none; }
  a { font-size: .9rem; color: #72bdff; text-decoration: none; display: flex; flex-wrap: wrap; gap: .4rem; justify-content: space-between; align-items: center; min-height: 2.55rem; border-top: 1px solid #ffffff12; padding-top: .4rem; }
  a:hover { text-decoration: underline; }
</style>
