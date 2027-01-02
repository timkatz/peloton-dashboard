// Browser-only Spotify authorization. Never add tokens to shared preferences.
const pending = "stride.spotify.pending";
const session = "stride.spotify.session";
const client = "stride.spotify.client";
export const redirect = location.origin + "/";
export const configured = () => localStorage.getItem(client) ?? "";
export const connected = () => !!sessionStorage.getItem(session);
let generation = 0;
export const disconnect = () => {
  generation++;
  sessionStorage.removeItem(session);
  sessionStorage.removeItem(pending);
};
const base64url = (data: Uint8Array) => btoa(String.fromCharCode(...data)).replaceAll("+", "-").replaceAll("/", "_").replace(/=+$/, "");
const random = () => base64url(crypto.getRandomValues(new Uint8Array(32)));
const scope = "user-read-currently-playing user-modify-playback-state";
export async function authorize(id: string) {
  if (!/^[a-zA-Z0-9]{32}$/.test(id) || !window.isSecureContext) throw Error();
  const verifier = random(), state = random();
  const digest = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(verifier));
  localStorage.setItem(client, id);
  sessionStorage.setItem(pending, JSON.stringify({ id, state, verifier, expires: Date.now() + 600000 }));
  const params = new URLSearchParams({ client_id: id, response_type: "code", redirect_uri: redirect,
    state, scope, code_challenge_method: "S256", code_challenge: base64url(new Uint8Array(digest)), show_dialog: "true" });
  location.assign("https://accounts.spotify.com/authorize?" + params);
}

type Session = { id: string; access: string; refresh: string; expires: number };
async function exchange(id: string, fields: Record<string, string>): Promise<Session> {
  const current = ++generation;
  const res = await fetch("https://accounts.spotify.com/api/token", {
    method: "POST", body: new URLSearchParams({client_id: id, ...fields}),
    redirect: "error", cache: "no-store", credentials: "omit", signal: AbortSignal.timeout(12000)
  });
  if (generation !== current) throw Error();
  if (!res.ok) {
    if (res.status === 400 || res.status === 401) disconnect();
    throw Error();
  }
  const data = await res.json();
  if (generation !== current) throw Error();
  const refresh = data.refresh_token || fields.refresh_token;
  if (!data.access_token || !refresh || !(data.expires_in > 0)) throw Error();
  const next = { id, access: data.access_token, refresh, expires: Date.now() + data.expires_in * 1000 };
  sessionStorage.setItem(session, JSON.stringify(next));
  return next;
}

// Remove the temporary code before mounting the companion or following links.
const query = new URLSearchParams(location.search);
if (query.has("code") || query.has("error")) history.replaceState(null, "", "/#accounts");
export async function finishLogin() {
  if (!query.has("code") && !query.has("error")) return "";
  const code = query.get("code"), state = query.get("state");
  for (const key of ["code","error","state"]) query.delete(key);
  const request = JSON.parse(sessionStorage.getItem(pending) || "null");
  sessionStorage.removeItem(pending);
  if (!request || request.state !== state || request.expires < Date.now()) return "Sign-in expired or didn’t match this tab. Try again.";
  if (!code) return "Spotify sign-in cancelled.";
  await exchange(request.id, {grant_type:"authorization_code", code, redirect_uri:redirect, code_verifier:request.verifier});
  return "";
}

export type Action = "currently-playing" | "play" | "pause" | "next" | "previous";
export async function player(action: Action) {
  let auth: Session = JSON.parse(sessionStorage.getItem(session) || "null");
  if (!auth) throw Error();
  if (auth.expires < Date.now() + 30000) {
    auth = await exchange(auth.id, {grant_type:"refresh_token", refresh_token:auth.refresh});
  }
  const current = generation;
  const read = action === "currently-playing";
  const res = await fetch("https://api.spotify.com/v1/me/player/" + action + (read ? "?additional_types=episode" : ""), {
    method: read ? "GET" : action === "next" || action === "previous" ? "POST" : "PUT",
    headers: { Authorization: "Bearer " + auth.access }, credentials:"omit", redirect:"error",
    cache:"no-store", signal:AbortSignal.timeout(10000)
  });
  if (generation !== current) throw Error();
  if (res.status === 401) { disconnect(); return "Session expired. Connect again."; }
  if (res.status === 403) return "Check Spotify Premium, app access and device permissions.";
  if (res.status === 429) return "Spotify is busy. Wait before trying again.";
  if (res.status === 404 || (read && res.status === 204)) return "Start playback in Spotify on the device you want to use.";
  if (!res.ok) throw Error();
  if (!read) return "";
  const data = await res.json();
  return (data.is_playing ? "Playing" : "Paused") + " · " + (data.item?.name || "Spotify");
}
