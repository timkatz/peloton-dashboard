import { expect, test } from "bun:test";
import { ViewRelay } from "./view";
import { FRAME_MS, MAX_FRAME, VIEW_MS, viewCode, viewKeys, sealFrame, openFrame } from "../shared/view";

async function scenario() {
  let time = 100;
  const relay = new ViewRelay(() => time);
  const tablet = "test";
  const sender = await viewKeys();
  const { publicKey } = await viewKeys();
  const { viewer } = await (await relay.viewer("request", { tablet, publicKey }, () => true)).json();
  const join = { code: await viewCode(publicKey), publicKey: sender.publicKey };
  const poll = (action = "poll") => relay.viewer(action, { tablet, viewer }, () => true);
  return { tablet, relay, join, poll, advance: (ms: number) => time += ms };
}

test("wrong tablet cannot claim a view and stale frames disappear", async () => {
  const { tablet, relay, join, poll, advance } = await scenario();
  expect(relay.tablet("join", "other", join).status).toBe(410);
  const { writer } = await relay.tablet("join", tablet, join).json();
  expect(writer).toBeTruthy();
  expect(relay.tablet("frame", tablet, { writer, frame: "X".repeat(MAX_FRAME+1) }).status).toBe(410);
  expect(relay.tablet("frame", tablet, { writer, frame: "A".repeat(60) }).ok).toBe(true);
  advance(FRAME_MS);
  expect((await poll()).status).toBe(410);
});

test("expiry covers abandoned, waiting and actively updating sessions", async () => {
  const unused = await scenario();
  unused.advance(12_000);
  expect((await unused.poll()).status).toBe(410);
  const waiting = await scenario();
  for (let i = 0; i < 9; i++) { await waiting.poll(); waiting.advance(10_000); }
  expect(waiting.relay.tablet("join", waiting.tablet, waiting.join).status).toBe(410);
  const { relay, tablet, join, poll, advance } = await scenario();
  const { writer } = await relay.tablet("join", tablet, join).json();
  for (let ms = 0; ms < VIEW_MS; ms += 3000) {
    expect(relay.tablet("frame", tablet, { writer, frame: "A".repeat(60) }).ok).toBe(true);
    expect((await poll()).ok).toBe(true);
    advance(3000);
  }
  expect((await poll()).status).toBe(410);
});

test("either side can end a session, old writes cannot revive it", async () => {
  for (const side of ["tablet", "viewer"]) {
    const { relay, tablet, join, poll } = await scenario();
    const { writer } = await relay.tablet("join", tablet, join).json();
    if (side === "tablet") relay.tablet("end", tablet, { writer });
    else await poll("end");
    expect((await poll()).status).toBe(410);
    expect(relay.tablet("frame", tablet, { writer, frame: "A".repeat(60) }).status).toBe(410);
  }
});

test("a different viewer cannot decode the frame", async () => {
  const a = await viewKeys(), b = await viewKeys(), other = await viewKeys();
  const frame = await sealFrame(await a.shared(b.publicKey), btoa("example"));
  await expect(openFrame(await other.shared(a.publicKey), frame)).rejects.toThrow();
});
