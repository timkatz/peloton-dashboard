// #17. A read-only snapshot from the connector. No credentials or HTTP import endpoint.
import { readFileSync, statSync } from "node:fs";
import { empty, parse, type SyncWorkout } from "../shared/sync";
import { withoutDoubles } from "../shared/peloton";
import type { open } from "./db";

const digest = /^[0-9a-f]{64}$/;
const minute = (ms: number) => Math.floor(ms / 60000);
const extras = ["output_kj", "calories", "mph", "incline", "peak_grade", "watts", "cadence", "resistance"];
const numeric = ["miles", "bpm", "peak", ...extras];

export function importSnapshot(db: ReturnType<typeof open>, person: string, account: string, raw: unknown, now: number) {
  const feed = raw as Record<string, unknown>;
  if (!digest.test(account) || feed.account !== account || !Array.isArray(feed.workouts) || feed.workouts.length > 250 ||
      typeof feed.updated !== "number" || !Number.isSafeInteger(feed.updated) || feed.updated * 1000 > now + 60000 ||
      now - feed.updated * 1000 > 7 * 86400000) throw Error("Invalid Peloton snapshot");
  const existing = db.all();
  if (!existing.people.some(p => p.id === person)) throw Error("Unknown profile");
  const mine = existing.workouts.filter(w => w.person === person);
  const taken = new Set(mine.map(w => minute(w.at)));
  for (const id of existing.removed) {
    if (id.startsWith(person + ":")) taken.add(minute(Number(id.slice(person.length + 1))));
  }
  const keys = new Set<string>();
  const additions: SyncWorkout[] = [];
  for (const row of feed.workouts) {
    if (typeof row.key !== "string" || !digest.test(row.key) || !Number.isFinite(row.start) ||
        !Number.isFinite(row.created) || !Number.isFinite(row.seconds) || row.seconds <= 0 || row.seconds > 86400 ||
        row.start < feed.updated - 7 * 86400 || row.start + row.seconds > feed.updated ||
        !["title", "kind", "coach"].every(k => typeof row[k] === "string" && row[k].length <= 200) ||
        !numeric.every(k => row[k] === undefined || (Number.isFinite(row[k]) && row[k] >= 0))) {
      throw Error("Invalid Peloton workout");
    }
    // Peloton CSV timestamps have minute precision. The API also has seconds
    // and can distinguish the time the record was created from the actual start.
    const start = minute(row.start * 1000), created = minute(row.created * 1000);
    if (keys.has(row.key) || taken.has(start) || taken.has(created)) continue;
    keys.add(row.key);
    taken.add(start);
    taken.add(created);
    const more: Record<string, string | number> = { from: "peloton" };
    for (const k of ["title", "kind", "coach", ...extras]) {
      if (row[k] !== undefined && row[k] !== "") more[k] = row[k];
    }
    const discipline = row.kind.toLowerCase();
    const mode = discipline.includes("walk") ? "walk" : discipline.includes("run") ? "run" : "workout";
    additions.push({ person, at: start * 60000, minutes: Math.max(1, Math.round(row.seconds / 60)), mode,
      miles: row.miles, bpm: row.bpm, peak: row.peak, more });
  }
  const workouts = withoutDoubles(additions, mine).map(w => ({ ...w, person }));
  if (workouts.length) db.add(parse({ ...empty(), workouts }));
  return feed.updated * 1000;
}

export function pelotonFeed(db: ReturnType<typeof open>, file?: string, person?: string, account?: string) {
  let last: number | null = null, trouble = false;
  function check() {
    if (!file) return;
    try {
      const info = statSync(file);
      if (!person || !account || !info.isFile() || info.size > 1024 * 1024) throw Error("Invalid configuration");
      const snapshot = JSON.parse(readFileSync(file, "utf8"));
      last = importSnapshot(db, person, account, snapshot, Date.now());
      trouble = snapshot.incomplete === true || Date.now() - last > 3600000;
    } catch {
      // Neither file contents nor provider errors belong in logs.
      trouble = true;
    }
  }
  return { check, status: () => file ? { person, last, trouble } : undefined };
}
