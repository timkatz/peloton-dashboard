// Run after both web builds. Local files and synthetic profiles only.
const { chromium } = require("playwright");
const assert = require("node:assert/strict");
const path = require("node:path");
const fs = require("node:fs");

async function test() {
  const browser = await chromium.launch({ headless: true, executablePath: process.env.CHROMIUM_PATH });
  try {
    const context = await browser.newContext({ viewport: { width: 1280, height: 720 }, serviceWorkers: "block" });
    const profiles = ["Alex", "Sam"].map((name, i) => ({ id: name, name, goal: 150, at: 1, streak: "days", avatar: i ? "art:comet" : "art:astro" }));
    const all = { people: profiles, workouts: profiles.map(({ id }, i) => ({ person: id, at: Date.now(), mode: "walk",
      minutes: i ? 47 : 28, miles: i ? 2.3 : 1.2 })), settings: [], tablets: [], removed: [], removedPeople: [], backups: { count: 1, trouble: false } };
    await context.route("**/*", route => {
      const url = new URL(route.request().url());
      if (!["https://tablet.test", "https://companion.test"].includes(url.origin)) return route.abort();
      if (url.pathname === "/api/all") return route.fulfill({ json: all });
      if (url.pathname === "/api/rev") return route.fulfill({ json: { rev: "test" } });
      const dir = path.resolve(url.host === "tablet.test" ? "app/src/main/assets/web" : "dist-companion");
      const file = path.resolve(dir, "." + url.pathname);
      if (!file.startsWith(dir + path.sep) || !fs.existsSync(file)) return route.abort();
      return route.fulfill({ path: file });
    });
    const page = await context.newPage();
    page.setDefaultTimeout(3500);
    const errors = [];
    page.on("pageerror", e => { errors.push(e.message); console.error(e.message); });
    const shot = async name => {
      if (!process.env.STRIDE_DEMO_DIR) return;
      await page.screenshot({ path: path.join(process.env.STRIDE_DEMO_DIR, name + ".png") });
    };
    const demo = async query => {
      await page.goto("https://tablet.test/index.html?demo&" + query);
      await page.locator(".sheet").waitFor();
      await page.evaluate(() => document.fonts.ready);
      await page.waitForTimeout(330);
    };
    const buttons = page.locator(".filters .segments").first().locator("button");
    const totals = page.locator(".stats .count");
    const running = () => page.evaluate(() => document.getAnimations().filter(a => a.playState === "running").length);
    await page.goto("https://tablet.test/index.html?demo");
    await page.getByRole("button", { name: /Scenic routes/ }).click();
    await page.getByRole("searchbox").fill("Paris");
    assert.equal(await page.locator(".card").count(), 1);
    await page.getByRole("button", { name: "Cities", exact: true }).click();
    await page.getByRole("button", { name: "Forests", exact: true }).click();
    await page.waitForTimeout(280);
    assert.equal(await page.locator(".card img").first().isVisible(), false);
    await page.locator(".library-head button").click();
    await page.locator(".modes button").last().click();
    await page.locator(".modes button").first().click();
    await page.waitForTimeout(260);
    assert.equal(await page.locator(".modes").getAttribute("data-mode"), "walk");
    await shot("home");
    await demo("activity");
    await shot("activity");
    const initial = await totals.allTextContents();
    await buttons.nth(1).click();
    const walks = await totals.allTextContents();
    assert.notDeepEqual(walks, initial);
    assert.ok(await page.locator(".stats .count i").evaluateAll(nodes => nodes.some(n => n.getAnimations().length > 0)));
    await buttons.nth(2).click();
    await buttons.nth(0).click();
    await page.waitForTimeout(310);
    assert.deepEqual(await totals.allTextContents(), initial);
    assert.equal(await buttons.first().getAttribute("aria-pressed"), "true");
    const slider = await page.locator(".filters .segments").first().evaluate(el => {
      const css = getComputedStyle(el, "::before");
      return [parseFloat(css.width), el.firstElementChild.offsetWidth, new DOMMatrix(css.transform).m41];
    });
    assert.ok(Math.abs(slider[0] - slider[1]) < 1 && slider[2] === 0);
    await page.emulateMedia({ reducedMotion: "reduce" });
    await buttons.nth(1).click();
    assert.deepEqual(await totals.allTextContents(), walks);
    assert.equal(await running(), 0);
    await page.emulateMedia({ reducedMotion: "no-preference" });
    for (const section of ["widgets", "dock"]) {
      await demo("settings=" + section);
      const rows = page.locator(".set .section").first().locator(".item");
      const names = () => rows.locator(":scope > span:first-child").allTextContents();
      const before = await names();
      assert.ok(before.length >= 2);
      await rows.nth(1).locator(".mini").first().click();
      await page.waitForTimeout(270);
      assert.deepEqual(await names(), [before[1], before[0], ...before.slice(2)]);
      await rows.first().locator(".remove").click();
      assert.equal(await rows.count(), before.length - 1);
      await page.getByRole("button", { name: "Add " + before[1], exact: true }).click();
      assert.deepEqual(await names(), [...before.slice(0, 1), ...before.slice(2), before[1]]);
      await page.waitForTimeout(250);
      const boxes = await rows.evaluateAll(rows => rows.map(r => r.getBoundingClientRect().y));
      assert.ok(boxes.every((y, i) => i === 0 || y - boxes[i-1] >= 44));
      await shot(section);
    }
    await demo("settings=standby");
    await page.getByRole("button", { name: "Art", exact: true }).click();
    const picker = page.locator(".picker").first();
    await picker.click();
    await page.waitForTimeout(200);
    await shot("menu");
    await page.keyboard.press("Escape");
    assert.equal(await picker.getAttribute("aria-expanded"), "false");
    await page.addInitScript(() => {
      if (location.host !== "tablet.test") return;
      let enabled = false;
      const check = new URLSearchParams(location.search).get("receipts");
      const empty = { registrations: 0, disconnects: 0, unreadable: 0, updates: 0, metrics: 0,
        pairs: 0, outcome: "off", treadMaps: 0, keyFieldMaps: 0 };
      window.Native = new Proxy({
        machine: () => "tread", apps: () => "[]", readings: () => JSON.stringify(window.primary || {}), audio: () => '{"open":false}',
        bluetooth: () => '{"devices":[]}', justRunStatus: () => '{"connected":true,"enabled":false}',
        treadTelemetry: () => JSON.stringify(window.telemetry || { state: "waiting" }),
        relayReport: () => JSON.stringify(check === "new" ? null : check === "silent" ?
          { ...empty, registrations: 1 } : { registrations: 2, disconnects: 1, updates: 5,
          metrics: 3, pairs: 2, unreadable: 1, outcome: "off", treadMaps: 3, keyFieldMaps: 0 }),
        treadReceipts: () => JSON.stringify(check === "new" ? null : check === "silent" ?
          { initial: "waiting", registrations: 0, disconnects: 0, failures: 0, seconds: 120,
            PAIR: 0, SINGLE: 0, INVALID: 0, MISSING_MAP: 0, UNREADABLE: 0, OTHER: 0, DEFAULTS: 0,
            treadMaps: 0, keyFieldMaps: 0 } : { initial: "listening", registrations: 0, disconnects: 1,
          failures: 0, seconds: 900, PAIR: 7, SINGLE: 2, INVALID: 0, MISSING_MAP: 1, UNREADABLE: 0, OTHER: 0, DEFAULTS: 0,
          treadMaps: 9, keyFieldMaps: 1 }),
        listenToPlugin: on => { window.relay = on ? { state: "listening" } : { state: "off" }; },
        pluginReadings: () => JSON.stringify(window.relay || { state: "off" }),
        heart: () => JSON.stringify({ state: enabled ? "live" : "off", bpm: 90, found: {} }),
        heartOn: on => { enabled = on; },
      }, { get: (target, key) => target[key] || (() => {}) });
    });
    await demo("settings=heart");
    const toggle = page.getByRole("switch");
    assert.equal(await toggle.getAttribute("aria-checked"), "false");
    await toggle.click();
    await page.locator('[role=switch][aria-checked=true]').waitFor();
    await page.waitForTimeout(1250);
    assert.ok(await toggle.evaluate(node => new DOMMatrix(getComputedStyle(node, "::after").transform).m41 > 18));
    await demo("settings=about&receipts=new");
    const telemetry = page.locator('[aria-label="Tread telemetry"]');
    const relayReport = page.locator('[aria-label="Last relay check"]');
    const report = page.locator('[aria-label="Background listener"]');
    assert.match(await telemetry.innerText(), /Waiting for Peloton’s service/);
    assert.deepEqual(await telemetry.locator(".metrics strong").allTextContents(), ["—", "—", "Unknown"]);
    assert.equal(await relayReport.count(), 0);
    assert.match(await report.innerText(), /No background report yet/);
    await page.evaluate(() => { window.telemetry = { state: "listening" }; });
    await telemetry.getByText("Connected · waiting for readings", { exact: true }).waitFor();
    assert.deepEqual(await telemetry.locator(".metrics strong").allTextContents(), ["—", "—", "Unknown"]);
    await page.evaluate(() => { window.telemetry = { state: "received", ageMs: 20, mph: 2, grade: 3 }; });
    await telemetry.getByText("2.0 mph", { exact: true }).waitFor();
    assert.deepEqual(await telemetry.locator(".metrics strong").allTextContents(), ["2.0 mph", "3.0%", "Unknown"]);
    await page.evaluate(() => { window.telemetry = { state: "expired" }; });
    await telemetry.getByText("Last reading expired", { exact: true }).waitFor();
    assert.deepEqual(await telemetry.locator(".metrics strong").allTextContents(), ["—", "—", "Unknown"]);
    assert.equal(await page.evaluate(() => window.relay), undefined);
    await demo("settings=about&receipts=silent");
    assert.match(await relayReport.innerText(), /connected but sent no messages/);
    assert.match(await report.innerText(), /No listener connection/);
    assert.equal(await page.getByText(/Possible safety-key field/).count(), 0);
    assert.equal(await page.evaluate(() => window.relay), undefined);
    await demo("settings=about");
    assert.match(await relayReport.innerText(), /2 of 3 metric updates/);
    await relayReport.locator("summary").click();
    assert.match(await relayReport.innerText(), /Unreadable messages 1/);
    assert.match(await relayReport.innerText(), /0 of 3 Tread messages/);
    assert.equal(await page.evaluate(() => window.relay), undefined);
    assert.match(await report.innerText(), /7 of 10 messages/);
    await report.locator("summary").click();
    assert.match(await report.innerText(), /Disconnects 1/);
    assert.match(await report.innerText(), /1 of 9 Tread messages.\s+Key position remains unknown/);
    await page.goto("https://tablet.test/index.html?demo");
    await page.getByRole("button", { name: /Start walk/ }).click();
    const run = page.locator(".run");
    const values = run.locator(".stats b");
    await page.evaluate(() => { window.primary = { mph: 3.4, grade: 4.5, miles: .87 }; });
    await run.locator(".speed b").filter({hasText:"3.4"}).waitFor();
    assert.deepEqual((await values.allTextContents()).slice(1), ["0.87","3.4","4.5"]);
    await run.getByText("Charts",{exact:true}).click();
    await run.locator(".charts strong").filter({hasText:"3.4 mph"}).waitFor();
    assert.equal(await run.locator(".charts svg path[stroke=currentColor][d^=M]").count(),2);
    await run.getByText("Gauges",{exact:true}).click();
    const sources = run.getByRole("button", { name: /Data sources/ });
    assert.equal(await sources.getAttribute("aria-expanded"), "false");
    assert.equal(await run.locator(".reader").count(), 0);
    await shot("gauges");
    await sources.click();
    await run.getByText(/Workout Services · Safety key unknown/).waitFor();
    await run.getByText("Just Run reader off").waitFor();
    await sources.click();
    assert.equal(await run.locator(".reader").count(), 0);
    await sources.click();
    await page.evaluate(() => { window.primary = {}; });
    await run.getByText(/No current readings/).waitFor();
    await run.getByText("Listen to relay").click();
    await run.getByText(/Relay connected/).waitFor();
    await page.evaluate(() => Object.assign(window.relay, { speed: 3, incline: 6, ageMs: 800 }));
    await run.getByText(/Peloton relay · Safety key unknown/).waitFor();
    assert.deepEqual((await values.allTextContents()).slice(1), ["—", "3.0", "6.0"]);
    for (const [width, height] of [[1280, 720], [1920, 1080]]) {
      await page.setViewportSize({ width, height });
      assert.ok(await run.evaluate(el => el.scrollWidth <= el.clientWidth && el.scrollHeight <= el.clientHeight + 1),
        "Workout panel clipped at " + width);
    }
    await page.setViewportSize({ width: 1280, height: 720 });
    await page.evaluate(() => window.dashAway(true));
    await page.waitForFunction(() => window.relay.state === "off");
    await page.evaluate(() => window.dashAway(false));
    await run.getByText("Listen to relay").waitFor();
    await page.waitForTimeout(610);
    assert.equal(await page.evaluate(() => window.relay.state), "off");
    assert.deepEqual((await values.allTextContents()).slice(2), ["—", "—"]);
    await run.getByText("Listen to relay").click();
    await page.evaluate(() => Object.assign(window.relay, { speed: 3, incline: 6, ageMs: 800 }));
    await run.getByText(/Peloton relay · Safety key unknown/).waitFor();
    await page.evaluate(() => { window.primary = { grade: 2 }; });
    await run.getByText(/Partial reading/).waitFor();
    assert.deepEqual((await values.allTextContents()).slice(2), ["—", "2.0"]);
    await page.evaluate(() => { window.primary = {}; window.relay.ageMs = 5001; });
    await run.getByText(/Waiting for a fresh pair/).waitFor();
    assert.deepEqual((await values.allTextContents()).slice(2), ["—", "—"]);
    await run.getByText("Pause timer").click();
    await page.waitForFunction(() => window.relay.state === "off");
    await page.goto("https://companion.test/companion.html");
    await page.locator(".goal .count").waitFor();
    await page.locator(".who").nth(1).click();
    await page.waitForTimeout(300);
    assert.deepEqual(await page.locator(".top .count").allTextContents(), ["47", "1", "2.3"]);
    await shot("companion");
    await page.setViewportSize({ width: 390, height: 844 });
    await page.locator(".seg").first().getByText("Runs").click();
    await page.waitForTimeout(300);
    assert.ok(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth));
    await shot("phone");
    for (const width of [760, 900, 1000, 1280]) {
      await page.setViewportSize({ width, height: 640 });
      const clipped = await page.locator(".seg button").evaluateAll(nodes => nodes.filter(b => b.scrollWidth > b.clientWidth + 1).map(b => b.textContent));
      assert.deepEqual(clipped, [], "filters at " + width + "px: " + clipped.join(", "));
    }
    assert.deepEqual(errors, []);
    console.log("Activity, motion, reordering, menus, empty/silent/populated Tread reports, relay and companion profiles passed.");
  } finally { await browser.close(); }
}
test().catch(e => { console.error(e); process.exitCode = 1; });
