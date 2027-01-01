// The viewer and tablet each create a fresh key pair. The relay only receives
// public keys and sealed frames. The code entered on the tablet identifies
// the viewer's public key, even on the tablet's plain HTTP transport.
export const VIEW_MS = 120_000;
export const FRAME_MS = 6_000;
export const MAX_FRAME = 512_000;
const curve = { name: "ECDH", namedCurve: "P-256" };

function encode(bytes: Uint8Array): string {
  let s = "";
  for (let i = 0; i < bytes.length; i += 8192) s += String.fromCharCode(...bytes.subarray(i, i + 8192));
  return btoa(s);
}
function decode(data: string) {
  return Uint8Array.from(atob(data), (c) => c.charCodeAt(0));
}

export async function viewCode(publicKey: string) {
  const raw = decode(publicKey);
  if (raw.length !== 65 || raw[0] !== 4 || encode(raw) !== publicKey) throw new Error("Bad public key");
  const digest = new DataView(await crypto.subtle.digest("SHA-256", raw));
  return String((digest.getUint32(0) * 65536 + digest.getUint16(4)) % 1e10).padStart(10, "0");
}

export async function viewKeys() {
  const keys = await crypto.subtle.generateKey(curve, false, ["deriveKey"]);
  const publicKey = encode(new Uint8Array(await crypto.subtle.exportKey("raw", keys.publicKey)));
  return {
    publicKey,
    async shared(peer: string) {
      const key = await crypto.subtle.importKey("raw", decode(peer), curve, false, []);
      return crypto.subtle.deriveKey({ name: "ECDH", public: key }, keys.privateKey,
        { name: "AES-GCM", length: 256 }, false, ["encrypt", "decrypt"]);
    },
  };
}

export async function sealFrame(key: CryptoKey, jpeg: string) {
  const iv = crypto.getRandomValues(new Uint8Array(12));
  const encrypted = await crypto.subtle.encrypt({ name: "AES-GCM", iv }, key, decode(jpeg));
  const frame = encode(iv) + encode(new Uint8Array(encrypted));
  if (frame.length > MAX_FRAME) throw new Error("Frame too large");
  return frame;
}

export async function openFrame(key: CryptoKey, frame: string) {
  if (frame.length > MAX_FRAME) throw new Error("Frame too large");
  const iv = decode(frame.slice(0, 16));
  const jpeg = await crypto.subtle.decrypt({ name: "AES-GCM", iv }, key, decode(frame.slice(16)));
  return new Blob([jpeg], { type: "image/jpeg" });
}
