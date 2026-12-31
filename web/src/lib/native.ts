// The Android side. In a normal browser (bun run dev) a sample stands in for it.
export interface AppInfo { id: string; name: string }
export interface Bluetooth { on: boolean; devices: { id: string; name: string; audio: boolean; connected: boolean }[] }
export interface Heart { state: "off" | "searching" | "connecting" | "live" | "blocked"; bpm: number; name: string; chosen: boolean; average: number; peak: number; found: Record<string, string> }
export interface Audio { open: boolean; app: string; playing: boolean; title: string; author: string; art: string }

interface Bridge {
  audio(): string;
  audioDo(what: "toggle" | "back" | "next" | "open"): void;
  apps(): string;
  machine(): string;
  openApp(id: string): void;
  openVideo(id: string, title: string): void;
  openSite(url: string): void;
  openSystem(page: string): void;
  bluetooth(): string;
  connect(id: string, on: boolean): boolean;
  heart(): string;
  heartOn(on: boolean): void;
  heartPick(id: string): void;
  heartReset(): void;
  heartPerson(key: string): void;
}

declare global { interface Window { Native?: Bridge; dashAway?: (away: boolean) => void } }

const say = (what: string) => () => console.log("native:", what);
const sample: Bridge = {
  apps: () => JSON.stringify([{ id: "com.peloton.activity", name: "Peloton" }, { id: "com.netflix.mediaclient", name: "Netflix" }, { id: "org.mozilla.firefox", name: "Firefox" }]),
  audio: () => JSON.stringify({ open: true, app: "audible", playing: true, title: "A Sample Book", author: "Sample Author", art: "" }),
  audioDo: () => {},
  machine: () => "tread",
  openApp: say("app"), openVideo: say("video"), openSite: say("site"), openSystem: say("system"),
  bluetooth: () => JSON.stringify({ on: true, devices: [{ id: "1", name: "Sample AirPods", audio: true, connected: true }, { id: "2", name: "Sample headphones", audio: true, connected: false }] }),
  connect: () => true,
  heart: () => JSON.stringify({ state: "live", bpm: 104, name: "Sample band", chosen: true, average: 104, peak: 121, found: {} }),
  heartOn: () => {},
  heartPick: () => {},
  heartReset: () => {},
  heartPerson: () => {},
};
export const native: Bridge = window.Native ?? sample;
export const isTread = native.machine() === "tread";
export const isTablet = !!window.Native;
export const bluetooth = () => JSON.parse(native.bluetooth()) as Bluetooth;
export const heart = () => JSON.parse(native.heart()) as Heart;
export const audio = () => JSON.parse(native.audio()) as Audio;
export const installed = () => JSON.parse(native.apps()) as AppInfo[];
