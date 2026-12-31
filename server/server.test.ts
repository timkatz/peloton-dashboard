import { afterAll, beforeAll, expect, test } from "bun:test";
import { mkdtempSync, rmSync } from "node:fs";
import { empty, merge, type Shared } from "../shared/sync";

const dir = mkdtempSync(`${process.env.TMPDIR ?? "/tmp"}/companion-`);
const PAGE = "http://127.0.0.1:18787", TABLET = "http://127.0.0.1:18788";
let server: ReturnType<typeof Bun.spawn>;
async function begin() {
  server = Bun.spawn(["bun", `${import.meta.dir}/index.ts`], { env: { ...process.env, DATA_DIR: dir, PORT: "18787", TABLET_PORT: "18788" }, stdout: "ignore", stderr: "ignore" });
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
