// Keeps this tablet and the companion server the same. Works without one, and catches up later.
import { empty, workoutKey, type Shared, type SyncPerson } from "../../../shared/sync";
import type { Workout } from "./activity";
import { native } from "./native";
import { demo, keepPeople, keyFor, people } from "./people.svelte";
import { history, prefs, save, session, stored } from "./store.svelte";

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

// What each person looked like when last in step, to notice a change and when it happened.
type Seen = Record<string, { sig: string; at: number }>;
const sigOf = (p: Omit<SyncPerson, "at">) => JSON.stringify([p.name, p.avatar ?? "", p.goal, p.streak]);
function person(p: { id: string; name: string; avatar?: string }): Omit<SyncPerson, "at"> {
  const own = p.id === people.current ? prefs : stored<Partial<typeof prefs>>(keyFor("dash", p.id), {});
  return { id: p.id, name: p.name, avatar: p.avatar, goal: own.goal ?? 150, streak: own.streak ?? "days" };
}
const workoutsOf = (id: string) => (id === people.current ? $state.snapshot(history.list) : stored<Workout[]>(keyFor("history", id), []));

function mine(): Shared {
  const seen = stored<Seen>("seen", {});
  const out = empty();
  for (const p of people.list) {
    const now = person(p), sig = sigOf(now), had = seen[p.id];
    // Someone still called "Me" was never set up, so whatever the companion knows is better.
    if (!had || had.sig !== sig) seen[p.id] = { sig, at: !had && p.name === "Me" ? 0 : Date.now() };
    out.people.push({ ...now, at: seen[p.id]!.at });
    out.workouts.push(...workoutsOf(p.id).map((w) => ({ ...w, person: p.id })));
  }
  put("seen", seen);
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
    if (p.id === people.current) { prefs.goal = p.goal; prefs.streak = p.streak; save(); }
    else put(keyFor("dash", p.id), { ...stored(keyFor("dash", p.id), {}), goal: p.goal, streak: p.streak });
    seen[p.id] = { sig: sigOf(p), at: p.at };
  }
  // Never the person using it now: that waits until they switch.
  people.list = people.list.filter((p) => p.id === people.current || !got.removedPeople.includes(p.id));
  put("seen", seen);
  keepPeople();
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
export async function sync() {
  if (!companion.key || busy || demo) return;
  busy = true;
  try {
    const sent = mine();
    const { status, text } = await post(`${companion.url}/sync`, companion.key, sent);
    if (status === 200) { take(sent, JSON.parse(text)); companion.last = Date.now(); companion.trouble = ""; }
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
setInterval(() => { if (!session.active) void sync(); }, 5 * 60_000);
void sync();
