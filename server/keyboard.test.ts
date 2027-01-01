import { expect, test } from "bun:test";
import { fieldReceiver, FIELD_MS, sealField, validTarget } from "../shared/keyboard";
import { KeyboardRelay } from "./keyboard";

async function fixture() {
  const receiver = await fieldReceiver("spotify", "accounts.spotify.com", "password");
  const { target, code } = receiver;
  let now = 0;
  const relay = new KeyboardRelay(() => now);
  const open = () => relay.tablet("request", "tablet", target, () => true);
  const { id } = await (await open()).json();
  const poll = (tablet = "tablet") => relay.tablet("poll", tablet, { id }, () => true);
  const browser = (body = {}, action = "lookup") => relay.browser(action, { site: target.site, code, ...body });
  return { relay, browser, poll, receiver, target, code, expire: () => now += FIELD_MS };
}

test("a single field crosses the paired relay only as ciphertext", async () => {
  const { browser, receiver, poll, code } = await fixture();
  const lookup = browser();
  expect(lookup.headers.get("cache-control")).toBe("no-store");
  const target = await lookup.json();
  const value = 'test-💜-"<>&';
  const letter = await sealField(target, code, value);
  expect(letter.box.length).toEqual((await sealField(target, code, "x")).box.length);
  expect(JSON.stringify(letter)).not.toContain(value);
  expect((await poll("other")).status).toBe(410);
  expect(browser({ ...letter, box: "invalid" }, "send").ok).toBeFalse();
  expect(browser(letter, "send").ok).toBeTrue();
  expect(browser(letter, "send").ok).toBeFalse();
  const answer = await (await poll()).json();
  expect(await receiver.open(answer.letter)).toEqual(value);
  expect((await poll()).status).toBe(410);
  await expect(receiver.open(answer.letter)).rejects.toThrow();
});

test("code authenticates the service, key, domain and type before encryption", async () => {
  const { browser, code, target, receiver } = await fixture();
  const other = await fieldReceiver("spotify", "accounts.spotify.com", "password");
  expect(validTarget({ ...target, host: "accounts.spotify.com.example" })).toBeFalse();
  expect(browser({ site: "plex" }).ok).toBeFalse();
  expect(browser({ code: "wrong" }).ok).toBeFalse();
  for (const unverified of [other.target, { ...target, host: "open.spotify.com" }, { ...target, kind: "account" as const }])
    await expect(sealField(unverified, code, "sample")).rejects.toThrow();
  for (const bad of ["", "x\n", "x".repeat(257)]) await expect(sealField(target, code, bad)).rejects.toThrow();
  const letter = await sealField(target, code, "sample");
  await expect(other.open(letter)).rejects.toThrow();
  await expect(receiver.open({ ...letter, box: (letter.box.startsWith("a") ? "b" : "a") + letter.box.slice(1) })).rejects.toThrow();
});

test("expiry, unpairing and failed guesses close access", async () => {
  const a = await fixture();
  a.expire();
  expect(a.browser().ok).toBeFalse();
  expect((await a.poll()).ok).toBeFalse();
  const b = await fixture();
  b.relay.forget("tablet");
  expect(b.browser().ok).toBeFalse();
  const c = await fixture();
  for (let i = 0; i < 10; i++) expect(c.browser({ code: "" }).status).toBe(410);
  expect(c.browser().status).toBe(429);
});
