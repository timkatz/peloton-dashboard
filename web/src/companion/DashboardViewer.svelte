<script lang="ts">
  import { onMount } from "svelte";
  import { FRAME_MS, openFrame, viewCode, viewKeys } from "../../../shared/view";

  let { tablet, close }: { tablet: string; close: () => void } = $props();
  let dialog: HTMLDialogElement;
  let code = $state(""), image = $state(""), error = $state(""), seconds = $state(0);
  let viewer = "", ended = false, next: ReturnType<typeof setTimeout>, expiry: ReturnType<typeof setTimeout>;
  let previous = "", peer = "", key: CryptoKey | undefined;

  async function post(action: "request" | "poll" | "end", message: object) {
    const r = await fetch("/api/view/" + action, {
      method: "POST", headers: { "content-type": "application/json" },
      body: JSON.stringify({ tablet, ...message }), cache: "no-store", redirect: "error",
      keepalive: action === "end", signal: AbortSignal.timeout(4500),
    });
    if (!r.ok) throw new Error(r.status === 409 ? "busy" : "ended");
    return await r.json();
  }

  function clearImage() {
    if (image) URL.revokeObjectURL(image);
    image = "";
  }

  function end() {
    ended = true;
    clearTimeout(next);
    clearTimeout(expiry);
    clearImage();
    code = previous = "";
    key = undefined;
    if (viewer) void post("end", { viewer }).catch(() => {});
    viewer = "";
  }

  function leave() { end(); close(); }

  async function start() {
    if (!crypto.subtle) { error = "Use the companion’s private HTTPS address or localhost to view a dashboard."; return; }
    try {
      const keys = await viewKeys();
      const digits = await viewCode(keys.publicKey);
      if (ended) return;
      viewer = (await post("request", { publicKey: keys.publicKey })).viewer;
      if (ended) return end();
      code = digits;
      async function poll() {
        try {
          const result = await post("poll", { viewer });
          if (ended) return;
          seconds = Math.ceil(result.remaining / 1000);
          if (result.publicKey) {
            code = "";
            if (peer && result.publicKey !== peer) throw new Error();
            peer = result.publicKey;
            key ??= await keys.shared(peer);
          }
          if (ended) return;
          if (key && result.frame && previous !== result.frame) {
            const blob = await openFrame(key, result.frame);
            if (ended) return;
            clearImage();
            previous = result.frame;
            image = URL.createObjectURL(blob);
            clearTimeout(expiry);
            expiry = setTimeout(() => { end(); error = "Dashboard stopped updating."; }, FRAME_MS);
          }
          next = setTimeout(poll, 900);
        } catch { if (!ended) { end(); error = "Dashboard view ended."; } }
      }
      void poll();
    } catch (e) {
      end();
      error = e instanceof Error && e.message === "busy" ? "A viewer is already waiting or connected." : "Couldn’t start the viewer.";
    }
  }

  onMount(() => {
    dialog.showModal();
    void start();
    const hidden = () => { if (document.hidden) leave(); };
    document.addEventListener("visibilitychange", hidden);
    window.addEventListener("pagehide", leave);
    return () => {
      end();
      document.removeEventListener("visibilitychange", hidden);
      window.removeEventListener("pagehide", leave);
    };
  });
</script>

<dialog bind:this={dialog} aria-label="View Stride dashboard" oncancel={leave}>
  <header>
    <div><b>Stride dashboard</b><small>View only{seconds && !error ? " · " + seconds + "s remaining" : ""}</small></div>
    <button onclick={leave}>{error ? "Close" : "End view"}</button>
  </header>
  {#if image}
    <img src={image} alt="Shared Stride dashboard" />
    <p>Images are delayed. Never use this view to assess belt motion or safety.</p>
  {:else if error}
    <p role="status">{error}</p>
  {:else if code}
    <div class="waiting">
      <small>ONE-TIME VIEWING CODE</small>
      <strong>{code.slice(0, 5)} {code.slice(5)}</strong>
      <p>On the tablet, open Stride → Settings → Companion. Enter this code and choose Share for 2 minutes.</p>
    </div>
  {:else}
    <p role="status">Waiting for the dashboard…</p>
  {/if}
</dialog>

<style>
  dialog { width: min(70rem, 94vw); max-height: 92dvh; box-sizing: border-box; background: #151e23; color: white; padding: clamp(1rem,3vw,2rem); border: 1px solid #ffffff30; border-radius: 1.5rem; box-shadow: 0 1rem 5rem #0009; }
  dialog::backdrop { background: #060b10d9; }
  header { display: flex; justify-content: space-between; align-items: center; gap: .75rem; }
  header b { font-size: 1.2rem; }
  small { display: block; font-size: .85rem; color: #9ce9d7; margin-top: .25rem; }
  button { padding: .7rem 1rem; background: #ffffff1c; border-radius: 1rem; white-space: nowrap; font-weight: 600; }
  img { width: 100%; max-height: 65dvh; display: block; margin-top: 1.25rem; border-radius: 1rem; object-fit: contain; }
  .waiting { text-align: center; padding: 3rem 0; }
  .waiting small { font-weight: 700; letter-spacing: .1em; }
  strong { display: block; margin: 1rem 0; font-size: clamp(1.6rem,7vw,4rem); font-variant-numeric: tabular-nums; letter-spacing: .07em; }
  p { color: #c2cacf; margin: 1rem 0 0; line-height: 1.5; }
  .waiting p { max-width: 30rem; margin-inline: auto; }
</style>
