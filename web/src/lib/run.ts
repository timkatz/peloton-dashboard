type Point = { at:number; mph?:number; grade?:number; miles?:number; zone?:number; gap?:boolean };
export function newRun(max:number) {
  return {max, points:[] as Point[], zones:[0,0,0,0,0], splits:[] as (number|null)[], crossing:0 as number|null, interrupted:false};
}
type Run = ReturnType<typeof newRun>;
export function zone(max:number,bpm?:number) {
  if (!max || !bpm || bpm <= 0 || !Number.isFinite(bpm)) return;
  return 1 + [60,70,80,90].filter(p => bpm*100 >= max*p).length;
}
export function sample(run:Run,at:number,{mph,grade,miles}:Omit<Point,"at">,bpm?:number) {
  const prev = run.points.at(-1);
  if (prev && at <= prev.at) return;
  const gap = run.interrupted || !!prev && at-prev.at>2;
  const z = zone(run.max,bpm);
  if (!gap && prev?.zone && z) run.zones[prev.zone-1]! += at-prev.at;
  // Estimate crossing time only between consecutive observations. Preserve
  // missing mile markers so later splits keep their correct mile numbers.
  if (miles != null && Number.isFinite(miles) && miles >= 0 && miles < 1000) {
    const mile = Math.floor(miles);
    if (mile > run.splits.length && run.splits.length < 32) {
      while (run.splits.length < Math.min(32,mile-1)) run.splits.push(null);
      if (mile <= 32) {
        const t = !gap && prev?.miles != null && prev.miles >= mile-1 && prev.miles < mile
          ? Math.round(prev.at + (at-prev.at)*(mile-prev.miles)/(miles-prev.miles)) : null;
        run.splits.push(t != null && run.crossing != null && t>run.crossing ? t-run.crossing : null);
        run.crossing = t;
      }
    }
  }
  run.points.push({at,mph,grade,miles,zone:z,gap});
  run.interrupted = false;
  while (run.points[0]!.at <= at-120) run.points.shift();
}
export function summary(run:Run) {
  const result:Record<string,string|number> = {};
  if (run.zones.some(Boolean)) {
    result.zone_seconds = run.zones.join(",");
    result.zone_max = run.max;
  }
  if (run.splits.some(Boolean)) result.mile_splits = run.splits.join(",").slice(0,200).replace(/,$/,"");
  return result;
}
