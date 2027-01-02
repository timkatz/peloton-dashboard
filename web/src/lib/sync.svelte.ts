// Keeps this tablet and the companion server the same. Works without one, and catches up later.
import { empty, fits, SETTINGS, workoutKey, type Shared, type SyncPerson, type SyncSetting } from "../../../shared/sync";
import type { Workout } from "./activity";
import { installed, native } from "./native";
import { demo, keepPeople, keyFor, people } from "./people.svelte";
import { adopt, history, initial, prefs, save, stored } from "./store.svelte";

const link = stored<{ url: string; key: string } | null>("companion", null);
export const companion = $state({ url: link?.url ?? "", key: demo ? "" : (link?.key ?? ""), last: 0, trouble: "" });
const put = (key: string, value: unknown) => localStorage.setItem(key, JSON.stringify(value));

let next = 1;
const waiting = new Map<number, (r: { status: number; text: string }) => void>();
window.dashReply = (id, status, text) => { waiting.get(id)?.({ status, text }); waiting.delete(id); };
const post = (url: string, key: string, body: unknown) => new Promise<{ status: number; text: string }>((done) => {
  const id = next++;
  waiting.set(id, done);
  native.post(id, url, key, JSON.stringify(body));
});

export async function keyboardPost(action: "request" | "poll" | "end", message: object) {
  if (!companion.key || !companion.url || demo) throw new Error("Not paired");
  const { status, text } = await post(companion.url + "/keyboard/" + action, companion.key, message);
  if (status !== 200) throw new Error("Expired request");
  return JSON.parse(text) as { id?: string; letter?: import("../../../shared/keyboard").Letter };
}

export async function dashboardView(action: "join" | "frame" | "end", message: object) {
  if (!companion.key || !companion.url || demo) throw new Error("Not paired");
  const { status, text } = await post(companion.url + "/view/" + action, companion.key, message);
  if (status !== 200) throw new Error("View ended");
  return JSON.parse(text) as { writer?: string; publicKey?: string };
}

// What each person looked like when last in step, to notice a change and when it happened.
type Seen = Record<string, { sig: string; at: number }>;
const sigOf = (p: Omit<SyncPerson, "at">) => JSON.stringify([p.name, p.avatar ?? "", p.photo ?? "", p.goal, p.streak]);
/** The same, as written before photos. Without this, updating the app looks like everyone changed, and wipes newer photos. */
const sigBeforePhotos = (p: Omit<SyncPerson, "at">) => JSON.stringify([p.name, p.avatar ?? "", p.goal, p.streak]);
function person(p: { id: string; name: string; avatar?: string; photo?: string }): Omit<SyncPerson, "at"> {
  const own = p.id === people.current ? prefs : stored<Partial<typeof prefs>>(keyFor("dash", p.id), {});
  return { id: p.id, name: p.name, avatar: p.avatar, photo: p.photo, goal: own.goal ?? 150, streak: own.streak ?? "days" };
}
const workoutsOf = (id: string) => (id === people.current ? $state.snapshot(history.list) : stored<Workout[]>(keyFor("history", id), []));

/** One person's settings as they are here now. */
const chosen = (id: string): Record<string, unknown> => (id === people.current ? $state.snapshot(prefs) : { ...initial, ...stored<object>(keyFor("dash", id), {}) });
const noted = (s: { person: string; key: string }) => `${s.person}:${s.key}`;
function settings(): SyncSetting[] {
  const seen = stored<Seen>("seen-settings", {}), out: SyncSetting[] = [];
  const add = (person: string, key: SyncSetting["key"], value: unknown, untouched: boolean) => {
    if (!fits(key, value)) return;
    const id = noted({ person, key }), sig = JSON.stringify(value), had = seen[id];
    // A setting nobody has touched never wins over one somebody chose elsewhere.
    if (!had || had.sig !== sig) seen[id] = { sig, at: !had && untouched ? 0 : Date.now() };
    out.push({ person, key, value, at: seen[id]!.at });
  };
  for (const p of people.list) {
    const now = chosen(p.id);
    for (const key of SETTINGS) add(p.id, key, now[key], JSON.stringify(now[key]) === JSON.stringify(initial[key]));
  }
  add("*", "apps", installed().map(({ id, name }) => ({ id, name })), false);
  put("seen-settings", seen);
  return out;
}

function mine(): Shared {
  const seen = stored<Seen>("seen", {});
  const out = empty();
  for (const p of people.list) {
    const now = person(p), sig = sigOf(now), had = seen[p.id];
    // A photo saved elsewhere may carry the time we already know, from when we could not read photos: ask for it again.
    if (had && !now.photo && had.sig === sigBeforePhotos(now)) { seen[p.id] = { sig, at: had.at - 1 }; }
    // Someone still called "Me" was never set up, so whatever the companion knows is better.
    else if (!had || had.sig !== sig) seen[p.id] = { sig, at: !had && p.name === "Me" ? 0 : Date.now() };
    out.people.push({ ...now, at: seen[p.id]!.at });
    out.workouts.push(...workoutsOf(p.id).map((w) => ({ ...w, person: p.id })));
  }
  put("seen", seen);
  out.settings = settings();
  out.removed = stored<string[]>("removed", []);
  out.removedPeople = stored<string[]>("removedPeople", []);
  return out;
}

function take(sent: Shared, got: Shared) {
  const seen = stored<Seen>("seen", {});
  const sentPerson = new Map(sent.people.map((p) => [p.id, p])), sentWorkouts = new Set(sent.workouts.map(workoutKey));
  const goneHere = new Set(stored<string[]>("removedPeople", []));
  for (const p of got.people) {
    if (goneHere.has(p.id)) continue;
    const before = sentPerson.get(p.id);
    let here = people.list.find((x) => x.id === p.id);
    if (here && before && p.at <= before.at) continue;
    if (here && before && sigOf(person(here)) !== sigOf(before)) continue; // changed here while asking; send it next time
    if (!here) {
      people.list.push({ id: p.id, name: p.name });
      here = people.list.at(-1)!;
      const { place, clock24, idleSeconds, dock } = $state.snapshot(prefs);
      if (!localStorage.getItem(keyFor("dash", p.id))) put(keyFor("dash", p.id), { place, clock24, idleSeconds, dock });
    }
    here.name = p.name;
    here.avatar = p.avatar;
    here.photo = p.photo;
    if (p.id === people.current) { prefs.goal = p.goal; prefs.streak = p.streak; save(); }
    else put(keyFor("dash", p.id), { ...stored(keyFor("dash", p.id), {}), goal: p.goal, streak: p.streak });
    seen[p.id] = { sig: sigOf(p), at: p.at };
  }
  // Never the person using it now: that waits until they switch.
  people.list = people.list.filter((p) => p.id === people.current || !got.removedPeople.includes(p.id));
  put("seen", seen);
  keepPeople();
  const marks = stored<Seen>("seen-settings", {}), sentSettings = new Map(sent.settings.map((s) => [noted(s), s]));
  for (const p of people.list) {
    const now = chosen(p.id), part: Record<string, unknown> = {};
    for (const s of got.settings ?? []) {
      const before = sentSettings.get(noted(s));
      if (s.person !== p.id || s.key === "apps" || !fits(s.key, s.value) || (before && s.at <= before.at)) continue;
      if (before && JSON.stringify(now[s.key]) !== JSON.stringify(before.value)) continue; // changed here while asking; send it next time
      part[s.key] = s.value;
      marks[noted(s)] = { sig: JSON.stringify(s.value), at: s.at };
    }
    if (!Object.keys(part).length) continue;
    if (p.id === people.current) adopt(part);
    else put(keyFor("dash", p.id), { ...stored(keyFor("dash", p.id), {}), ...part });
  }
  put("seen-settings", marks);
  const goneNow = new Set(stored<string[]>("removed", []));
  for (const p of people.list) {
    const fresh = workoutsOf(p.id).filter((w) => !sentWorkouts.has(workoutKey({ person: p.id, at: w.at })));
    const known = got.workouts.filter((w) => w.person === p.id && !goneNow.has(workoutKey(w))).map(({ person: _, ...w }) => w);
    const all = [...known, ...fresh].sort((a, b) => a.at - b.at);
    if (p.id === people.current) history.list = all;
    put(keyFor("history", p.id), all);
  }
}

let busy = false;
let rev = "";
export async function sync() {
  if (!companion.key || busy || demo) return;
  busy = true;
  try {
    const sent = mine();
    const { status, text } = await post(`${companion.url}/sync`, companion.key, sent);
    if (status === 200) { const got = JSON.parse(text); take(sent, got); rev = got.rev ?? ""; companion.last = Date.now(); companion.trouble = ""; }
    else companion.trouble = status === 401 ? "Disconnected by the companion. Connect again." : "Can't reach it. Nothing is lost; this tablet will keep trying.";
  } catch { companion.trouble = "The answer made no sense. Is the address right?"; }
  // Taking the answer in also counts as a change, so that one is ignored.
  clearTimeout(soon);
  busy = false;
}
export async function connect(address: string, code: string): Promise<string | null> {
  let url = (/^https?:\/\//.test(address.trim()) ? "" : "http://") + address.trim().replace(/\/+$/, "");
  if (/^http:\/\/[^/:]+$/.test(url)) url += ":8795";
  const { status, text } = await post(`${url}/pair`, "", { code: code.trim(), name: "Peloton tablet" });
  if (status === 403) return "That code didn't work. Make a new one.";
  if (status !== 200) return `Nothing answered at ${url.replace("http://", "")}. Check every number.`;
  try { companion.key = JSON.parse(text).key; } catch { return "That isn't the companion."; }
  companion.url = url;
  put("companion", { url, key: companion.key });
  await sync();
  return null;
}
export function disconnect() { companion.key = ""; companion.last = 0; companion.trouble = ""; localStorage.removeItem("companion"); }

let soon: ReturnType<typeof setTimeout> | undefined;
window.addEventListener("dash-changed", () => { if (busy) return; clearTimeout(soon); soon = setTimeout(sync, 2000); });
setInterval(sync, 5 * 60_000);
// Asks only "anything new?", so a change made on the phone shows here within seconds.
setInterval(async () => {
  if (!companion.key || busy || demo) return;
  const { status, text } = await post(`${companion.url}/rev`, companion.key, {});
  if (status === 200 && JSON.parse(text).rev !== rev) void sync();
}, 10_000);
void sync();

export async function musicPost(message: object) {
  if (!companion.key || !companion.url || demo) throw Error();
  const { status, text } = await post(companion.url + "/music", companion.key, message);
  if (status !== 200) throw Error();
  return JSON.parse(text);
}
