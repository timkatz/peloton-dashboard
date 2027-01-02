// The chosen person's settings, edited here with the tablet's own screens. Those change `prefs`
// and call save(); this sends whatever is different to the server.
import { fits, SETTINGS, type SyncSetting } from "../../../shared/sync";
import { adopt, initial, prefs } from "../lib/store.svelte";
import type { All } from "./types";

let who = "";
let known: Record<string, string> = {};
let send: (list: SyncSetting[]) => Promise<boolean> = async () => false;
let soon: ReturnType<typeof setTimeout> | undefined;
let taking = false;

const different = () => (who ? SETTINGS.filter((k) => JSON.stringify(prefs[k]) !== known[k]) : []);

async function flush() {
  clearTimeout(soon);
  const person = who, keys = different(), before = { ...known };
  if (!keys.length) return;
  const list = keys.map((key): SyncSetting => ({ person, key, value: $state.snapshot(prefs[key]), at: Date.now() })).filter((s) => fits(s.key, s.value));
  for (const s of list) known[s.key] = JSON.stringify(s.value);
  // When it did not arrive they count as different again, and go with the next try.
  if (!(await send(list)) && person === who) { for (const s of list) known[s.key] = before[s.key]!; soon = setTimeout(flush, 5000); }
}

export function begin(sender: typeof send) {
  send = sender;
  window.addEventListener("dash-changed", () => { if (taking) return; clearTimeout(soon); soon = setTimeout(flush, 250); });
}

/** Shows this person's settings as the server has them, but never over a change not sent yet. */
export function show(all: All, person: { id: string; goal: number; streak: "days" | "weeks" }) {
  if (person.id !== who) { void flush(); who = person.id; known = {}; }
  else if (different().length) return;
  const next = structuredClone(initial) as Record<string, unknown>;
  for (const s of all.settings) if (s.person === person.id) next[s.key] = s.value;
  taking = true;
  adopt({ ...Object.fromEntries(SETTINGS.map((k) => [k, next[k]])), goal: person.goal, streak: person.streak });
  for (const k of SETTINGS) known[k] = JSON.stringify(prefs[k]);
  taking = false;
}
