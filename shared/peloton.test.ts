import { expect, test } from "bun:test";
import { readHistory, rows, when, withoutDoubles } from "./peloton";
import { empty, parse } from "./sync";

const HEAD = "Workout Timestamp,Live/On-Demand,Instructor Name,Length (minutes),Fitness Discipline,Type,Title,Class Timestamp,Total Output,Avg. Watts,Avg. Resistance,Avg. Cadence (RPM),Avg. Speed (mph),Distance (mi),Calories Burned,Avg. Heartrate,Avg. Incline,Avg. Pace (min/mi)";
const FILE = [HEAD,
  '2026-03-14 09:26 (EST),On Demand,A. Coach,30,Cycling,Pop,"30 min ""Hits"", Ride",2026-01-01 08:00 (EST),210,117,42%,81,18.6,9.31,320,141.52,,',
  "2026-03-13 18:00 (-05),On Demand,,20,Walking,Hikes,20 min Hike,,,,,,3.0,1.0,150,110,5.5,20:00",
  "2026-03-13 18:00 (-05),,,None,Running,Just Run,Just Run,,,,,,6.0,2.0,,,1.0,10:00",
  "2026-03-12 07:00 (UTC),On Demand,,10,Strength,Core,10 min Core,,,,,,,,55,,,",
  "nonsense,,,30,Running,,,,,,,,,,,,,"].join("\r\n");

test("cells may hold commas, quotes and line breaks", () => {
  expect(rows('a,"b, ""c""\nd"\r\n\r\n1,2')).toEqual([["a", 'b, "c"\nd'], ["1", "2"]]);
});
test("times know their zone", () => {
  expect(when("2026-03-14 09:26 (EST)")).toBe(Date.UTC(2026, 2, 14, 14, 26));
  expect(when("2026-03-14 09:26 (-05)")).toBe(Date.UTC(2026, 2, 14, 14, 26));
  expect(when("2026-07-01 09:00 (+0530)")).toBe(Date.UTC(2026, 6, 1, 3, 30));
  expect(when("2026-07-01 09:00")).toBe(new Date(2026, 6, 1, 9).getTime());
  expect(when("soon")).toBeNaN();
});
test("a Peloton file becomes workouts, and nothing in it is lost on the way to the server", () => {
  const { workouts, skipped } = readHistory(FILE);
  expect(skipped).toBe(1);
  expect(workouts.map((w) => [w.mode, w.minutes, w.miles, w.bpm])).toEqual([["workout", 10, undefined, undefined], ["walk", 20, 1, 110], ["run", 20, 2, undefined], ["workout", 30, 9.31, 142]]);
  expect(workouts[3]!.more).toMatchObject({ from: "peloton", title: '30 min "Hits", Ride', kind: "Cycling", output_kj: 210, resistance: 42, mph: 18.6, calories: 320 });
  expect(new Set(workouts.map((w) => w.at)).size).toBe(4);
  expect(readHistory(FILE)).toEqual({ workouts, skipped });
  const sent = { ...empty(), workouts: workouts.map((w) => ({ ...w, person: "me" })) };
  expect(JSON.parse(JSON.stringify(parse(JSON.parse(JSON.stringify(sent)))))).toEqual(JSON.parse(JSON.stringify(sent)));
});
test("kilometers become miles, and other files are refused", () => {
  const km = readHistory("Workout Timestamp,Length (minutes),Fitness Discipline,Avg. Speed (kph),Distance (km)\n2026-01-01 08:00 (UTC),30,Running,10,5").workouts[0]!;
  expect([km.miles, km.more!.mph]).toEqual([3.11, 6.2]);
  expect(() => readHistory("a,b\n1,2")).toThrow();
});
test("a workout the dashboard timed itself is not added twice, but classes back to back are kept", () => {
  const { workouts } = readHistory(FILE), at = workouts[1]!.at;
  expect(withoutDoubles(workouts, [{ person: "me", at: at + 120_000, mode: "walk", minutes: 20 }]).length).toBe(2);
  expect(withoutDoubles(workouts, workouts.map((w) => ({ ...w, person: "me" }))).length).toBe(4);
});
