// The Android side. In a normal browser (bun run dev) a sample stands in for it.
export interface AppInfo { id: string; name: string }
export interface Bluetooth { on: boolean; devices: { id: string; name: string; audio: boolean; connected: boolean }[] }
export interface Heart { state: "off" | "searching" | "connecting" | "live" | "blocked" | "bluetooth"; bpm: number; name: string; chosen: boolean; average: number; peak: number; found: Record<string, string> }
export interface Audio { open: boolean; app: string; playing: boolean; title: string; author: string; art: string }

export interface Readings {
  detectionReady?: boolean; motionAgoMs?: number; confirmedRest?: boolean;
  autoMs?: number; autoState?: "waiting" | "recording" | "paused" | "expired";
  mph?: number; grade?: number; miles?: number; peak_mph?: number; peak_grade?: number; partial?: boolean;
}

export interface TreadTelemetry {
  state: "unsupported" | "unavailable" | "waiting" | "listening" | "invalid" | "expired" | "received";
  ageMs?: number;
  mph?: number;
  grade?: number;
}

interface KeyFieldCounts {
  treadMaps: number;
  keyFieldMaps: number;
}

export interface TreadReceipts extends KeyFieldCounts {
  initial: "unsupported" | "unavailable" | "waiting" | "listening";
  seconds: number; registrations: number; failures: number; disconnects: number;
  PAIR: number; SINGLE: number; DEFAULTS: number; INVALID: number;
  MISSING_MAP: number; OTHER: number; UNREADABLE: number;
}

export interface PluginReadings {
  state: "off" | "waiting" | "listening" | "unsupported" | "unavailable" | "unconfirmed";
  updates?: number; packets?: number;
  speed?: number; incline?: number; ageMs?: number;
}

export interface RelayReport extends KeyFieldCounts {
  registrations: number; disconnects: number; updates: number; metrics: number;
  pairs: number; unreadable: number; outcome: "off" | "unavailable" | "unconfirmed";
}

export interface JustRunStatus {
  connected: boolean;
  enabled: boolean;
  registration?: { windows: boolean; viewIds: boolean; announcements: boolean };
  checks?: { scans: number; readable: number; bothLabels: number; pairs: number };
  waiting?: "screen" | "values" | "expired";
  display?: { speed?: string; incline?: string; distance?: string; age: number };
  keyNotice?: { event: "removal" | "reattachment"; age: number };
}

export function justRunWaiting(reader: JustRunStatus) {
  const checks = reader.checks;
  if (!checks?.scans) return "Waiting for two clearly labeled readings with units.";
  if (!checks.readable) return "Android hasn’t provided a complete, readable workout screen.";
  if (!checks.bothLabels) return "Speed and incline haven’t appeared together in the readable labels.";
  return "Both labels appeared, but Stride couldn’t confirm the values and units together.";
}

export function justRunValues(display: NonNullable<JustRunStatus["display"]>) {
  return [display.speed, display.incline && display.incline + " requested incline", display.distance]
    .filter(Boolean).join(" · ");
}

interface Bridge {
  keyboardCode?(request: number, code: string): void;
  keyboardField?(request: number, value: string): void;
  beginDashboardShare?(): void;
  stopDashboardShare?(): void;
  dashboardFrame?(request: number): void;
  justRunStatus(): string;
  readJustRun(enabled: boolean): void;
  startLiveMetrics?(session: number): void;
  collectMetrics?(session: number, enabled: boolean): void;
  collectionState?(): string;
  recordMetrics(session: number, on: boolean, restored: boolean): void;
  watchMovement?(enabled:boolean):void;
  restoreMeasured?(id: number, miles: number, speed: number, grade: number): void;
  claimMovement?(id:number):boolean;
  recordAutomatic?(session: number, on: boolean, saved: number, restored: boolean): void;
  workoutBar?(session: number, show: boolean, elapsed: number): void;
  readings(): string;
  treadTelemetry?(): string;
  treadReceipts?(): string;
  listenToPlugin?(enabled: boolean): void;
  prismReadings?(): string;
  readAfferFree?(enabled: boolean): void;
  afferFreeReadings?(): string;
  pluginReadings?(): string;
  relayReport?(): string;
  closeTreadTelemetry?(): void;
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
  /** Sends to the companion. The answer comes to dashReply, with status 0 when there was none. */
  post(id: number, url: string, key: string, body: string): void;
}

declare global {
  interface Window {
    Native?: Bridge;
    dashAway?: (away: boolean) => void;
    dashReply?: (id: number, status: number, text: string) => void;
    dashFrame?: (id: number, jpeg: string) => void;
    stopKeyboard?: () => void;
    startKeyboard?: (request: number, site: import("../../../shared/keyboard").Site, host: string, kind: "account" | "password") => void;
    dashShareLost?: () => void;
  }
}

const say = (what: string) => () => console.log("native:", what);
const sample: Bridge = {
  justRunStatus: () => '{"connected":false,"enabled":false}',
  readJustRun: () => {},
  recordMetrics: () => {},
  readings: () => "{}",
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
  post: (id, url, key, body) => void fetch(url, { method: "POST", headers: { "content-type": "application/json", authorization: `Bearer ${key}` }, body }).then(async (r) => window.dashReply?.(id, r.status, await r.text()), () => window.dashReply?.(id, 0, "")),
};
export const native: Bridge = window.Native ?? sample;
export const isTread = native.machine() === "tread";
export const isTablet = !!window.Native;
export const justRunStatus = () => JSON.parse(native.justRunStatus()) as JustRunStatus;
export const bluetooth = () => JSON.parse(native.bluetooth()) as Bluetooth;
export const heart = () => JSON.parse(native.heart()) as Heart;
export const audio = () => JSON.parse(native.audio()) as Audio;
export const installed = () => JSON.parse(native.apps()) as AppInfo[];
export const readings = () => JSON.parse(native.readings()) as Readings;
