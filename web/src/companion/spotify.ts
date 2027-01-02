import { playback, type Song } from "../../../shared/music";
import { allowedRedirect, limited, SpotifyError } from "./spotifyLimits";
// Browser-only Spotify authorization. Never add tokens to shared preferences.
const pending = "stride.spotify.pending";
const session = "stride.spotify.session";
const client = "stride.spotify.client";
export const redirect = location.origin + "/";
export const canConnect = window.isSecureContext && allowedRedirect(new URL(redirect));
export const configured = () => localStorage.getItem(client) ?? "";
export const connected = () => !!sessionStorage.getItem(session);
let generation = 0;
export const disconnect = () => {
  generation++;
  cache = undefined;
  sessionStorage.removeItem(session);
  sessionStorage.removeItem(pending);
};
const base64url = (data: Uint8Array) => btoa(String.fromCharCode(...data)).replaceAll("+", "-").replaceAll("/", "_").replace(/=+$/, "");
const random = () => base64url(crypto.getRandomValues(new Uint8Array(32)));
const scope = "user-read-currently-playing user-modify-playback-state";
export async function authorize(id: string) {
  if (!/^[a-zA-Z0-9]{32}$/.test(id) || !canConnect) throw Error();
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
  const res = await limited("token", () => fetch("https://accounts.spotify.com/api/token", {
    method: "POST", body: new URLSearchParams({client_id: id, ...fields}),
    redirect: "error", cache: "no-store", credentials: "omit", signal: AbortSignal.timeout(12000)
  }));
  if (generation !== current) throw Error();
  if (!res.ok) {
    if (res.status === 403) throw new SpotifyError(forbidden);
    if (res.status === 400 || res.status === 401) {
      disconnect();
      throw new SpotifyError("Spotify authorization expired or was rejected. Check your Client ID and connect again.");
    }
    throw new SpotifyError("Spotify authorization is temporarily unavailable. Try again later.");
  }
  const data = await res.json();
  if (generation !== current) throw Error();
  const refresh = data.refresh_token || fields.refresh_token;
  if (!data.access_token || !refresh || !(data.expires_in > 0)) {
    disconnect();
    throw new SpotifyError("Spotify returned an incomplete session. Connect again.");
  }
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
  if (!canConnect || !request || request.state !== state || request.expires < Date.now()) return "Sign-in expired or didn’t match this tab. Try again.";
  if (!code) return "Spotify sign-in cancelled.";
  await exchange(request.id, {grant_type:"authorization_code", code, redirect_uri:redirect, code_verifier:request.verifier});
  return "";
}

export type Action = "currently-playing" | "play" | "pause" | "next" | "previous";
type Playback = { song?: Song | null; text: string; url?: string };
let cache: { until: number; value: Playback } | undefined;
const forbidden = "Check that the app owner has Premium, you’re on the app’s user list and playback permissions were granted. Controls also require your own Premium account.";

let refreshing: Promise<Session> | undefined;
export async function player(action: Action): Promise<Playback> {
  let auth: Session = JSON.parse(sessionStorage.getItem(session) || "null");
  if (!auth) throw new SpotifyError("Connect Spotify again.");
  const read = action === "currently-playing";
  if (read && cache && cache.until > Date.now()) return cache.value;
  cache = undefined;
  if (auth.expires < Date.now() + 30000) {
    refreshing ??= exchange(auth.id, {grant_type:"refresh_token", refresh_token:auth.refresh})
      .finally(() => { refreshing = undefined; });
    auth = await refreshing;
  }
  const current = generation;
  const res = await limited(action, () => {
    if (generation !== current) throw new SpotifyError("Spotify session changed.");
    return fetch("https://api.spotify.com/v1/me/player/" + action + (read ? "?additional_types=episode" : ""), {
      method: read ? "GET" : action === "next" || action === "previous" ? "POST" : "PUT",
      headers: { Authorization: "Bearer " + auth.access }, credentials:"omit", redirect:"error",
      cache:"no-store", signal:AbortSignal.timeout(10000)
    });
  }, read);
  if (generation !== current) throw Error();
  if (res.status === 401) { disconnect(); throw new SpotifyError("Session expired. Connect Spotify again."); }
  if (res.status === 403) throw new SpotifyError(forbidden);
  if (res.status === 404 || (read && res.status === 204)) return { text:"Start playback in Spotify on the device you want to use." };
  if (!res.ok) throw new SpotifyError("Spotify couldn’t complete this request. Try again later.");
  if (!read) return {text:""};
  const {item, is_playing} = await res.json();
  if (generation !== current) throw Error();
  const value = playback(item, is_playing);
  cache = { value, until: Date.now() + 4000 };
  setTimeout(() => { if (cache && cache.until <= Date.now()) cache = undefined; }, 4000);
  return value;
}

// Only called by the explicit remember button. Access tokens never leave this
// browser for the relay. The server renews access on demand.
export async function rememberGrant(tablet:string,person:string) {
  if (location.protocol !== "https:") throw Error();
  if (refreshing) await refreshing;
  const auth:Session = JSON.parse(sessionStorage.getItem(session) || "null");
  if (!auth?.refresh) throw new SpotifyError("Connect Spotify again.");
  const result = await manageSpotify("enable",{tablet,person,id:auth.id,refresh:auth.refresh});
  if (result.tablet !== tablet || result.person !== person) throw Error();
  disconnect();
  return result;
}

export type Remembered = {available?:boolean; occupied?:boolean; tablet?:string; person?:string; note?:string; retry?:boolean};
export async function manageSpotify(action:"status"|"enable"|"retry"|"remove", fields = {}):Promise<Remembered> {
  const res = await fetch("/api/music/remember",{
    method:"POST",cache:"no-store",redirect:"error",headers:{"content-type":"application/json"},
    body:JSON.stringify({action,...fields}),signal:AbortSignal.timeout(10000)
  });
  if (!res.ok) throw Error();
  return res.json();
}
