// Everything the user can change, kept on the tablet.
import { clockStyle } from "./format";
import { patternById, tintById } from "./wallpapers";

export const WIDGETS = [
  { id: "start", name: "Start workout" },
  { id: "heart", name: "Heart rate" },
  { id: "timer", name: "Timer" },
  { id: "weather", name: "Weather" },
  { id: "analog", name: "Clock" },
  { id: "date", name: "Date" },
] as const;
export type WidgetId = (typeof WIDGETS)[number]["id"];

const initial = {
  tint: "forest",
  pattern: "folds",
  glass: "standard",
  clock24: false,
  widgets: ["start", "heart", "timer", "weather"] as WidgetId[],
  dock: ["com.peloton.activity", "site:audible", "site:spotify", "site:youtube", "com.netflix.mediaclient", "site:plex", "org.mozilla.firefox"],
  group: 0,
  idleSeconds: 300,
  face: "landscape",
  faces: {} as Record<string, { tint?: string; font?: string; options: Record<string, string> }>,
  place: null as null | { name: string; latitude: number; longitude: number },
  last: null as null | { id: string; title: string },
};

function load(): typeof initial {
  try { return { ...initial, ...JSON.parse(localStorage.getItem("dash") ?? "{}") }; } catch { return initial; }
}
export const prefs = $state(load());
export function save() {
  clockStyle.hour24 = prefs.clock24;
  localStorage.setItem("dash", JSON.stringify(prefs));
}
clockStyle.hour24 = prefs.clock24;

export const look = () => ({ tint: tintById(prefs.tint), pattern: patternById(prefs.pattern) });

export type Page = "look" | "widgets" | "dock" | "standby" | "sound" | "heart" | "weather" | "about";
// The address can open the page in a given state, for checking a layout or taking its picture:
// ?settings=look, ?apps, ?standby=flip, ?demo (sample weather).
const query = new URLSearchParams(location.search);
if (query.get("standby")) prefs.face = query.get("standby")!;
export const ui = $state({ settings: query.get("settings") as Page | null, apps: query.has("apps"), standby: query.has("standby"), away: false });

// ---- Timer ----
export const timer = $state({ on: false, saved: 0, since: 0 });
export const elapsed = (now: Date) => Math.max(0, Math.floor((timer.saved + (timer.on ? now.getTime() - timer.since : 0)) / 1000));
export function toggleTimer() {
  if (timer.on) { timer.saved += Date.now() - timer.since; timer.on = false; }
  else { timer.since = Date.now(); timer.on = true; }
}
export function resetTimer() { timer.on = false; timer.saved = 0; }

// ---- Weather, from Open-Meteo, only once a place has been chosen ----
export const weather = $state({ temperature: null as number | null, condition: "" });
const WORDS: [number, string][] = [[0, "Clear"], [2, "Partly cloudy"], [3, "Cloudy"], [48, "Fog"], [57, "Drizzle"], [67, "Rain"], [77, "Snow"], [82, "Showers"], [86, "Snow showers"], [99, "Storms"]];
export async function refreshWeather() {
  if (!prefs.place) return;
  const { latitude, longitude } = prefs.place;
  try {
    const r = await fetch(`https://api.open-meteo.com/v1/forecast?latitude=${latitude}&longitude=${longitude}&current=temperature_2m,weather_code&temperature_unit=fahrenheit`);
    const c = (await r.json()).current;
    weather.temperature = Math.round(c.temperature_2m);
    weather.condition = WORDS.find(([code]) => c.weather_code <= code)?.[1] ?? "";
  } catch { /* keep the last reading */ }
}
export async function findPlaces(name: string) {
  const r = await fetch(`https://geocoding-api.open-meteo.com/v1/search?count=5&name=${encodeURIComponent(name)}`);
  return ((await r.json()).results ?? []) as { name: string; admin1?: string; country?: string; latitude: number; longitude: number }[];
}
if (query.has("demo")) { weather.temperature = 64; weather.condition = "Partly cloudy"; }
void refreshWeather();
setInterval(refreshWeather, 15 * 60_000);
