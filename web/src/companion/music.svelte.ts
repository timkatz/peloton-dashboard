import { musicActions, type Song } from "../../../shared/music";
import { player, connected } from "./spotify";
import { SpotifyError } from "./spotifyLimits";

type Link = { tablet: string; person: string; owner: string };
const resumeKey = "stride.music.resume";
export const music = $state({ automatic: false, tablet: "", person: "", status: "" });
let active: Link | undefined;
let timer: ReturnType<typeof setTimeout>;

class Occupied extends SpotifyError {}
async function send(link: Link, update: { song?: Song | null; end?: boolean }) {
  const res = await fetch("/api/music", {
    method:"POST", redirect:"error", cache:"no-store", headers:{"Content-Type":"application/json"},
    body:JSON.stringify({...link, ...update}), signal:AbortSignal.timeout(6000), keepalive:!!update.end
  });
  if (res.status === 409) throw new Occupied("Check tablet pairing or stop sharing from the other tab.");
  if (!res.ok) throw Error();
  return res.json();
}

export function stopMusic(status = "") {
  sessionStorage.removeItem(resumeKey);
  end(status);
}

function end(status = "") {
  clearTimeout(timer);
  const old = active;
  active = undefined;
  Object.assign(music, {automatic:false, tablet:"", person:"", status});
  if (old) void send(old, {end:true}).catch(() => {});
}

window.addEventListener("pagehide", () => end());

// A copied tab must not start a second relay. Only restore a deliberate reload.
let checked = false;
export function resumeMusic(person: string, tablets: string[], visible: boolean) {
  if (checked) return;
  checked = true;
  const saved = sessionStorage.getItem(resumeKey);
  if (!saved) return;
  sessionStorage.removeItem(resumeKey);
  const nav = performance.getEntriesByType("navigation")[0] as PerformanceNavigationTiming;
  if (nav?.type !== "reload" || !visible || !connected()) return;
  try {
    const target = JSON.parse(saved);
    if (target.person === person && tablets.includes(target.tablet)) {
      shareMusic(target.tablet, person, true, true);
    }
  } catch { /* Ignore corrupt tab state. */ }
}

export function shareMusic(tablet: string, person: string, automatic = false, restoring = false) {
  if (!tablet || !person || !connected() || active) return;
  if (automatic) sessionStorage.setItem(resumeKey, JSON.stringify({ tablet, person }));
  const owner = Array.from(crypto.getRandomValues(new Uint8Array(32)), b => b.toString(16).padStart(2,"0")).join("");
  const link = active = {tablet, person, owner};
  Object.assign(music, {automatic, tablet, person, status:"Connecting…"});
  const restoreUntil = Date.now() + 16000;
  const until = automatic ? Infinity : Date.now() + 2 * 60 * 60_000;
  let next = 0;
  async function tick() {
    if (active !== link) return;
    if (Date.now() >= until || !connected()) return stopMusic("Sharing ended.");
    try {
      const { watching, action } = await send(link, {});
      if (active !== link) return;
      restoring = false;
      if (action && musicActions.includes(action)) {
        const result = await player(action);
        if (result.text) throw new SpotifyError(result.text);
        await new Promise(resolve => setTimeout(resolve, 500));
        next = 0;
      }
      if (active !== link) return;
      if (!watching) {
        music.status = "Waiting for the dashboard widget…";
        next = 0;
      } else if (Date.now() >= next) {
        const result = await player("currently-playing");
        if (active !== link) return;
        await send(link, {song:result.song ?? null});
        if (active !== link) return;
        music.status = result.song ? "Sharing with the dashboard" : "Waiting for Spotify playback…";
        next = Date.now() + 12000;
      }
      timer = setTimeout(tick, 1200);
    } catch (error) {
      // The old channel can survive pagehide for up to 15 seconds.
      if (active === link && restoring && error instanceof Occupied && Date.now() < restoreUntil) {
        timer = setTimeout(tick, 1500);
        return;
      }
      if (active === link) stopMusic(error instanceof SpotifyError ? error.message : "Sharing interrupted. Start sharing again.");
    }
  }
  void tick();
}
