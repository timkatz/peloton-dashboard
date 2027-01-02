import { Database } from "bun:sqlite";
import { afterAll, beforeAll, expect, test } from "bun:test";
import { copyFileSync, mkdtempSync, readdirSync, rmSync, writeFileSync } from "node:fs";
import { empty, merge, parse, type Shared } from "../shared/sync";
import { open } from "./db";
import { viewKeys, viewCode, openFrame, sealFrame } from "../shared/view";

const dir = mkdtempSync(`${process.env.TMPDIR ?? "/tmp"}/companion-`);
const PAGE = "http://127.0.0.1:18787", TABLET = "http://127.0.0.1:18788";
let server: ReturnType<typeof Bun.spawn>;
async function begin() {
  server = Bun.spawn(["bun", "--no-env-file", `${import.meta.dir}/index.ts`], { env: { ...process.env, STRIDE_LOOPBACK_ONLY: "1", BACKUP_DIR: dir + "/backups", DATA_DIR: dir, PORT: "18787", TABLET_PORT: "18788" }, stdout: "ignore", stderr: "ignore" });
  for (let i = 0; i < 50; i++) { if (await fetch(`${PAGE}/healthz`).then((r) => r.ok, () => false)) return; await Bun.sleep(50); }
  throw new Error("did not start");
}
beforeAll(begin);
afterAll(() => { server.kill(); rmSync(dir, { recursive: true }); });
const post = (url: string, body: unknown, key?: string) => fetch(url, { method: "POST", headers: { "content-type": "application/json", ...(key ? { authorization: `Bearer ${key}` } : {}) }, body: JSON.stringify(body) });

const ada = { id: "me", name: "Ada", goal: 150, streak: "days" as const, at: 5 };
const walk = { person: "me", at: 1000, mode: "walk" as const, minutes: 30 };
const one: Shared = { ...empty(), people: [ada], workouts: [walk] };

test("merging keeps the newest person, and deleted things stay deleted", () => {
  const older = { ...empty(), people: [{ ...ada, name: "Me", at: 0 }] };
  expect(merge(one, older).people[0]!.name).toBe("Ada");
  expect(merge(older, one).people[0]!.name).toBe("Ada");
  const gone = merge(one, { ...empty(), removed: ["me:1000"] });
  expect(gone.workouts).toEqual([]);
  expect(merge(gone, one).workouts).toEqual([]);
  expect(merge(one, one)).toEqual(merge(one, empty()));
});
test("a tablet needs a code, then a key", async () => {
  expect((await post(`${TABLET}/sync`, one)).status).toBe(401);
  expect((await post(`${TABLET}/pair`, { code: "000000" })).status).toBe(403);
  expect((await fetch(`${TABLET}/api/all`)).status).toBe(404);
  const { code } = await (await post(`${PAGE}/api/code`, {})).json();
  const { key } = await (await post(`${TABLET}/pair`, { code, name: "Tread" })).json();
  expect((await post(`${TABLET}/pair`, { code })).status).toBe(403);
  expect((await (await post(`${TABLET}/sync`, one, key)).json()).workouts.length).toBe(1);
  const all = await (await fetch(`${PAGE}/api/all`)).json();
  expect(all.people[0].name).toBe("Ada");
  expect(JSON.stringify(all)).not.toContain("hash");
  // Everything survives a restart, and a disconnected tablet is shut out.
  server.kill(); await server.exited; await begin();
  expect((await post(`${TABLET}/sync`, empty(), key)).status).toBe(200);
  await post(`${PAGE}/api/forget`, { id: all.tablets[0].id });
  expect((await post(`${TABLET}/sync`, empty(), key)).status).toBe(401);
});
test("five wrong codes end the pairing", async () => {
  const { code } = await (await post(`${PAGE}/api/code`, {})).json();
  for (let i = 0; i < 5; i++) await post(`${TABLET}/pair`, { code: "nope" });
  expect((await post(`${TABLET}/pair`, { code })).status).toBe(403);
});
test("bad input is refused and changes nothing", async () => {
  expect((await post(`${PAGE}/api/change`, { people: [{ id: "x" }], workouts: [], removed: [], removedPeople: [] })).status).toBe(400);
  expect((await fetch(`${PAGE}/api/change`, { method: "POST", body: JSON.stringify(one) })).status).toBe(400);
  expect((await fetch(`${PAGE}/..%2f..%2fpackage.json`)).status).toBe(404);
  expect((await (await fetch(`${PAGE}/api/all`)).json()).workouts.length).toBe(1);
});

test("the database follows the same rules as merge(), in any order", () => {
  const parts: Shared[] = [one, { ...empty(), people: [{ ...ada, name: "Newer", at: 9 }, { ...ada, id: "b", name: "Bo" }], workouts: [{ ...walk, person: "b", at: 7, miles: 1.5, bpm: 100 }, { ...walk, at: 2000 }] },
    { ...empty(), removed: ["me:1000"], settings: [{ person: "me", key: "tint", value: "rose", at: 3 }, { person: "b", key: "tint", value: "sky", at: 3 }] }, { ...empty(), removedPeople: ["b"], settings: [{ person: "me", key: "tint", value: "plum", at: 8 }, { person: "me", key: "dock", value: ["a"], at: 1 }] }];
  const tidy = (s: Shared) => ({ people: [...s.people].sort((x, y) => x.id.localeCompare(y.id)), workouts: s.workouts, removed: s.removed.toSorted(), removedPeople: s.removedPeople.toSorted(), settings: s.settings.toSorted((x, y) => (x.person + x.key).localeCompare(y.person + y.key)) });
  for (const order of [[0, 1, 2, 3], [3, 2, 1, 0], [1, 3, 0, 2], [2, 0, 3, 1, 0]]) {
    const db = open(":memory:");
    let want = empty();
    for (const i of order) { db.add(parts[i]!); want = merge(want, parts[i]!); expect(JSON.parse(JSON.stringify(tidy(db.all())))).toEqual(JSON.parse(JSON.stringify(tidy(want)))); }
    db.close();
  }
});
test("a daily copy can be restored, and only the newest are kept", () => {
  const at = mkdtempSync(`${dir}/b-`), copies = `${at}/copies`;
  const db = open(`${at}/live.db`);
  db.add(one);
  const made = db.backup(copies, 2, "2026-01-01")!;
  expect(db.backup(copies, 2, "2026-01-01")).toBeNull();
  db.add({ ...empty(), removed: ["me:1000"] });
  writeFileSync(`${copies}/notes.txt`, "mine");
  db.backup(copies, 2, "2026-01-02");
  copyFileSync(made, `${at}/restored.db`);
  db.backup(copies, 2, "2026-01-03");
  expect(readdirSync(copies).sort()).toEqual(["companion-2026-01-02.db", "companion-2026-01-03.db", "notes.txt"]);
  const back = open(`${at}/restored.db`);
  expect(back.all().workouts).toEqual([walk]);
  back.close(); db.close();
});
test("a database from the first version is brought up to date with everything in it", () => {
  const path = `${mkdtempSync(`${dir}/v-`)}/old.db`;
  const old = open(path); old.add(one); old.close();
  const raw = new Database(path); raw.exec("ALTER TABLE workouts DROP COLUMN more; DROP TABLE settings; ALTER TABLE people DROP COLUMN photo; PRAGMA user_version = 1;"); raw.close();
  const now = open(path);
  now.add({ ...empty(), workouts: [{ ...walk, at: 5, more: { title: "A class", calories: 90 } }] });
  expect(now.all().workouts).toEqual([{ ...walk, at: 5, more: { title: "A class", calories: 90 } }, walk]);
  now.close();
});

test("each setting is kept apart, checked, and a clock that is ahead does not win for ever", () => {
  const db = open(":memory:"), set = (key: string, value: unknown, at: number) => ({ person: "me", key, value, at });
  const before = db.rev();
  db.add(parse({ ...empty(), settings: [set("tint", "rose", 5), set("glass", "purple", 5), set("widgets", "all", 5), set("faces", { flip: { options: 3 } }, 5), set("nonsense", 1, 5), set("dock", ["a", "b"], Date.now() + 1e9)] }));
  expect(db.all().settings.map((s) => [s.key, s.value])).toEqual([["tint", "rose"], ["dock", ["a", "b"]]]);
  expect(db.all().settings[1]!.at).toBeLessThanOrEqual(Date.now());
  const after = db.rev();
  expect(after).not.toBe(before);
  db.add({ ...empty(), settings: [{ person: "me", key: "tint", value: "sky", at: 4 }] });
  expect(db.rev()).toBe(after);
  const { settings: _, ...old } = empty();
  expect(parse(old).settings).toEqual([]);
  db.close();
});

test("a profile photo is kept, and a bad or huge one is dropped", () => {
  const db = open(":memory:"), ok = "data:image/jpeg;base64,/9j/abcDEF+/=";
  db.add(parse({ ...empty(), people: [
    { id: "a", name: "A", photo: ok, goal: 150, streak: "days", at: 1 },
    { id: "b", name: "B", photo: "https://evil/x.jpg", goal: 150, streak: "days", at: 1 },
    { id: "c", name: "C", photo: "data:image/jpeg;base64," + "A".repeat(600_000), goal: 150, streak: "days", at: 1 },
  ] }));
  const by = Object.fromEntries(db.all().people.map((p) => [p.id, p.photo]));
  expect(by).toEqual({ a: ok, b: undefined, c: undefined });
  db.close();
});

test("Tread observations survive tablet sync and SQLite with edited miles", () => {
  const db = open(":memory:");
  const recorded = { ...walk, miles: 1.2, more: { peak_mph: 4.5, peak_grade: 3, tread_miles: 1.14, partial: 1 } };
  db.add(parse({ ...one, workouts: [recorded] }));
  expect(db.all().workouts).toEqual([recorded]);
  db.close();
});

test("a session needs a paired sender, explicit code and private viewer token", async () => {
  const { code } = await (await post(PAGE + "/api/code", {})).json();
  const { key } = await (await post(TABLET + "/pair", { code, name: "Synthetic tablet" })).json();
  const { tablets } = await (await fetch(PAGE + "/api/all")).json();
  const tablet = tablets.find((t: {name: string}) => t.name === "Synthetic tablet").id;
  const browser = await viewKeys(), sender = await viewKeys();
  const request = { tablet, publicKey: browser.publicKey };
  const { viewer } = await (await post(PAGE + "/api/view/request", request)).json();
  expect(viewer).toBeTruthy();
  expect((await post(PAGE + "/api/view/request", request)).status).toBe(409);
  const join = { code: await viewCode(browser.publicKey), publicKey: sender.publicKey };
  expect((await post(TABLET + "/view/join", join)).status).toBe(401);
  expect((await post(TABLET + "/view/join", { ...join, code: "wrong" }, key)).status).toBe(410);
  const { writer, publicKey } = await (await post(TABLET + "/view/join", join, key)).json();
  expect(publicKey).toBe(browser.publicKey);
  expect((await post(TABLET + "/view/join", join, key)).status).toBe(410);
  const frame = await sealFrame(await sender.shared(publicKey), btoa("synthetic image"));
  expect((await post(TABLET + "/view/frame", { frame }, key)).status).toBe(410);
  expect((await post(TABLET + "/view/frame", { writer, frame }, key)).status).toBe(200);
  expect((await post(PAGE + "/api/view/poll", { tablet, viewer: writer })).status).toBe(410);
  expect((await post(PAGE + "/api/view/poll", { tablet, viewer: join.code })).status).toBe(410);
  const response = await post(PAGE + "/api/view/poll", { tablet, viewer });
  expect(response.headers.get("cache-control")).toBe("no-store");
  const latest = await response.json();
  expect(latest.writer).toBeUndefined();
  expect(await (await openFrame(await browser.shared(latest.publicKey), latest.frame)).text()).toBe("synthetic image");
  const all = await (await fetch(PAGE + "/api/all")).text();
  for (const x of [viewer, writer, frame, sender.publicKey, browser.publicKey]) expect(all).not.toContain(x);
  await post(PAGE + "/api/forget", { id: tablet });
  expect((await post(PAGE + "/api/view/poll", { tablet, viewer })).status).toBe(410);
  expect((await post(TABLET + "/view/frame", { writer, frame }, key)).status).toBe(401);
});

test("hands-free recording accepts booleans and merges per profile", () => {
  const setting = (person: string, value: unknown, at: number) => ({ person, key: "handsFree" as const, value, at });
  const before = parse({ ...empty(), settings: [setting("me", true, 1), setting("other", true, 2)] });
  const after = parse({ ...empty(), settings: [setting("me", false, 3), setting("other", "false", 4)] });
  expect(merge(before, after).settings).toEqual([setting("me", false, 3), setting("other", true, 2)]);
});
