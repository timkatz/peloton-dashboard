// How tablets and the companion server agree on people and workouts. Pure functions, used by both.
export interface SyncPerson { id: string; name: string; avatar?: string; /** A chosen photo, as a small data: URL. */ photo?: string; goal: number; streak: "days" | "weeks"; /** When it was last changed. The newest wins. */ at: number }
export interface SyncWorkout { person: string; at: number; mode: "walk" | "run" | "workout"; minutes: number; miles?: number; bpm?: number; peak?: number; /** Anything else known about it, such as a class title. */ more?: Record<string, string | number> }
/** One thing a person chose. Each is kept apart, so two devices changing different things never clash. */
export interface SyncSetting { person: string; key: SettingKey; value: unknown; at: number }
export const SETTINGS = ["tint", "pattern", "glass", "clock24", "handsFree", "maxBpm", "widgets", "dock", "idleSeconds", "face", "faces", "place"] as const;
/** "apps" belongs to nobody (person "*"): what is installed on the tablet, so the dock can be arranged from elsewhere. */
export type SettingKey = (typeof SETTINGS)[number] | "apps";
export interface Shared {
  people: SyncPerson[];
  workouts: SyncWorkout[];
  /** Deleted things stay named here, so a tablet that was off does not bring them back. */
  removedPeople: string[];
  removed: string[];
  settings: SyncSetting[];
}
export const empty = (): Shared => ({ people: [], workouts: [], removedPeople: [], removed: [], settings: [] });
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
  const settings = new Map<string, SyncSetting>();
  for (const s of [...a.settings, ...b.settings]) {
    const id = `${s.person}:${s.key}`, have = settings.get(id);
    if (!goneP.has(s.person) && (!have || s.at > have.at)) settings.set(id, s);
  }
  return { settings: [...settings.values()], people: [...people.values()], workouts: [...workouts.values()].sort((x, y) => x.at - y.at), removedPeople, removed };
}

const text = (v: unknown, max: number): v is string => typeof v === "string" && v.length > 0 && v.length <= max;
const within = (v: unknown, low: number, high: number): v is number => typeof v === "number" && Number.isFinite(v) && v >= low && v <= high;
const maybe = (v: unknown, high: number) => (within(v, 0, high) ? v : undefined);
/** A profile photo: a small JPEG or PNG kept inline. Anything bigger or odd is dropped. */
const photoData = (v: unknown) => (typeof v === "string" && /^data:image\/(jpeg|png);base64,/.test(v) && v.length <= 500_000 ? v : undefined);
const list = (v: unknown, max: number): unknown[] => { if (!Array.isArray(v) || v.length > max) throw new Error("bad list"); return v; };

function extras(v: unknown): SyncWorkout["more"] {
  if (!v || typeof v !== "object" || Array.isArray(v)) return undefined;
  const good = Object.entries(v).filter(([k, x]) => /^[a-z_]{1,30}$/.test(k) && (text(x, 200) || (typeof x === "number" && Number.isFinite(x)))).slice(0, 30);
  return good.length ? Object.fromEntries(good) as SyncWorkout["more"] : undefined;
}

const flag = (v: unknown) => typeof v === "boolean";
const words = (v: unknown) => Array.isArray(v) && v.length <= 60 && v.every((x) => text(x, 120)) && new Set(v).size === v.length;
const plain = (v: unknown): v is Record<string, unknown> => !!v && typeof v === "object" && !Array.isArray(v);
/** Whether a value has the shape its setting needs. A wrong one could keep a tablet from starting. */
const FITS: Record<SettingKey, (v: unknown) => boolean> = {
  tint: (v) => text(v, 30), pattern: (v) => text(v, 30), glass: (v) => ["clear", "standard", "frosted", "dark"].includes(v as string), face: (v) => text(v, 30),
  clock24: flag, handsFree: flag, maxBpm: v => Number.isInteger(v) && within(v, 0, 300), widgets: words, dock: words, idleSeconds: (v) => within(v, 0, 86_400),
  place: (v) => v === null || (plain(v) && text(v.name, 120) && within(v.latitude, -90, 90) && within(v.longitude, -180, 180)),
  faces: (v) => plain(v) && Object.keys(v).length <= 60 && Object.values(v).every((f) => plain(f) && (f.tint === undefined || text(f.tint, 30)) && (f.font === undefined || text(f.font, 30)) && plain(f.options) && Object.values(f.options).every((o) => text(o, 60))),
  apps: (v) => Array.isArray(v) && v.length <= 300 && v.every((a) => plain(a) && text(a.id, 120) && text(a.name, 120)),
};
export const fits = (key: string, value: unknown) => Object.hasOwn(FITS, key) && FITS[key as SettingKey](value);

/** Checks what came over the network. Throws when it is not what it should be. */
export function parse(value: unknown): Shared {
  const v = value as Record<string, unknown>;
  if (!v || typeof v !== "object") throw new Error("not an object");
  const ids = (x: unknown) => list(x, 100_000).map((i) => { if (!text(i, 80)) throw new Error("bad id"); return i; });
  return {
    people: list(v.people, 100).map((x) => {
      const p = x as SyncPerson;
      if (!text(p?.id, 40) || !text(p.name, 40) || !within(p.goal, 1, 10_000) || !within(p.at, 0, 1e14)) throw new Error("bad person");
      return { id: p.id, name: p.name, avatar: text(p.avatar, 40) ? p.avatar : undefined, photo: photoData(p.photo), goal: p.goal, streak: p.streak === "weeks" ? "weeks" : "days", at: p.at };
    }),
    workouts: list(v.workouts, 100_000).map((x) => {
      const w = x as SyncWorkout;
      if (!text(w?.person, 40) || !within(w.at, 0, 1e14) || !within(w.minutes, 0, 10_000)) throw new Error("bad workout");
      return { person: w.person, at: w.at, mode: w.mode === "walk" || w.mode === "run" ? w.mode : "workout", minutes: w.minutes, miles: maybe(w.miles, 1000), bpm: maybe(w.bpm, 300), peak: maybe(w.peak, 300), more: extras(w.more) };
    }),
    removedPeople: ids(v.removedPeople),
    removed: ids(v.removed),
    // Older tablets send none. One this version does not know is left out.
    settings: list(v.settings ?? [], 5000).flatMap((x) => {
      const s = x as SyncSetting;
      if (!text(s?.person, 40) || !within(s.at, 0, 1e14)) throw new Error("bad setting");
      return fits(s.key, s.value) ? [{ person: s.person, key: s.key, value: s.value, at: s.at }] : [];
    }),
  };
}
