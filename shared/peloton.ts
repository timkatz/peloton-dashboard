// Reads the workouts file Peloton lets every member download (profile, Workouts, Download Workouts).
import type { SyncWorkout } from "./sync";

export interface History { workouts: Omit<SyncWorkout, "person">[]; /** Rows without a usable date or length. */ skipped: number }

/** Rows of a CSV file, with quotes, commas and line breaks inside cells. */
export function rows(text: string): string[][] {
  const out: string[][] = [];
  let row: string[] = [], cell = "", quoted = false;
  const s = text.replace(/^\uFEFF/, "");
  for (let i = 0; i < s.length; i++) {
    const c = s[i]!;
    if (quoted) { if (c !== '"') cell += c; else if (s[i + 1] === '"') { cell += '"'; i++; } else quoted = false; }
    else if (c === '"') quoted = true;
    else if (c === ",") { row.push(cell); cell = ""; }
    else if (c === "\n" || c === "\r") { if (c === "\r" && s[i + 1] === "\n") i++; row.push(cell); out.push(row); row = []; cell = ""; }
    else cell += c;
  }
  if (cell || row.length) { row.push(cell); out.push(row); }
  return out.filter((r) => r.some((c) => c.trim()));
}

const ZONES: Record<string, number> = { UTC: 0, GMT: 0, BST: 60, IST: 60, WET: 0, WEST: 60, CET: 60, CEST: 120, EST: -300, EDT: -240, CST: -360, CDT: -300, MST: -420, MDT: -360, PST: -480, PDT: -420, AKST: -540, AKDT: -480, HST: -600, AEST: 600, AEDT: 660, ACST: 570, ACDT: 630, AWST: 480 };
/** "2026-03-14 09:26 (EST)" or "(-05)". A zone it does not know is read as this computer's own. */
export function when(text: string): number {
  const m = /^(\d{4})-(\d\d)-(\d\d)[ T](\d\d):(\d\d)(?::(\d\d))?\s*(?:\(?\s*([A-Z]{2,5}|[+-]\d\d:?\d{0,2})\s*\)?)?/i.exec(text.trim());
  if (!m) return NaN;
  const [y, mo, d, h, mi, s] = m.slice(1, 7).map((n) => Number(n ?? 0)) as [number, number, number, number, number, number];
  const zone = m[7]?.toUpperCase();
  let off = zone === undefined ? undefined : ZONES[zone];
  const digits = zone && /^([+-])(\d\d):?(\d\d)?$/.exec(zone);
  if (digits) off = (digits[1] === "-" ? -1 : 1) * (Number(digits[2]) * 60 + Number(digits[3] ?? 0));
  return off === undefined ? new Date(y, mo - 1, d, h, mi, s).getTime() : Date.UTC(y, mo - 1, d, h, mi, s) - off * 60_000;
}

const plain = (s: string) => s.toLowerCase().replace(/[^a-z0-9]+/g, " ").trim();
/** Kept as they are, next to what the graphs use. */
const MORE: [string, string][] = [["title", "title"], ["fitness discipline", "kind"], ["type", "type"], ["instructor name", "coach"], ["live on demand", "live"], ["total output", "output_kj"], ["avg watts", "watts"], ["avg resistance", "resistance"], ["avg cadence rpm", "cadence"], ["calories burned", "calories"], ["avg incline", "incline"]];

export function readHistory(text: string): History {
  const [head, ...body] = rows(text);
  const cols = (head ?? []).map(plain);
  const find = (name: string) => cols.findIndex((c) => c === name);
  const starts = (name: string) => cols.findIndex((c) => c.startsWith(name));
  const at = find("workout timestamp"), length = starts("length"), kind = find("fitness discipline");
  if (at < 0 || length < 0 || kind < 0) throw new Error("not a Peloton workouts file");
  const far = starts("distance"), speed = starts("avg speed"), bpm = starts("avg heartrate");
  const metric = (i: number) => (i >= 0 && /\bkm|kph/.test(cols[i]!) ? 0.621371 : 1);
  const num = (r: string[], i: number) => { const n = i < 0 ? NaN : Number.parseFloat((r[i] ?? "").replaceAll(",", "")); return Number.isFinite(n) && n > 0 ? n : undefined; };
  const round = (n: number, by: number) => Math.round(n * by) / by;

  const used = new Set<number>();
  const workouts: History["workouts"] = [];
  let skipped = 0;
  // Oldest first, so two in the same minute get the same times every time the file is read.
  const dated = body.map((r) => ({ r, t: when(r[at] ?? "") })).sort((a, b) => a.t - b.t);
  for (const { r, t } of dated) {
    const miles = num(r, far) && round(num(r, far)! * metric(far), 100), mph = num(r, speed) && round(num(r, speed)! * metric(speed), 10);
    // Just Run and Just Ride can come without a length.
    const minutes = num(r, length) ?? (miles && mph ? Math.round((miles / mph) * 60) : undefined);
    if (!Number.isFinite(t) || !minutes) { skipped++; continue; }
    let time = t;
    while (used.has(time)) time += 1000;
    used.add(time);
    const what = plain(r[kind] ?? "");
    const more: Record<string, string | number> = { from: "peloton" };
    for (const [name, key] of MORE) {
      const cell = (r[find(name)] ?? "").trim();
      if (!cell || /^(none|n\/a)$/i.test(cell)) continue;
      const n = Number(cell.replace(/%$/, ""));
      more[key] = Number.isFinite(n) ? n : cell.slice(0, 200);
    }
    if (mph) more.mph = mph;
    const w: History["workouts"][number] = { at: time, mode: what.includes("run") ? "run" : what.includes("walk") ? "walk" : "workout", minutes, more };
    if (miles) w.miles = miles;
    const beat = num(r, bpm);
    if (beat) w.bpm = Math.round(beat);
    workouts.push(w);
  }
  return { workouts, skipped };
}

/** Leaves out what this dashboard already timed itself: the same workout, seen from two sides. */
export function withoutDoubles(history: History["workouts"], have: SyncWorkout[]): History["workouts"] {
  const mine = have.filter((w) => w.more?.from !== "peloton");
  return history.filter((h) => !mine.some((w) => Math.abs(w.at - h.at) < 10 * 60_000));
}
