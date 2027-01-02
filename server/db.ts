// The companion's database: one SQLite file, with a dated copy made every day.
import { Database } from "bun:sqlite";
import { existsSync, mkdirSync, readdirSync, renameSync, rmSync } from "node:fs";
import { join } from "node:path";
import type { Shared, SyncPerson, SyncSetting, SyncWorkout } from "../shared/sync";

export interface Tablet { id: string; name: string; seen: number }

export function open(file: string) {
  const db = new Database(file, { create: true, strict: true });
  // FULL: a workout that was answered "saved" survives a power cut.
  db.exec("PRAGMA journal_mode = WAL; PRAGMA synchronous = FULL; PRAGMA busy_timeout = 5000;");
  const version = (db.query("PRAGMA user_version").get() as { user_version: number }).user_version;
  if (version > 4) throw new Error(`${file} was made by a newer version of this server`);
  if (version < 1) db.transaction(() => db.exec(`
    CREATE TABLE people (id TEXT PRIMARY KEY, name TEXT NOT NULL, avatar TEXT, goal REAL NOT NULL, streak TEXT NOT NULL, at INTEGER NOT NULL) STRICT;
    CREATE TABLE workouts (person TEXT NOT NULL, at INTEGER NOT NULL, mode TEXT NOT NULL, minutes REAL NOT NULL, miles REAL, bpm REAL, peak REAL, PRIMARY KEY (person, at)) STRICT;
    CREATE TABLE removed (id TEXT PRIMARY KEY) STRICT;
    CREATE TABLE removed_people (id TEXT PRIMARY KEY) STRICT;
    CREATE TABLE tablets (id TEXT PRIMARY KEY, name TEXT NOT NULL, hash TEXT NOT NULL UNIQUE, seen INTEGER NOT NULL) STRICT;
    PRAGMA user_version = 1;`))();
  if (version < 2) db.transaction(() => db.exec("ALTER TABLE workouts ADD COLUMN more TEXT; PRAGMA user_version = 2;"))();
  if (version < 3) db.transaction(() => db.exec("CREATE TABLE settings (person TEXT NOT NULL, key TEXT NOT NULL, value TEXT NOT NULL, at INTEGER NOT NULL, PRIMARY KEY (person, key)) STRICT; PRAGMA user_version = 3;"))();
  if (version < 4) db.transaction(() => db.exec("ALTER TABLE people ADD COLUMN photo TEXT; PRAGMA user_version = 4;"))();

  const q = {
    goneWorkout: db.query("INSERT OR IGNORE INTO removed VALUES (?)"),
    gonePerson: db.query("INSERT OR IGNORE INTO removed_people VALUES (?)"),
    // The newest version of a person wins.
    person: db.query(`INSERT INTO people SELECT $id, $name, $avatar, $goal, $streak, $at, $photo WHERE $id NOT IN (SELECT id FROM removed_people)
      ON CONFLICT (id) DO UPDATE SET name = excluded.name, avatar = excluded.avatar, photo = excluded.photo, goal = excluded.goal, streak = excluded.streak, at = excluded.at WHERE excluded.at > people.at`),
    setting: db.query(`INSERT INTO settings SELECT $person, $key, $value, $at WHERE $person NOT IN (SELECT id FROM removed_people)
      ON CONFLICT (person, key) DO UPDATE SET value = excluded.value, at = excluded.at WHERE excluded.at > settings.at`),
    workout: db.query(`INSERT OR IGNORE INTO workouts SELECT $person, $at, $mode, $minutes, $miles, $bpm, $peak, $more
      WHERE $person NOT IN (SELECT id FROM removed_people) AND $person || ':' || $at NOT IN (SELECT id FROM removed)`),
  };
  const dropNulls = <T extends object>(row: T) => Object.fromEntries(Object.entries(row).filter(([, v]) => v !== null)) as T;
  const ids = (table: string) => (db.query(`SELECT id FROM ${table} ORDER BY rowid`).all() as { id: string }[]).map((r) => r.id);

  // Changes whenever what is saved changes, so others can ask cheaply whether there is news.
  const born = Date.now().toString(36);
  let count = 0;
  const changes = () => (db.query("SELECT total_changes() AS n").get() as { n: number }).n;

  return {
    hasPerson: (id:string) => !!db.query("SELECT 1 FROM people WHERE id=?").get(id),
    rev: () => `${born}-${count}`,
    all: db.transaction((): Shared => ({
      people: (db.query("SELECT * FROM people ORDER BY rowid").all() as SyncPerson[]).map(dropNulls),
      workouts: (db.query("SELECT * FROM workouts ORDER BY at").all() as (Omit<SyncWorkout, "more"> & { more: string | null })[]).map(({ more, ...w }) => ({ ...dropNulls(w), ...(more ? { more: JSON.parse(more) } : {}) })),
      removedPeople: ids("removed_people"),
      removed: ids("removed"),
      settings: (db.query("SELECT * FROM settings ORDER BY rowid").all() as (Omit<SyncSetting, "value"> & { value: string })[]).map((s) => ({ ...s, value: JSON.parse(s.value) })),
    })),
    /** The same rules as merge() in shared/sync.ts. All of it is saved, or none of it. */
    add: db.transaction((s: Shared) => {
      const before = changes();
      // A device whose clock is ahead must not win for ever.
      const by = (at: number) => Math.min(Math.round(at), Date.now());
      for (const id of s.removed) q.goneWorkout.run(id);
      for (const id of s.removedPeople) q.gonePerson.run(id);
      if (s.removed.length) db.exec("DELETE FROM workouts WHERE person || ':' || at IN (SELECT id FROM removed)");
      if (s.removedPeople.length) db.exec("DELETE FROM workouts WHERE person IN (SELECT id FROM removed_people); DELETE FROM people WHERE id IN (SELECT id FROM removed_people); DELETE FROM settings WHERE person IN (SELECT id FROM removed_people);");
      for (const p of s.people) q.person.run({ id: p.id, name: p.name, avatar: p.avatar ?? null, photo: p.photo ?? null, goal: p.goal, streak: p.streak, at: by(p.at) });
      for (const x of s.settings) q.setting.run({ person: x.person, key: x.key, value: JSON.stringify(x.value), at: by(x.at) });
      for (const w of s.workouts) q.workout.run({ person: w.person, at: Math.round(w.at), mode: w.mode, minutes: w.minutes, miles: w.miles ?? null, bpm: w.bpm ?? null, peak: w.peak ?? null, more: w.more ? JSON.stringify(w.more) : null });
      if (changes() !== before) count++;
    }),
    tablets: () => db.query("SELECT id, name, seen FROM tablets ORDER BY rowid").all() as Tablet[],
    tabletFor: (hash: string) => db.query("SELECT id, name, seen FROM tablets WHERE hash = ?").get(hash) as Tablet | null,
    addTablet: (name: string, hash: string) => void db.query("INSERT INTO tablets VALUES (?, ?, ?, ?)").run(crypto.randomUUID(), name, hash, Date.now()),
    saw: (id: string) => void db.query("UPDATE tablets SET seen = ? WHERE id = ?").run(Date.now(), id),
    forget: (id: string) => void db.query("DELETE FROM tablets WHERE id = ?").run(id),
    /** A whole, checked copy for today, if there is none yet. Keeps the newest `keep`. Returns its name. */
    backup(dir: string, keep = 30, day = new Date().toLocaleDateString("sv")): string | null {
      mkdirSync(dir, { recursive: true, mode: 0o700 });
      const path = join(dir, `companion-${day}.db`), part = `${path}.part`;
      if (existsSync(path)) return null;
      rmSync(part, { force: true });
      db.query("VACUUM INTO ?").run(part);
      const copy = new Database(part, { readonly: true });
      const check = (copy.query("PRAGMA integrity_check").get() as { integrity_check: string }).integrity_check;
      copy.close();
      if (check !== "ok") throw new Error(`the copy is damaged: ${check}`);
      renameSync(part, path);
      const old = readdirSync(dir).filter((f) => /^companion-\d{4}-\d\d-\d\d\.db$/.test(f)).sort().slice(0, -keep);
      for (const f of old) rmSync(join(dir, f));
      return path;
    },
    close: () => db.close(),
  };
}
