import { expect, test } from "bun:test";
import { MusicRelay } from "./music";

const link = { owner: "a".repeat(64), person: "a" };
const track = { title:"Example", artist:"Test", url:"https://open.spotify.com/track/fixture", playing:true, image:"https://i.scdn.co/image/fixture" };

test("music relay is scoped, filtered, short-lived and delivers each command at most once", () => {
  const r = new MusicRelay();
  const now = 100000;
  const publish = { ...link, song:{ ...track, privateField:"ignored" } };
  expect(r.browser("t", link, now)?.watching).toBe(false);
  r.browser("t", publish, now);
  expect(r.browser("t", { ...link, owner:"b".repeat(64) }, now)).toBeNull();
  expect(r.tablet("t", { person:"b" }, now)).toEqual({});
  expect(r.tablet("other", { person:"a" }, now)).toEqual({});
  const state = r.tablet("t", { person:"a" }, now);
  expect(state.song).toEqual(track);
  const cmd = { person:"a", revision:state.revision, action:"next" };
  expect(r.tablet("t", {...cmd, action:"unknown"}, now).rejected).toBe(true);
  expect(r.tablet("t", cmd, now).pending).toBe(true);
  expect(r.tablet("t", cmd, now).rejected).toBe(true);
  r.browser("t", publish, now+1);
  expect(r.browser("t", link, now+2)?.action).toBe("next");
  expect(r.browser("t", link, now)?.action).toBeUndefined();
  expect(r.tablet("t", {person:"a"}, now+15003)).toEqual({});
});

test("music relay drops stale requests, unsafe links and forgotten sessions", () => {
  const r = new MusicRelay();
  r.browser("t", {...link,song:{...track,image:"https://invalid.example/"}}, 1);
  const state = r.tablet("t", {person:"a"}, 2);
  expect(state.song?.image).toBe("");
  r.tablet("t",{person:"a",action:"play",revision:state.revision}, 3);
  expect(r.browser("t", link, 5000)?.action).toBeUndefined();
  r.browser("t", {...link,song:{...track,url:"https://invalid.example/"}}, 5001);
  expect(r.tablet("t",{person:"a"}, 5002).song).toBeNull();
  r.forget("t");
  expect(r.tablet("t",{person:"a"}, 5003)).toEqual({});
});
