// What the finished workouts add up to. Plain functions, so they can be tested.
export type Mode = "walk" | "run" | "workout";
export interface Workout { at: number; mode: Mode; minutes: number; miles?: number; bpm?: number; peak?: number; more?: Record<string, string | number> }
export type Kind = "walk" | "run" | "other";
export const kindOf = (w: { mode: Mode }): Kind => (w.mode === "workout" ? "other" : w.mode);
/** Checked: people with color blindness can tell any two apart. */
export const COLORS: Record<Kind, string> = { walk: "#0a84ff", run: "#e8710a", other: "#199e70" };
/** What to call it: a class by its title. */
export const nameOf = (w: Workout) => String(w.more?.title ?? w.more?.kind ?? { walk: "Walk", run: "Run", workout: "Workout" }[w.mode])
export function workoutMetrics(w: Workout) {
  const { peak_mph, peak_grade, from, mph, incline } = w.more ?? {};
  if (from === "peloton" && (w.mode === "walk" || w.mode === "run")) {
    const parts = [];
    if (typeof mph === "number") parts.push(mph.toFixed(1) + " mph");
    if (typeof incline === "number") parts.push(incline.toFixed(1) + "%");
    if (parts.length) return "Avg · " + parts.join(" · ");
  }
  return typeof peak_mph === "number" && typeof peak_grade === "number"
    ? `Peaks · ${peak_mph.toFixed(1)} mph · ${peak_grade.toFixed(1)}%` : "";
}
export type Span = "days" | "weeks" | "months" | "years";
export type Measure = "minutes" | "miles" | "bpm";

const day = (t: number | Date, add = 0) => { const d = new Date(t); return new Date(d.getFullYear(), d.getMonth(), d.getDate() + add); };
/** Weeks begin on Monday. */
export const weekOf = (t: number | Date, add = 0) => { const d = day(t); return day(d, -((d.getDay() + 6) % 7) + add * 7); };
const monthOf = (t: number | Date, add = 0) => { const d = new Date(t); return new Date(d.getFullYear(), d.getMonth() + add, 1); };

export const total = (list: Workout[], key: "minutes" | "miles") => list.reduce((n, w) => n + (w[key] ?? 0), 0);
export const since = (list: Workout[], from: Date, to?: Date) => list.filter((w) => w.at >= from.getTime() && (!to || w.at < to.getTime()));
export const thisWeek = (list: Workout[], now: Date) => since(list, weekOf(now));
export const lastWeek = (list: Workout[], now: Date) => since(list, weekOf(now, -1), weekOf(now));

/** Days in a row with a workout. Today does not break it until today is over. */
export function dayStreak(list: Workout[], now: Date): number {
  const days = new Set(list.map((w) => day(w.at).getTime()));
  let back = days.has(day(now).getTime()) ? 0 : -1;
  let n = 0;
  while (days.has(day(now, back).getTime())) { n++; back--; }
  return n;
}

/** Weeks in a row that reached the goal. This week does not break it until it is over. */
export function weekStreak(list: Workout[], now: Date, goal: number): number {
  const met = (back: number) => total(since(list, weekOf(now, back), weekOf(now, back + 1)), "minutes") >= goal;
  let back = met(0) ? 0 : -1;
  let n = 0;
  while (n < 1000 && met(back)) { n++; back--; }
  return n;
}

export interface Bucket { from: Date; name: string; walk: number; run: number; other: number; count: number }
const yearOf = (t: number | Date, add = 0) => new Date(new Date(t).getFullYear() + add, 0, 1);
/** One bucket per day, week, month or year, oldest first. "bpm" is an average, the others are sums. */
export function buckets(list: Workout[], now: Date, span: Span, measure: Measure): Bucket[] {
  const [count, start] = span === "days" ? [28, day] as const : span === "weeks" ? [12, weekOf] as const : span === "months" ? [12, monthOf] as const
    : [Math.min(15, Math.max(3, now.getFullYear() - new Date(list.reduce((n, w) => Math.min(n, w.at), now.getTime())).getFullYear() + 1)), yearOf] as const;
  return Array.from({ length: count }, (_, i) => {
    const from = start(now, i - count + 1);
    const inside = since(list, from, start(now, i - count + 2));
    const value = (kind: Kind) => {
      const part = inside.filter((w) => kindOf(w) === kind && w[measure]);
      const sum = part.reduce((n, w) => n + (w[measure] ?? 0), 0);
      return measure === "bpm" && part.length ? Math.round(sum / part.length) : Math.round(sum * 100) / 100;
    };
    const name = span === "years" ? String(from.getFullYear()) : span === "months" ? from.toLocaleDateString(undefined, { month: "long", year: "numeric" })
      : (span === "weeks" ? "Week of " : "") + from.toLocaleDateString(undefined, { month: "short", day: "numeric" });
    return { from, name, walk: value("walk"), run: value("run"), other: value("other"), count: inside.length };
  });
}

/** One true, useful sentence about how things are going. */
export function cheer(list: Workout[], now: Date, goal: number): { title: string; text: string } {
  const done = total(thisWeek(list, now), "minutes");
  const before = total(lastWeek(list, now), "minutes");
  const streak = dayStreak(list, now);
  const today = since(list, day(now)).length > 0;
  if (!list.length) return { title: "Day one", text: "Your first workout starts the count" };
  if (done >= goal) return { title: "Goal reached", text: done > goal ? `${done - goal} min past it this week` : "Right on the number" };
  if (!today && streak >= 2) return { title: `Make it ${streak + 1} days`, text: "Any workout today keeps the streak" };
  if (goal - done <= 30) return { title: "Almost there", text: `${goal - done} min left this week` };
  if (before && done > before) return { title: "Ahead of last week", text: `Up ${done - before} min already` };
  if (today) return { title: "Today is done", text: `${goal - done} min left this week` };
  return { title: "Ready when you are", text: `${goal - done} min left this week` };
}

export function duration(seconds: number) {
  const two = (n: number) => String(n).padStart(2, "0");
  const hours = Math.floor(seconds / 3600);
  return (hours ? hours + ":" : "") + two(Math.floor(seconds / 60) % 60) + ":" + two(seconds % 60);
}
