// A single sign-in field. Fresh recipient key and verification code for every request.
import { viewKeys } from "./view";
export const FIELD_MS = 90_000;
export const sites = {
  audible: ["www.audible.com", "www.amazon.com", "amazon.com"],
  plex: ["app.plex.tv", "plex.tv", "www.plex.tv", "accounts.plex.tv"],
  spotify: ["accounts.spotify.com", "open.spotify.com"],
  youtube: ["accounts.google.com"],
} as const;
export type Site = keyof typeof sites;
export type Target = { site: Site; host: string; kind: "account" | "password"; publicKey: string };
export type Letter = { sender: string; box: string };

export function validTarget(t: Partial<Target>): t is Target {
  return typeof t.site === "string" && Object.hasOwn(sites, t.site)
    && typeof t.host === "string" && (sites[t.site] as readonly string[]).includes(t.host)
    && (t.kind === "account" || t.kind === "password") && validKey(t.publicKey);
}
export function validKey(value: unknown): value is string {
  return typeof value === "string" && /^B[A-Za-z0-9+/]{86}=$/.test(value);
}
const encoder = new TextEncoder();
const context = (t: Target) => encoder.encode(["stride-field-v1", t.site, t.host, t.kind, t.publicKey].join("|"));
export async function fieldCode(t: Target) {
  if (!validTarget(t)) throw new Error("Unsupported destination");
  const hash = new DataView(await crypto.subtle.digest("SHA-256", context(t)));
  return String((hash.getUint32(0) * 65536 + hash.getUint16(4)) % 1e10).padStart(10, "0");
}

function checked(text: string) {
  if (!text || text.length > 256 || /[\x00-\x1f\x7f]/.test(text)) throw new Error("Invalid text");
  return text;
}

export async function sealField(t: Target, code: string, text: string): Promise<Letter> {
  if (await fieldCode(t) !== code) throw new Error("Unverified destination");
  const keys = await viewKeys();
  // Constant-size ciphertext hides the field length from the relay.
  const payload = new Uint8Array(768);
  payload.set(encoder.encode(checked(text)));
  const iv = crypto.getRandomValues(new Uint8Array(12));
  const key = await keys.shared(t.publicKey);
  const encrypted = await crypto.subtle.encrypt({ name: "AES-GCM", iv, additionalData: context(t) }, key, payload);
  return { sender: keys.publicKey, box: btoa(String.fromCharCode(...iv, ...new Uint8Array(encrypted))) };
}

export async function fieldReceiver(site: Site, host: string, kind: Target["kind"]) {
  const keys = await viewKeys();
  const target = { site, host, kind, publicKey: keys.publicKey };
  const code = await fieldCode(target);
  let used = false;
  return { target, code, async open({ sender, box }: Letter) {
    if (used || !validKey(sender) || typeof box !== "string" || box.length !== 1064) throw new Error("Invalid message");
    used = true;
    const bytes = Uint8Array.from(atob(box), c => c.charCodeAt(0));
    const key = await keys.shared(sender);
    const value = await crypto.subtle.decrypt({ name: "AES-GCM", iv: bytes.slice(0, 12), additionalData: context(target) }, key, bytes.slice(12));
    return checked(new TextDecoder("utf-8", { fatal: true }).decode(value).replace(/\0+$/, ""));
  }};
}
