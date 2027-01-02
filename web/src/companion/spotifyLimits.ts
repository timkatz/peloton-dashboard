// Keep cooldowns across reloads and tabs. Only deadlines and quota flags persist.
export class SpotifyError extends Error {}

export function allowedRedirect(url: URL) {
  const loopback = url.hostname === "127.0.0.1" || url.hostname === "[::1]";
  if (loopback) return !!url.port && ["http:", "https:"].includes(url.protocol);
  return url.protocol === "https:" && !/(^|\.)localhost\.?$/i.test(url.hostname) && !url.hostname.includes("*");
}

function waitMessage(quota: boolean, seconds: number) {
  const why = quota ? "Spotify quota exhausted." : "Spotify rate limit reached.";
  return new SpotifyError(why + " Try again in " + (seconds < 60 ? seconds + " seconds." : Math.ceil(seconds / 60) + " minutes."));
}

export async function limited(endpoint: string, request: () => Promise<Response>, retryRead = false): Promise<Response> {
  const key = "stride.spotify.limit." + endpoint;
  const stored = localStorage.getItem(key);
  if (stored) {
    const { until, quota } = JSON.parse(stored);
    if (until > Date.now()) throw waitMessage(quota, Math.ceil((until - Date.now()) / 1000));
    localStorage.removeItem(key);
  }
  const response = await request();
  if (response.status !== 429) return response;
  const body = await response.json().catch(() => null);
  const quota = (body?.error?.reason ?? body?.reason) === "QUOTA_EXCEEDED";
  const delay = Number(response.headers.get("Retry-After"));
  const valid = Number.isFinite(delay) && delay > 0;
  const seconds = valid ? Math.ceil(delay) : 60;
  localStorage.setItem(key, JSON.stringify({ quota, until: Date.now() + seconds * 1000 }));
  // Never replay a playback command. Only retry a short, explicit wait on a read.
  if (!quota && retryRead && valid && seconds <= 3) {
    await new Promise(resolve => setTimeout(resolve, seconds * 1000));
    return limited(endpoint, request);
  }
  throw waitMessage(quota, seconds);
}
