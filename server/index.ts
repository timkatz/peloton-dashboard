// The companion: keeps a copy of everyone's workouts and shows them on a phone or computer.
// Two doors. PORT is the page itself, with no sign-in, so keep it on a private network.
// TABLET_PORT is for tablets only, and answers nothing without a pairing code or a key.
import { existsSync, mkdirSync, readdirSync } from "node:fs";
import { join, resolve, sep } from "node:path";
import { parse } from "../shared/sync";
import { open } from "./db";
import { KeyboardRelay } from "./keyboard";
import { Remember } from "./remember";
import { MusicRelay } from "./music";
import { ViewRelay } from "./view";
import { pelotonFeed } from "./peloton";

const DATA = process.env.DATA_DIR ?? "./data";
const WEB = resolve(process.env.WEB_DIR ?? "./dist-companion");
const PUBLIC = resolve(import.meta.dir, "public");

mkdirSync(DATA, { recursive: true });
const db = open(join(DATA, "companion.db"));
const views = new ViewRelay();
const keyboard = new KeyboardRelay();
const music = new MusicRelay();
function openRemembered() {
  if (!process.env.SPOTIFY_STORE || !process.env.SPOTIFY_KEYS) return;
  try {
    return new Remember(process.env.SPOTIFY_STORE, process.env.SPOTIFY_KEYS,
    (id, person) => db.hasPerson(person) && db.tablets().some(t => t.id === id));
  } catch {
    console.warn("Remembered Spotify unavailable. Check the storage and key volumes.");
  }
}
const remembered = openRemembered();
setInterval(() => { music.sweep(); views.sweep(); keyboard.sweep(); }, 1000);

// One copy a day. Put BACKUP_DIR on another disk, so losing one does not lose both.
const BACKUPS = process.env.BACKUP_DIR ?? join(DATA, "backups");
let backupTrouble = false;
function backup() {
  try { const made = db.backup(BACKUPS); backupTrouble = false; if (made) console.log("backed up to", made); }
  catch (e) { backupTrouble = true; console.error("backup failed:", e instanceof Error ? e.message : e); }
}
function backups() {
  const days = existsSync(BACKUPS) ? readdirSync(BACKUPS).flatMap((f) => /^companion-(.{10})\.db$/.exec(f)?.[1] ?? []).sort() : [];
  return { last: days.at(-1) ?? null, count: days.length, trouble: backupTrouble };
}
backup();
setInterval(backup, 60 * 60_000);
const peloton = pelotonFeed(db, process.env.PELOTON_FEED, process.env.PELOTON_PROFILE, process.env.PELOTON_ACCOUNT_SHA256);
if (process.env.PELOTON_FEED) {
  peloton.check();
  setInterval(peloton.check, 60000).unref();
}

const hash = (key: string) => new Bun.CryptoHasher("sha256").update(key).digest("hex");
const json = (body: unknown, status = 200) => Response.json(body, { status, headers: { "cache-control": "no-store" } });

const EXTRA = ["title", "kind", "type", "coach", "live", "output_kj", "watts", "resistance", "cadence", "calories", "mph", "incline"];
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
  if (req.method === "POST" && pathname === "/api/music/remember") {
    if (!remembered) return json({disabled:true});
    return remembered.manage(req,await body(req), id => !music.has(id));
  }
  if (req.method === "POST" && pathname === "/api/music") {
    const data = await body(req);
    const tablet = db.tablets().find(t => t.id === data.tablet);
    const reply = tablet && !remembered?.owns(tablet.id) && music.browser(tablet.id, data);
    return reply ? json(reply) : json({}, 409);
  }
  if (req.method === "POST" && pathname.startsWith("/api/keyboard/")) {
    return keyboard.browser(pathname.slice("/api/keyboard/".length), await body(req));
  }
  if (req.method === "POST" && pathname.startsWith("/api/view/")) {
    return views.viewer(pathname.slice("/api/view/".length), await body(req),
      (id) => db.tablets().some((t) => t.id === id));
  }
  if (pathname === "/healthz") return json({ ok: true });
  if (pathname === "/api/rev") {
    const status = peloton.status();
    return json({ rev: status ? [db.rev(), status.last, status.trouble].join("-") : db.rev() });
  }
  if (pathname === "/api/all") return json({ ...db.all(), tablets: db.tablets(), address: process.env.TABLET_ADDRESS || null, backups: backups(), peloton: peloton.status() });
  if (pathname === "/api/export.csv") {
    // A name that begins like a formula must not run as one in a spreadsheet.
    const cell = (v: unknown) => `"${String(v ?? "").replace(/^([=+\-@\t])/, "'$1").replaceAll('"', '""')}"`;
    const { people, workouts } = db.all();
    const names = new Map(people.map((p) => [p.id, p.name]));
    const rows = workouts.map((w) => [names.get(w.person) ?? w.person, new Date(w.at).toISOString(), w.mode, w.minutes, w.miles, w.bpm, w.peak, ...EXTRA.map((k) => w.more?.[k])].map(cell).join(","));
    return new Response([`person,started,kind,minutes,miles,average_bpm,highest_bpm,${EXTRA.join(",").replace("kind", "discipline")}`, ...rows].join("\n") + "\n", { headers: { "content-type": "text/csv", "content-disposition": 'attachment; filename="workouts.csv"' } });
  }
  if (req.method === "POST" && pathname === "/api/change") {
    db.add(parse(await body(req)));
    remembered?.reconcile();
    return json({ ok: true });
  }
  if (req.method === "POST" && pathname === "/api/code") {
    await body(req);
    pairing = { code: String(crypto.getRandomValues(new Uint32Array(1))[0]! % 1_000_000).padStart(6, "0"), until: Date.now() + 10 * 60_000, tries: 0 };
    return json({ code: pairing.code });
  }
  if (req.method === "POST" && pathname === "/api/forget") {
    const { id } = await body(req);
    db.forget(String(id));
    music.forget(String(id));
    remembered?.reconcile();
    views.forget(String(id));
    keyboard.forget(String(id));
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
    db.addTablet(typeof name === "string" ? name.slice(0, 40) : "Tablet", hash(key));
    return json({ key });
  }
  if (pathname === "/music" || pathname === "/sync" || pathname === "/rev" || pathname.startsWith("/view/") || pathname.startsWith("/keyboard/")) {
    const key = req.headers.get("authorization")?.replace(/^Bearer /, "") ?? "";
    const from = key && db.tabletFor(hash(key));
    if (!from) return json({ error: "not paired" }, 401);
    if (pathname === "/music") {
      const data = await body(req);
      if (db.tabletFor(hash(key))?.id !== from.id) return json({}, 401);
      return json(remembered?.owns(from.id) ? remembered.tablet(from.id,data) : music.tablet(from.id, data));
    }
    if (pathname.startsWith("/keyboard/")) {
      return keyboard.tablet(pathname.slice("/keyboard/".length), from.id, await body(req),
        () => db.tabletFor(hash(key))?.id === from.id);
    }
    if (pathname.startsWith("/view/")) {
      const message = await body(req);
      if (db.tabletFor(hash(key))?.id !== from.id) return json({ error: "not paired" }, 401);
      return views.tablet(pathname.slice("/view/".length), from.id, message);
    }
    if (Date.now() - from.seen > 60_000 || pathname === "/sync") db.saw(from.id);
    if (pathname === "/rev") return json({ rev: db.rev() });
    db.add(parse(await body(req)));
    remembered?.reconcile();
    return json({ ...db.all(), rev: db.rev() });
  }
  return json({ error: "not found" }, 404);
}

const guard = (handle: (req: Request) => Promise<Response>) => (req: Request) =>
  handle(req).catch((e) => {
    // Malformed JSON errors may quote parts of the request. Keep viewing data out of logs.
    const path = new URL(req.url).pathname;
    if (!/^\/(api\/)?(view|keyboard|music)(\/|$)/.test(path)) console.error(path, e instanceof Error ? e.message : e);
    return json({ error: "bad request" }, 400);
  });
const common = { hostname: process.env.STRIDE_LOOPBACK_ONLY === "1" ? "127.0.0.1" : "0.0.0.0", maxRequestBodySize: 16 * 1024 * 1024 };
const a = Bun.serve({ ...common, port: Number(process.env.PORT ?? 8787), fetch: guard(page) });
const b = Bun.serve({ ...common, port: Number(process.env.TABLET_PORT ?? 8788), fetch: guard(tablet) });
console.log(`page on ${a.port}, tablets on ${b.port}`);
