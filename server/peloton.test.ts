import { expect, test } from "bun:test";
import { open } from "./db";
import { empty, workoutKey } from "../shared/sync";
import { readHistory } from "../shared/peloton";
import { importSnapshot, pelotonFeed } from "./peloton";
import { mkdtempSync, unlinkSync, rmdirSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";

const fixture = Bun.spawnSync(["python3", "-B", import.meta.dir + "/../bin/test_peloton_history.py", "--fixture"]);
if (!fixture.success) throw Error("Synthetic connector fixture failed");
const feed = JSON.parse(fixture.stdout.toString());
const now = feed.updated * 1000;
const account = feed.account;
const row = feed.workouts[0];

function setup() {
  const db = open(":memory:");
  db.add({ ...empty(), people: ["one", "two"].map(id => ({ id, name: id, at: 1, goal: 120, streak: "days" })) });
  return db;
}

test("private file pickup recovers after a missing feed and only exposes status", () => {
  const db = setup();
  const dir = mkdtempSync(join(tmpdir(), "stride-test-"));
  const path = join(dir, "completed.json");
  try {
    expect(pelotonFeed(db).status()).toBeUndefined();
    const service = pelotonFeed(db, path, "one", account);
    service.check();
    expect(service.status()).toEqual({ person: "one", last: null, trouble: true });
    const updated = Math.floor(Date.now() / 1000);
    writeFileSync(path, JSON.stringify({ ...feed, updated,
      workouts: [{ ...row, created: updated - 3600, start: updated - 3600 }] }));
    service.check();
    expect(service.status()).toEqual({ person: "one", last: updated * 1000, trouble: false });
    expect(db.all().workouts).toHaveLength(1);
    writeFileSync(path, "{incomplete");
    service.check();
    expect(service.status()).toEqual({ person: "one", last: updated * 1000, trouble: true });
    expect(db.all().workouts).toHaveLength(1);
  } finally {
    db.close();
    if (Bun.file(path).size) unlinkSync(path);
    rmdirSync(dir);
  }
});

test("connector to SQLite, replay, privacy and permanent deletion", () => {
  const db = setup();
  try {
    const pull = () => importSnapshot(db, "one", account, feed, now);
    pull();
    const rev = db.rev();
    pull();
    expect(db.rev()).toBe(rev);
    const { workouts } = db.all();
    expect(workouts).toHaveLength(1);
    expect(workouts[0]).toEqual({ person: "one", mode: "walk", minutes: 29, miles: 1, at: now - 3600000,
      bpm: 105, peak: 120, more: { title: "Sample Walk", kind: "Walking", from: "peloton", mph: 3, incline: 2.5, output_kj: 40 } });
    db.add({ ...empty(), removed: [workoutKey(workouts[0]!)] });
    pull();
    expect(db.all().workouts).toHaveLength(0);
  } finally { db.close(); }
});

test("matches CSV, timer and removed rows within the right profile", () => {
  const db = setup();
  try {
    const date = new Date(now - 3600000).toISOString().slice(0,16);
    const csv = readHistory("Workout Timestamp,Length (minutes),Fitness Discipline\n" + date + " (UTC),29,Walking");
    db.add({ ...empty(), workouts: csv.workouts.map(w => ({ ...w, person: "one" })) });
    const pull = () => importSnapshot(db, "one", account, feed, now);
    const before = db.rev();
    pull();
    expect(db.rev()).toBe(before);
    importSnapshot(db, "two", account, feed, now);
    expect(db.all().workouts.map(w => w.person).sort()).toEqual(["one", "two"]);
    const local = { person: "one", at: now - 7000000, minutes: 30, mode: "walk" as const };
    db.add({ ...empty(), workouts: [local] });
    const shifted = { ...row, start: row.start - 3600, created: row.created - 3600 };
    importSnapshot(db, "one", account, { ...feed, workouts: [shifted] }, now);
    expect(db.all().workouts).toHaveLength(3);
  } finally { db.close(); }
});

test("wrong account, missing person, stale or malformed batches never write", () => {
  const db = setup();
  try {
    expect(() => importSnapshot(db, "one", "a".repeat(64), feed, now)).toThrow();
    expect(() => importSnapshot(db, "missing", account, feed, now)).toThrow();
    expect(() => importSnapshot(db, "one", account, feed, now + 8 * 86400000)).toThrow();
    expect(() => importSnapshot(db, "one", account, { ...feed, workouts: [row, { ...row, seconds: -1 }] }, now)).toThrow();
    expect(db.all().workouts).toEqual([]);
  } finally { db.close(); }
});
