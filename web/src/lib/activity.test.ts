import { expect, test } from "bun:test";
import { workoutMetrics, buckets, cheer, dayStreak, duration, thisWeek, total, weekStreak, type Workout } from "./activity";

const now = new Date(2026, 11, 31, 12); // a Thursday
const ago = (days: number, minutes = 30, mode: Workout["mode"] = "walk"): Workout => ({ at: new Date(2026, 11, 31 - days, 9).getTime(), mode, minutes, bpm: 100 + days });

test("a day streak survives until today is over, and a gap ends it", () => {
  expect(dayStreak([], now)).toBe(0);
  expect(dayStreak([ago(0), ago(1), ago(2)], now)).toBe(3);
  expect(dayStreak([ago(1), ago(2)], now)).toBe(2);
  expect(dayStreak([ago(2), ago(3)], now)).toBe(0);
  expect(dayStreak([ago(0), ago(0), ago(2)], now)).toBe(1);
});
test("day streaks count across a clock change", () => {
  const march = new Date(2026, 2, 10, 12);
  const list = [10, 9, 8, 7, 6].map((d) => ({ at: new Date(2026, 2, d, 7).getTime(), mode: "walk" as const, minutes: 20 }));
  expect(dayStreak(list, march)).toBe(5);
});
test("a week starts on Monday", () => {
  expect(total(thisWeek([ago(0), ago(3), ago(4)], now), "minutes")).toBe(60);
});
test("week streaks need the goal, and this week may still be open", () => {
  expect(weekStreak([ago(4, 150), ago(11, 150)], now, 150)).toBe(2);
  expect(weekStreak([ago(0, 150), ago(4, 150)], now, 150)).toBe(2);
  expect(weekStreak([ago(4, 149)], now, 150)).toBe(0);
});
test("buckets end today, split walks from runs, and average heart rate", () => {
  const b = buckets([ago(0, 30), ago(0, 20, "run"), ago(27, 10)], now, "days", "minutes");
  expect(b.length).toBe(28);
  expect([b[27]!.walk, b[27]!.run, b[0]!.walk]).toEqual([30, 20, 10]);
  expect(buckets([ago(0), ago(1), ago(2)], now, "weeks", "bpm")[11]!.walk).toBe(101);
  expect(buckets([ago(40)], now, "months", "minutes")[10]!.walk).toBe(30);
});
test("the message is about the real numbers", () => {
  expect(cheer([], now, 150).title).toBe("Day one");
  expect(cheer([ago(0, 160)], now, 150).text).toBe("10 min past it this week");
  expect(cheer([ago(1), ago(2)], now, 150).title).toBe("Make it 3 days");
});
test("other kinds are counted apart, and all years are shown", () => {
  const list = [ago(0, 30, "workout"), ago(0, 20), { ...ago(0, 45, "run"), at: new Date(2021, 5, 1).getTime() }];
  const today = buckets(list, now, "days", "minutes")[27]!;
  expect([today.walk, today.run, today.other]).toEqual([20, 0, 30]);
  const years = buckets(list, now, "years", "minutes");
  expect(years.map((b) => b.name)).toEqual(["2021", "2022", "2023", "2024", "2025", "2026"]);
  expect(years[0]!.run).toBe(45);
});

test("lap times preserve seconds across the hour", () => {
  expect(duration(9)).toBe("00:09");
  expect(duration(3599)).toBe("59:59");
  expect(duration(3605)).toBe("1:00:05");
});


test("Peloton averages are distinct from recorded peaks", () => {
  const more = { from: "peloton", mph: 4.8, incline: 1.5, peak_grade: 4 };
  expect(workoutMetrics({ ...ago(1), more })).toBe("Avg · 4.8 mph · 1.5%");
  expect(workoutMetrics({ ...ago(1), more: { from: "peloton", incline: 0 } })).toBe("Avg · 0.0%");
  expect(workoutMetrics({ ...ago(1), more: { peak_mph: 5, peak_grade: 4 } })).toBe("Peaks · 5.0 mph · 4.0%");
  expect(workoutMetrics({ ...ago(1), mode: "workout", more })).toBe("");
});
