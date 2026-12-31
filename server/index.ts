// The companion: keeps a copy of everyone's workouts and shows them on a phone or computer.
// Two doors. PORT is the page itself, with no sign-in, so keep it on a private network.
// TABLET_PORT is for tablets only, and answers nothing without a pairing code or a key.
import { existsSync, mkdirSync, readFileSync, renameSync, writeFileSync } from "node:fs";
import { join, resolve, sep } from "node:path";
import { empty, merge, parse, type Shared } from "../shared/sync";

const DATA = process.env.DATA_DIR ?? "./data";
const WEB = resolve(process.env.WEB_DIR ?? "./dist-companion");
const PUBLIC = resolve(import.meta.dir, "public");
const FILE = join(DATA, "data.json");

interface Tablet { id: string; name: string; hash: string; seen: number }
interface Stored { shared: Shared; tablets: Tablet[] }
mkdirSync(DATA, { recursive: true });
// A file that cannot be read stops the server here, rather than being written over.
const store: Stored = existsSync(FILE) ? JSON.parse(readFileSync(FILE, "utf8")) : { shared: empty(), tablets: [] };
function keep() {
  writeFileSync(`${FILE}.new`, JSON.stringify(store), { mode: 0o600 });
  renameSync(`${FILE}.new`, FILE);
}
const hash = (key: string) => new Bun.CryptoHasher("sha256").update(key).digest("hex");
const json = (body: unknown, status = 200) => Response.json(body, { status, headers: { "cache-control": "no-store" } });

let pairing: { code: string; until: number; tries: number } | null = null;

async function body(req: Request): Promise<Record<string, unknown>> {
  // Another website cannot send this type without asking first, and is never told yes.
  if (!req.headers.get("content-type")?.startsWith("application/json")) throw new Error("not json");
  const value = await req.json();
  if (!value || typeof value !== "object") throw new Error("not an object");
  return value as Record<string, unknown>;
}

async function page(req: Request): Promise<Response> {
  const { pathname } = new URL(req.url);
  if (pathname === "/healthz") return json({ ok: true });
  if (pathname === "/api/all") return json({ ...store.shared, tablets: store.tablets.map(({ id, name, seen }) => ({ id, name, seen })), address: process.env.TABLET_ADDRESS || null });
  if (pathname === "/api/export.csv") {
    // A name that begins like a formula must not run as one in a spreadsheet.
    const cell = (v: unknown) => `"${String(v ?? "").replace(/^([=+\-@\t])/, "'$1").replaceAll('"', '""')}"`;
    const names = new Map(store.shared.people.map((p) => [p.id, p.name]));
    const rows = store.shared.workouts.map((w) => [names.get(w.person) ?? w.person, new Date(w.at).toISOString(), w.mode, w.minutes, w.miles, w.bpm, w.peak].map(cell).join(","));
    return new Response(["person,started,kind,minutes,miles,average_bpm,highest_bpm", ...rows].join("\n") + "\n", { headers: { "content-type": "text/csv", "content-disposition": 'attachment; filename="workouts.csv"' } });
  }
  if (req.method === "POST" && pathname === "/api/change") {
    store.shared = merge(store.shared, parse(await body(req)));
    keep();
    return json({ ok: true });
  }
  if (req.method === "POST" && pathname === "/api/code") {
    await body(req);
    pairing = { code: String(crypto.getRandomValues(new Uint32Array(1))[0]! % 1_000_000).padStart(6, "0"), until: Date.now() + 10 * 60_000, tries: 0 };
    return json({ code: pairing.code });
  }
  if (req.method === "POST" && pathname === "/api/forget") {
    const { id } = await body(req);
    store.tablets = store.tablets.filter((t) => t.id !== id);
    keep();
    return json({ ok: true });
  }
  if (req.method !== "GET") return json({ error: "not found" }, 404);
  const name = pathname === "/" ? "/companion.html" : decodeURIComponent(pathname);
  for (const root of [WEB, PUBLIC]) {
    const path = resolve(root, `.${name}`);
    if (!path.startsWith(root + sep)) break;
    const file = Bun.file(path);
    if (await file.exists()) return new Response(file, { headers: { "cache-control": name.startsWith("/assets/") ? "public, max-age=31536000, immutable" : "no-cache" } });
  }
  return json({ error: "not found" }, 404);
}

async function tablet(req: Request): Promise<Response> {
  const { pathname } = new URL(req.url);
  if (req.method !== "POST") return json({ error: "not found" }, 404);
  if (pathname === "/pair") {
    const { code, name } = await body(req);
    if (!pairing || pairing.until < Date.now()) return json({ error: "no code" }, 403);
    if (code !== pairing.code) {
      // Five wrong guesses and the code is thrown away.
      if (++pairing.tries >= 5) pairing = null;
      return json({ error: "wrong code" }, 403);
    }
    pairing = null;
    const key = Buffer.from(crypto.getRandomValues(new Uint8Array(32))).toString("base64url");
    store.tablets.push({ id: crypto.randomUUID(), name: typeof name === "string" ? name.slice(0, 40) : "Tablet", hash: hash(key), seen: Date.now() });
    keep();
    return json({ key });
  }
  if (pathname === "/sync") {
    const key = req.headers.get("authorization")?.replace(/^Bearer /, "") ?? "";
    const from = key && store.tablets.find((t) => t.hash === hash(key));
    if (!from) return json({ error: "not paired" }, 401);
    store.shared = merge(store.shared, parse(await body(req)));
    from.seen = Date.now();
    keep();
    return json(store.shared);
  }
  return json({ error: "not found" }, 404);
}

const guard = (handle: (req: Request) => Promise<Response>) => (req: Request) =>
  handle(req).catch((e) => { console.error(new URL(req.url).pathname, e instanceof Error ? e.message : e); return json({ error: "bad request" }, 400); });
const common = { hostname: "0.0.0.0", maxRequestBodySize: 16 * 1024 * 1024 };
const a = Bun.serve({ ...common, port: Number(process.env.PORT ?? 8787), fetch: guard(page) });
const b = Bun.serve({ ...common, port: Number(process.env.TABLET_PORT ?? 8788), fetch: guard(tablet) });
console.log(`page on ${a.port}, tablets on ${b.port}`);
