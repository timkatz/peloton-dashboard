// How tablets and the companion server agree on people and workouts. Pure functions, used by both.
export interface SyncPerson { id: string; name: string; avatar?: string; goal: number; streak: "days" | "weeks"; /** When it was last changed. The newest wins. */ at: number }
export interface SyncWorkout { person: string; at: number; mode: "walk" | "run" | "workout"; minutes: number; miles?: number; bpm?: number; peak?: number; /** Anything else known about it, such as a class title. */ more?: Record<string, string | number> }
export interface Shared {
  people: SyncPerson[];
  workouts: SyncWorkout[];
  /** Deleted things stay named here, so a tablet that was off does not bring them back. */
  removedPeople: string[];
  removed: string[];
}
export const empty = (): Shared => ({ people: [], workouts: [], removedPeople: [], removed: [] });
export const workoutKey = (w: { person: string; at: number }) => `${w.person}:${w.at}`;

/** Both sides together. Order does not matter, and doing it twice changes nothing. */
export function merge(a: Shared, b: Shared): Shared {
  const removedPeople = [...new Set([...a.removedPeople, ...b.removedPeople])];
  const removed = [...new Set([...a.removed, ...b.removed])];
  const goneP = new Set(removedPeople), goneW = new Set(removed);
  const people = new Map<string, SyncPerson>();
  for (const p of [...a.people, ...b.people]) {
    const have = people.get(p.id);
    if (!goneP.has(p.id) && (!have || p.at > have.at)) people.set(p.id, p);
  }
  const workouts = new Map<string, SyncWorkout>();
  for (const w of [...a.workouts, ...b.workouts]) if (!goneP.has(w.person) && !goneW.has(workoutKey(w)) && !workouts.has(workoutKey(w))) workouts.set(workoutKey(w), w);
  return { people: [...people.values()], workouts: [...workouts.values()].sort((x, y) => x.at - y.at), removedPeople, removed };
}

const text = (v: unknown, max: number): v is string => typeof v === "string" && v.length > 0 && v.length <= max;
const within = (v: unknown, low: number, high: number): v is number => typeof v === "number" && Number.isFinite(v) && v >= low && v <= high;
const maybe = (v: unknown, high: number) => (within(v, 0, high) ? v : undefined);
const list = (v: unknown, max: number): unknown[] => { if (!Array.isArray(v) || v.length > max) throw new Error("bad list"); return v; };

function extras(v: unknown): SyncWorkout["more"] {
  if (!v || typeof v !== "object" || Array.isArray(v)) return undefined;
  const good = Object.entries(v).filter(([k, x]) => /^[a-z_]{1,30}$/.test(k) && (text(x, 200) || (typeof x === "number" && Number.isFinite(x)))).slice(0, 30);
  return good.length ? Object.fromEntries(good) as SyncWorkout["more"] : undefined;
}

/** Checks what came over the network. Throws when it is not what it should be. */
export function parse(value: unknown): Shared {
  const v = value as Record<string, unknown>;
  if (!v || typeof v !== "object") throw new Error("not an object");
  const ids = (x: unknown) => list(x, 100_000).map((i) => { if (!text(i, 80)) throw new Error("bad id"); return i; });
  return {
    people: list(v.people, 100).map((x) => {
      const p = x as SyncPerson;
      if (!text(p?.id, 40) || !text(p.name, 40) || !within(p.goal, 1, 10_000) || !within(p.at, 0, 1e14)) throw new Error("bad person");
      return { id: p.id, name: p.name, avatar: text(p.avatar, 40) ? p.avatar : undefined, goal: p.goal, streak: p.streak === "weeks" ? "weeks" : "days", at: p.at };
    }),
    workouts: list(v.workouts, 100_000).map((x) => {
      const w = x as SyncWorkout;
      if (!text(w?.person, 40) || !within(w.at, 0, 1e14) || !within(w.minutes, 0, 10_000)) throw new Error("bad workout");
      return { person: w.person, at: w.at, mode: w.mode === "walk" || w.mode === "run" ? w.mode : "workout", minutes: w.minutes, miles: maybe(w.miles, 1000), bpm: maybe(w.bpm, 300), peak: maybe(w.peak, 300), more: extras(w.more) };
    }),
    removedPeople: ids(v.removedPeople),
    removed: ids(v.removed),
  };
}
