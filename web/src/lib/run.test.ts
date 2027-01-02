import {expect,test} from "bun:test";
import {newRun, sample, summary, zone} from "./run";
test("observed splits interpolate, skip missing crossings and resume",()=>{
  const r=newRun(0);
  for(const [at,miles] of [[600,.999],[602,1.001],[1300,2.1],[1800,2.999],[1802,3.001],[2400,3.999],[2402,4.001]] as const) sample(r,at,{miles});
  expect(summary(r)).toEqual({mile_splits:"601,,,600"});
  expect(r.points.length).toBe(2);
});
test("zones exclude pauses, missing pulse, gaps and duplicate ticks",()=>{
  expect(zone(0,150)).toBeUndefined();
  expect([119,120,140,160,180].map(n=>zone(200,n))).toEqual([1,2,3,4,5]);
  const r=newRun(200);
  for(const t of [1,2,2,10]) sample(r,t,{},120);
  r.interrupted=true;
  sample(r,11,{},120);
  sample(r,12,{});
  sample(r,13,{},140);
  expect(summary(r)).toEqual({zone_seconds:"0,1,0,0,0",zone_max:200});
});
