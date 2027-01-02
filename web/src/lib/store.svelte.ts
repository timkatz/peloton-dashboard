// Everything the user can change, kept on the tablet.
import { normalizeDock } from "./sites";
import type { Mode, Workout } from "./activity";
import { clockStyle } from "./format";
import { isTread, native, readings, type Readings } from "./native";
import { changed, demo, keepPeople, keyFor, people, type Person } from "./people.svelte";
import { patternById, tintById } from "./wallpapers";

export const WIDGETS = [
  { id: "start", name: "Start workout" },
  { id: "heart", name: "Heart rate" },
  { id: "goal", name: "Weekly goal" },
  { id: "streak", name: "Streak" },
  { id: "spotify", name: "Spotify Now Playing" },
  { id: "trend", name: "This week" },
  { id: "cheer", name: "Motivation" },
  { id: "weather", name: "Weather" },
  { id: "analog", name: "Clock" },
  { id: "trails", name: "Scenic routes" },
  { id: "date", name: "Date" },
] as const;
export type WidgetId = (typeof WIDGETS)[number]["id"];

export const initial = {
  tint: "forest",
  pattern: "alpine",
  glass: "standard",
  clock24: false,
  widgets: ["start", "goal", "streak", "heart", "weather"] as WidgetId[],
  dock: ["com.peloton.activity", "site:audible", "site:spotify", "site:youtube", "com.netflix.mediaclient", "site:plex", "org.mozilla.firefox"],
  mode: (isTread ? "walk" : "workout") as Mode,
  /** The video category last used in each mode. */
  groups: {} as Partial<Record<Mode, number>>,
  /** Minutes a week. */
  goal: 150,
  handsFree: false, maxBpm: 0,
  streak: "days" as "days" | "weeks",
  idleSeconds: 300,
  face: "landscape",
  faces: {} as Record<string, { tint?: string; font?: string; options: Record<string, string> }>,
  place: null as null | { name: string; latitude: number; longitude: number },
  last: null as null | { id: string; title: string },
};

function load(): typeof initial {
  try {
    const kept = JSON.parse(localStorage.getItem(keyFor("dash")) ?? "{}");
    // Version 0.2 had a timer and no goals.
    if (kept.widgets?.includes("timer")) kept.widgets = kept.widgets.flatMap((w: string) => (w === "timer" ? ["goal", "streak"] : [w]));
    if (Array.isArray(kept.dock)) kept.dock = normalizeDock(kept.dock);
    return { ...structuredClone(initial), ...kept };
  } catch { return structuredClone(initial); }
}
export const prefs = $state(load());
export function save() {
  clockStyle.hour24 = prefs.clock24;
  if (!demo) localStorage.setItem(keyFor("dash"), JSON.stringify(prefs));
  changed();
}
clockStyle.hour24 = prefs.clock24;
/** Takes in settings that were changed somewhere else. */
export function adopt(part: Partial<typeof initial>) {
  const moved = "place" in part && JSON.stringify(part.place) !== JSON.stringify(prefs.place);
  Object.assign(prefs, part);
  if (part.dock) prefs.dock = normalizeDock(part.dock);
  save();
  if (moved) void refreshWeather();
}

export const look = () => ({ tint: tintById(prefs.tint), pattern: patternById(prefs.pattern) });

export type Page = "profile" | "companion" | "look" | "widgets" | "goals" | "dock" | "standby" | "sound" | "heart" | "weather" | "about";
// The address can open the page in a given state, for checking a layout or taking its picture:
// ?settings=look, ?apps, ?standby=flip, ?demo (sample weather).
const query = new URLSearchParams(location.search);
if (query.get("standby")) prefs.face = query.get("standby")!;
export const ui = $state({ settings: query.get("settings") as Page | null, apps: query.has("apps"), activity: query.has("activity"), finish: query.has("finish"), standby: query.has("standby"), away: false });

// ---- The workout under way. Kept, so a restart of the app does not lose it ----
type Measured = { miles: number; speed: number; grade: number };
function measured(stats: Readings): Measured | null {
  if (stats.miles == null || stats.peak_mph == null || stats.peak_grade == null) return null;
  return { miles: stats.miles, speed: stats.peak_mph, grade: stats.peak_grade };
}
const idle = { measured: null as Measured | null, handsFree: false, laps: [] as number[], active: false, on: false, auto: false, mode: prefs.mode, started: 0, saved: 0, since: 0 };
export function stored<T>(key: string, fallback: T): T {
  try { return JSON.parse(localStorage.getItem(key) ?? "null") ?? fallback; } catch { return fallback; }
}
export const session = $state(demo ? { ...idle } : { ...idle, ...stored("session", idle) });
// Never re-arm automatic recording after a restart. Review the last checkpoint.
if (!demo && session.active) {
  if (session.auto) { session.on = false; session.handsFree = false; }
  keepSession(true);
  if (session.auto && session.measured) {
    const { miles, speed, grade } = session.measured;
    native.restoreMeasured?.(session.started, miles, speed, grade);
  }
}
function keepSession(restored = false) {
  if (demo) return;
  if (session.auto) native.recordAutomatic?.(session.started, session.on, session.saved, restored);
  else native.recordMetrics(session.started, session.on, restored);
  localStorage.setItem("session", JSON.stringify(session));
}
export const elapsed = (now: Date) => Math.max(0, Math.floor((session.saved + (session.on && !session.auto ? now.getTime() - session.since : 0)) / 1000));
import { newRun, summary } from "./run";
export const trend = $state(newRun(prefs.maxBpm));
export function startSession(auto = false) {
  native.heartReset();
  Object.assign(trend, newRun(prefs.maxBpm));
  Object.assign(session, { laps: [], active: true, on: true, auto, mode: prefs.mode, started: Date.now(), saved: 0, since: Date.now() });
  keepSession();
}
export const detection = $state({ saved: "" });
export const supportsDetection = !demo && isTread && !!native.watchMovement && !!native.claimMovement && !!native.recordAutomatic;

// Claim the already-measured interval without starting another recorder or
// requesting a Peloton tracking session. Use the first measured time, not the
// time at which the profile enabled detection.
export function claimWorkout(stats: Readings) {
  const { motionAgoMs: age, autoMs } = stats;
  if (session.active || !supportsDetection || !prefs.handsFree || age == null || !Number.isSafeInteger(age) ||
      age < 0 || autoMs == null || !Number.isSafeInteger(autoMs) || autoMs < 1000) return false;
  const started = Date.now() - age;
  if (!native.claimMovement?.(started)) return false;
  Object.assign(trend, newRun(prefs.maxBpm));
  Object.assign(session, { laps: [], active: true, on: true, auto: true, handsFree: true,
    mode: prefs.mode, started, measured: measured(stats), saved: autoMs, since: started });
  keepSession();
  return true;
}

function saveDetected(stats: Readings) {
  if (!stats.confirmedRest || !stats.miles || stats.miles <= 0 ||
      stats.peak_mph == null || stats.peak_grade == null || session.saved < 1000) return false;
  // A Peloton import may already have synced while the Tread was away.
  const overlap = history.list.some(w => w.at === session.started ||
    (w.more?.from === "peloton" && Math.abs(w.at - session.started) < 10 * 60_000));
  if (overlap) return false;
  const seconds = Math.floor(session.saved / 1000);
  const miles = Math.round(stats.miles * 1000) / 1000;
  const minutes = Math.max(1, Math.round(seconds / 60));
  const laps = session.laps.map((at,i) => at - (session.laps[i-1] ?? 0));
  const title = session.mode === "run" ? "Run" : "Walk";
  endSession({ minutes, miles: miles || stats.miles, more: {
    from: "hands-free", active_seconds: seconds, tread_miles: stats.miles,
    peak_mph: stats.peak_mph, peak_grade: stats.peak_grade, partial: Number(!!stats.partial),
    ...(laps.length ? { lap_count: laps.length, best_lap_seconds: Math.min(...laps) } : {})
  } });
  detection.saved = title + " saved";
  return true;
}

export function checkAuto(stats: Readings) {
  if (!session.auto || demo) return;
  if (Number.isSafeInteger(stats.autoMs) && stats.autoMs! > session.saved) {
    session.saved = stats.autoMs!;
    session.measured = measured(stats);
    localStorage.setItem("session", JSON.stringify(session));
  }
  if (session.on && stats.autoState === "expired") {
    const detected = session.handsFree;
    if (detected && saveDetected(stats)) return;
    pauseSession();
    if (detected) ui.finish = true;
  }
}
export function markLap() {
  const seconds = elapsed(new Date());
  if (!session.on || seconds <= (session.laps.at(-1) ?? 0)) return;
  session.laps.push(seconds);
  keepSession();
}
export function pauseSession() {
  trend.interrupted = true;
  if (session.auto) {
    session.on = !session.on;
    keepSession();
    checkAuto(readings());
    return;
  }
  if (session.on) session.saved += Date.now() - session.since;
  else session.since = Date.now();
  session.on = !session.on;
  keepSession();
}
export function reviewSession() {
  if (!demo && !session.auto) native.collectMetrics?.(session.started, false);
  if (session.auto && session.on) pauseSession();
  ui.finish = true;
}
export function useManualTimer() {
  if (!session.auto) return;
  if (session.on) pauseSession();
  // A last packet may have arrived while the button was being pressed.
  if (session.saved > 0) return;
  endSession();
  startSession();
}
export function endSession(done?: Omit<Workout, "at" | "mode">) {
  const extra = summary(trend);
  if (done && Object.keys(extra).length) done.more = { ...done.more, ...extra };
  Object.assign(trend, newRun(0));
  if (done) { history.list.push({ at: session.started || Date.now(), mode: session.mode, ...done }); keepHistory(); }
  Object.assign(session, idle);
  keepSession();
  ui.finish = false;
}

// ---- Finished workouts, oldest first, only on this tablet ----
export const history = $state({ list: demo ? sample() : stored<Workout[]>(keyFor("history"), []) });
export const keepHistory = () => { if (!demo) localStorage.setItem(keyFor("history"), JSON.stringify(history.list)); changed(); };
/** Deleted things are remembered by name, so the companion deletes them too. */
const note = (list: "removed" | "removedPeople", name: string) => { if (!demo) localStorage.setItem(list, JSON.stringify([...stored<string[]>(list, []), name])); };
export function removeWorkout(at: number) { note("removed", `${people.current}:${at}`); history.list = history.list.filter((w) => w.at !== at); keepHistory(); }

// ---- Changing who is using the tablet. Not during a workout, which belongs to whoever began it ----
export function switchTo(id: string) {
  people.choosing = false;
  if (id === people.current || session.active) return;
  detection.saved = "";
  people.current = id;
  keepPeople();
  Object.assign(prefs, load());
  void refreshWeather();
  clockStyle.hour24 = prefs.clock24;
  history.list = demo ? [] : stored<Workout[]>(keyFor("history"), []);
  native.heartPerson(keyFor(""));
}
export function addPerson(name: string, avatar?: string, photo?: string) {
  if (session.active) return;
  const person: Person = { id: `p${Date.now()}`, name, avatar, photo };
  // The town and the clock belong to the house, so a new person starts with them set.
  const { place, clock24, idleSeconds, dock } = $state.snapshot(prefs);
  people.list.push(person);
  if (!demo) localStorage.setItem(keyFor("dash", person.id), JSON.stringify({ place, clock24, idleSeconds, dock }));
  switchTo(person.id);
}
export function removePerson(id: string) {
  if (people.list.length < 2 || session.active) return;
  note("removedPeople", id);
  if (id === people.current) switchTo(people.list.find((p) => p.id !== id)!.id);
  people.list = people.list.filter((p) => p.id !== id);
  keepPeople();
  if (!demo) for (const what of ["dash", "history"]) localStorage.removeItem(keyFor(what, id));
}
native.heartPerson(keyFor(""));

/** Made-up workouts for screenshots. */
function sample(): Workout[] {
  const out: Workout[] = [];
  for (let back = 330; back >= 0; back--) {
    if (back > 5 && (back * 7) % 11 > 4 + (330 - back) / 110) continue;
    const run = back % 4 === 1;
    const d = new Date(); d.setHours(8, 0, 0, 0); d.setDate(d.getDate() - back);
    const minutes = (run ? 18 : 28) + ((back * 13) % 17);
    out.push({ at: d.getTime(), mode: run ? "run" : "walk", minutes, miles: Math.round(minutes * (run ? 0.95 : 0.52)) / 10, bpm: (run ? 143 : 104) + ((back * 5) % 9), peak: run ? 164 : 121 });
  }
  return out;
}

// ---- Weather, from Open-Meteo, only once a place has been chosen ----
import { forecast, forecastURL } from "./forecast";
export const weather = $state({
  temperature: null as number | null, condition: "", loading:false, failed:false,
  data: null as ReturnType<typeof forecast> | null
});
let request: AbortController | undefined;
let locationKey = "";
export async function refreshWeather() {
  request?.abort();
  const key = JSON.stringify(prefs.place);
  if (key !== locationKey) {
    locationKey = key;
    Object.assign(weather, {temperature:null, condition:"", loading:false, failed:false, data:null});
  }
  if (!prefs.place) {
    if (query.has("demo")) Object.assign(weather, {temperature:64, condition:"Partly cloudy"});
    return;
  }
  const { latitude, longitude } = prefs.place;
  const controller = request = new AbortController();
  const timeout = setTimeout(() => controller.abort(), 12000);
  weather.loading = true;
  weather.failed = false;
  try {
    const r = await fetch(forecastURL(latitude,longitude), { signal:controller.signal, cache:"no-store" });
    if (!r.ok) throw Error();
    const data = forecast(await r.json());
    if (request === controller) Object.assign(weather, {data, temperature:data.temperature, condition:data.condition});
  } catch {
    if (request === controller) weather.failed = true;
  } finally {
    clearTimeout(timeout);
    if (request === controller) weather.loading = false;
  }
}
export async function findPlaces(name: string) {
  const r = await fetch(`https://geocoding-api.open-meteo.com/v1/search?count=5&name=${encodeURIComponent(name)}`);
  return ((await r.json()).results ?? []) as { name: string; admin1?: string; country?: string; latitude: number; longitude: number }[];
}

void refreshWeather();
setInterval(refreshWeather, 15 * 60_000);
