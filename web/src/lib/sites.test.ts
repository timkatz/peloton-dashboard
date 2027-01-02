import {expect, test} from "bun:test";
import {dockTarget, normalizeDock, LANDSCAPE, MOBILE_VIEWTUBE, YOUTUBE} from "./sites";

test("YouTube prefers only the landscape client, including with both installed", () => {
  const apps = [{id:MOBILE_VIEWTUBE}];
  expect(dockTarget(YOUTUBE, apps)).toBe(YOUTUBE);
  apps.push({id:LANDSCAPE});
  expect(dockTarget(YOUTUBE, apps)).toBe(LANDSCAPE);
  expect(dockTarget(YOUTUBE, [])).toBe(YOUTUBE);
});

test("existing native pins collapse into a single portable YouTube shortcut", () => {
  expect(normalizeDock(["first",MOBILE_VIEWTUBE,"last",YOUTUBE,LANDSCAPE])).toEqual(["first",YOUTUBE,"last"]);
  expect(normalizeDock([LANDSCAPE])).toEqual([YOUTUBE]);
  expect(normalizeDock(["first","last"])).toEqual(["first","last"]);
});
