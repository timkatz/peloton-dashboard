// Run from the repo root after both web builds with Node, Playwright, Chromium and JDK 17+.
// The tablet bridge is synthetic. All traffic is restricted to the test companion.
const { chromium } = require("playwright");
const { execFileSync, spawn } = require("node:child_process");
const { once } = require("node:events");
const fs = require("node:fs");
const path = require("node:path");
const os = require("node:os");
const assert = require("node:assert/strict");

async function test() {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), "stride-view-"));
  const server = spawn("bun", ["--no-env-file", "server/index.ts"], {
    env: { PATH: process.env.PATH, STRIDE_LOOPBACK_ONLY: "1", PORT: "0", TABLET_PORT: "0",
      BACKUP_DIR: path.join(dir, "backups"), DATA_DIR: dir, WEB_DIR: path.resolve("dist-companion") },
  });
  let browser;
  try {
    const ports = await new Promise((resolve, reject) => {
      const timeout = setTimeout(() => reject(Error("Server start timeout")), 5000);
      server.on("error", reject);
      server.stdout.on("data", chunk => {
        const m = /page on (\d+), tablets on (\d+)/.exec(chunk.toString());
        if (m) { clearTimeout(timeout); resolve(m.slice(1)); }
      });
    });
    const [page, tablet] = ports.map(p => "http://127.0.0.1:" + p);
    const post = async (url, body) => (await fetch(url, {
      method: "POST", headers: { "content-type": "application/json" }, body: JSON.stringify(body),
    })).json();
    const { code } = await post(page + "/api/code", {});
    const { key } = await post(tablet + "/pair", { code, name: "Demo" });
    browser = await chromium.launch({ headless: true, executablePath: process.env.CHROMIUM_PATH });
    const context = await browser.newContext({ viewport: { width: 1300, height: 825 }, serviceWorkers: "block" });
    context.setDefaultTimeout(7000);
    const assets = path.resolve("app/src/main/assets/web");
    await context.route("**/*", route => {
      const url = new URL(route.request().url());
      if (url.origin === page) return route.continue();
      if (url.origin === "https://dash.local") {
        const file = path.resolve(assets, "." + url.pathname);
        if (file.startsWith(assets + path.sep) && fs.existsSync(file)) return route.fulfill({ path: file });
      }
      return route.abort();
    });
    const dash = await context.newPage(), viewer = await context.newPage();
    const errors = [];
    for (const p of [dash, viewer]) p.on("pageerror", e => errors.push(e.message));
    let delayJoin;
    await dash.exposeFunction("localPost", async (url, credential, body) => {
      assert.equal(new URL(url).origin, tablet);
      const res = await fetch(url, {
        method: "POST", redirect: "error", body,
        headers: { authorization: "Bearer " + credential, "content-type": "application/json" },
      });
      if (new URL(url).pathname === "/view/join" && delayJoin) await delayJoin;
      return [res.status, await res.text()];
    });
    await dash.addInitScript(({ url, key }) => {
      localStorage.setItem("companion", JSON.stringify({ url, key }));
      window.counter = 0;
      window.telemetry = { state: "waiting" };
      window.closedPreview = false;
      window.Native = new Proxy({
        machine: () => "tread", apps: () => "[]", heart: () => '{"state":"off","found":{}}',
        readings: () => JSON.stringify(window.recorder || {}), audio: () => '{"open":false}', bluetooth: () => '{"on":false,"devices":[]}',
        prismReadings: () => JSON.stringify(window.prism || {}),
        readAfferFree: enabled => { window.afferEnabled = enabled; },
        afferFreeReadings: () => JSON.stringify(window.afferEnabled ?
          { state: "connected", mph: 2.4, grade: 1.5 } : { state: "off" }),
        startLiveMetrics: id => { (window.liveStarts ??= []).push(id); },
        collectionState: () => "off",
        workoutBar: (id, show) => { window.visibleBar = show; },
        watchMovement: on => { window.watching = on; },
        claimMovement: id => {
          if (!window.watching || !window.recorder?.motionAgoMs) return false;
          window.watching = false;
          window.claimed = id;
          return true;
        },
        recordMetrics: () => { window.autoOn = false; },
        recordAutomatic: (id, on) => { window.autoOn = on; },
        justRunStatus: () => JSON.stringify(window.justRun || { enabled: false, connected: false }),
        treadTelemetry: () => JSON.stringify(window.telemetry),
        closeTreadTelemetry: () => { window.closedPreview = true; },
        post: (id, url, key, body) => window.localPost(url, key, body)
          .then(([status, text]) => window.dashReply(id, status, text)),
        dashboardFrame(id) {
          window.counter++;
          const canvas = document.createElement("canvas");
          canvas.width = 960;
          canvas.height = 540;
          canvas.getContext("2d").fillText("Synthetic dashboard " + window.counter, 80, 160);
          window.dashFrame(id, canvas.toDataURL("image/jpeg").split(",")[1]);
        },
      }, { get: (o, k) => k in o ? o[k] : () => {} });
    }, { url: tablet, key });

    const button = (p, name) => p.getByRole("button", { name, exact: true });
    const openSettings = async () => {
      await button(dash, "Settings").click();
      await button(dash, "Companion").click();
    };
    await dash.goto("https://dash.local/index.html");
    await viewer.goto(page);
    await button(viewer, "Settings").click();
    await button(viewer, "Tablets").click();
    const count = () => dash.evaluate(() => window.counter);
    const consent = async () => {
      const before = await count();
      await button(viewer, "View dashboard").click();
      const digits = (await viewer.locator("dialog strong").textContent()).replace(/\s/g, "");
      assert.match(digits, /^\d{10}$/);
      await dash.getByLabel("Viewing code").fill(digits);
      await dash.getByLabel("Viewing code").press("Enter");
      assert.equal(await count(), before);
      await button(dash, "Share for 2 minutes").click();
    };
    const connected = async () => {
      await dash.locator(".sharing").waitFor();
      await viewer.waitForFunction(() => document.querySelector("dialog img")?.naturalWidth === 960);
    };
    const stopped = async () => {
      await dash.locator(".sharing").waitFor({ state: "detached" });
      await viewer.getByText("Dashboard view ended.").waitFor();
      assert.equal(await viewer.locator("dialog img").count(), 0);
      await button(viewer, "Close").click();
    };

    // A late server reply must not activate sharing after the user leaves Settings.
    await openSettings();
    let release;
    delayJoin = new Promise(resolve => { release = resolve; });
    await consent();
    await viewer.getByText("Waiting for the dashboard…").waitFor();
    await button(dash, "Done").click();
    release();
    await stopped();
    assert.equal(await count(), 0);

    await openSettings();
    await consent();
    await connected();
    const src = await viewer.locator("dialog img").getAttribute("src");
    await viewer.waitForFunction(first => {
      const img = document.querySelector("dialog img");
      return img?.naturalWidth === 960 && img.src !== first;
    }, src);
    await viewer.setViewportSize({ width: 375, height: 740 });
    assert(await viewer.locator("dialog").evaluate(el => el.scrollWidth <= el.clientWidth));
    await viewer.setViewportSize({ width: 1300, height: 825 });
    await dash.locator(".sharing").click();
    await stopped();

    await openSettings();
    await consent();
    await connected();
    await dash.evaluate(() => window.dashShareLost());
    await stopped();

    await openSettings();
    await consent();
    await connected();
    await button(viewer, "End view").click();
    await dash.locator(".sharing").waitFor({ state: "detached" });
    assert.equal(await viewer.locator("dialog img").count(), 0);

    // The preview can receive single fields outside a workout, but it is
    // never shared by the dashboard viewer and cannot establish key state.
    await openSettings();
    await consent();
    await connected();
    await button(dash, "Settings").click();
    await stopped();
    await button(dash, "Tablet").click();
    const panel = dash.getByRole("region", { name: "Tread telemetry" });
    await panel.getByText("Waiting for Peloton’s service").waitFor();
    await panel.getByText(/Dashes mean no data/).waitFor();
    await dash.evaluate(() => {
      window.justRun = { connected: true, enabled: true, display: { speed: "2 mph", distance: "1 mi", age: 1 } };
    });
    await dash.getByText(/2 mph · 1 mi/).waitFor();
    assert.equal(await panel.getByText(/2 mph/).count(), 0);
    await dash.evaluate(() => {
      window.justRun = { connected: true, enabled: true, display: { incline: "0%", distance: "1 mi", age: 2 } };
    });
    await dash.getByText(/0% requested incline · 1 mi/).waitFor();
    assert.equal(await dash.getByText(/2 mph · 1 mi/).count(), 0);
    await dash.evaluate(() => {
      window.justRun = { connected: true, enabled: true, keyNotice: { event: "removal", age: 4 } };
    });
    await dash.getByText("Peloton announced key removal · 4s ago").waitFor();
    assert.equal(await dash.getByText(/Last Just Run display/).count(), 0);
    await dash.evaluate(() => { window.justRun.keyNotice = { event: "reattachment", age: 1 }; });
    await dash.getByText("Peloton announced key reattachment · 1s ago").waitFor();
    assert.equal(await dash.getByText(/Peloton announced key removal/).count(), 0);
    assert.equal(await panel.getByText("Unknown", { exact: true }).count(), 1);
    assert.equal(await panel.getByText(/Peloton announced/).count(), 0);
    await dash.evaluate(() => { window.justRun = { connected: true, enabled: false }; });
    await dash.getByText("Connected · reading off").waitFor();
    await dash.getByText(/event registration could not be verified/).waitFor();
    await dash.evaluate(() => {
      window.justRun.registration = { windows: true, viewIds: false, announcements: false };
    });
    await dash.getByText("Registered without field IDs").waitFor();
    await dash.getByText("Not registered", { exact: true }).waitFor();
    await dash.evaluate(() => {
      window.justRun.registration = { windows: true, viewIds: true, announcements: true };
    });
    await dash.getByText("Registered with field IDs").waitFor();
    await dash.getByText("Registered", { exact: true }).waitFor();
    assert.equal(await panel.getByText("Unknown", { exact: true }).count(), 1);
    assert.equal(await panel.getByText("—", { exact: true }).count(), 2);
    assert.equal(await dash.getByText(/Peloton announced/).count(), 0);
    assert.equal(await dash.getByText(/Last Just Run display/).count(), 0);
    await dash.evaluate(() => { window.telemetry = { state: "listening" }; });
    await panel.getByText("Connected · waiting for readings").waitFor();
    assert.equal(await panel.getByText("—", { exact: true }).count(), 2);
    await dash.evaluate(() => { window.telemetry = { state: "received", mph: 3, grade: 6, ageMs: 1200 }; });
    await panel.getByText("3.0 mph").waitFor();
    await panel.getByText("6.0%").waitFor();
    await dash.evaluate(() => { window.telemetry = { state: "received", grade: 0, ageMs: 0 }; });
    await panel.getByText("0.0%", { exact: true }).waitFor();
    assert.equal(await panel.getByText("3.0 mph").count(), 0);
    await dash.evaluate(() => { window.telemetry = { state: "expired" }; });
    await panel.getByText("Last reading expired").waitFor();
    await panel.getByText(/No update in the last five seconds/).waitFor();
    assert.equal(await panel.getByText("—", { exact: true }).count(), 2);
    await panel.getByText("Unknown", { exact: true }).waitFor();
    await button(dash, "Done").click();
    await dash.waitForFunction(() => window.closedPreview);

    // Synthetic timer only. A shared workout view must hide reader observations.
    await openSettings();
    await consent();
    await connected();
    await dash.evaluate(() => {
      window.justRun = { connected: true, enabled: true, display: { speed: "4 mph", incline: "2%", age: 3 },
        keyNotice: { event: "removal", age: 5 } };
    });
    await dash.getByText("Starts the timer").waitFor();
    await dash.locator(".feature .go").click();
    assert.equal(await dash.evaluate(() => window.liveStarts?.length ?? 0), 0);
    await dash.getByText("Just Run data hidden while sharing").waitFor();
    assert.equal(await button(dash, "Read AfferFree").count(), 0);
    assert.equal(await dash.getByText(/Peloton announced|4 mph/).count(), 0);
    await dash.locator(".sharing").click();
    await stopped();
    await dash.getByText(/Peloton announced key removal · 5s ago · Current key status unknown/).waitFor();
    assert.equal(await dash.getByText("4 mph · 2% requested incline").count(),0);
    await dash.getByRole("button", {name:/Data sources/}).click();
    await dash.getByText("4 mph · 2% requested incline").waitFor();
    await dash.getByText(/Speed may be a target/).waitFor();
    assert.ok(!await dash.evaluate(() => window.afferEnabled));
    await dash.evaluate(() => { window.prism = { mph: 6.5, grade: 3 }; });
    await dash.getByText("Prism · Safety key unknown").waitFor();
    await dash.locator(".run .stats b").filter({ hasText: /^6[.]5$/ }).waitFor();
    await dash.locator(".run .stats b").filter({ hasText: /^3[.]0$/ }).waitFor();
    assert.ok(!await dash.evaluate(() => window.afferEnabled));
    await dash.evaluate(() => { window.prism = {}; });
    await dash.getByText("Prism · Safety key unknown").waitFor({ state: "detached" });
    await button(dash, "Read AfferFree").click();
    await dash.getByText("AfferFree · Safety key unknown").waitFor();
    await dash.locator(".run .stats b").filter({ hasText: /^2[.]4$/ }).waitFor();
    await dash.locator(".run .stats b").filter({ hasText: /^1[.]5$/ }).waitFor();
    await dash.getByRole("region", { name: "Workout details" }).getByRole("button", { name: "Pause timer" }).click();
    assert.equal(await dash.getByText(/Peloton announced|4 mph/).count(), 0);
    await dash.waitForFunction(() => window.afferEnabled === false);
    const finish = () => dash.getByRole("region", { name: "Workout details" }).getByRole("button", { name: "Finish", exact: true }).click();
    const lastSaved = () => dash.evaluate(() => JSON.parse(localStorage.getItem("history")).at(-1));
    await finish();
    await button(dash, "Save").click();
    const displayOnly = await lastSaved();
    assert.deepEqual(Object.keys(displayOnly).sort(), ["at", "minutes", "mode"]);

    // Replay the Java recorder through the tablet bridge. Display values,
    // target fields (12 mph, 10%), missing mileage and key notices must not
    // overwrite the observed peaks or create distance across gaps.
    const frames = execFileSync("bin/simulate-tread", ["-"], { encoding: "utf8", input: [
      "0 begin", "100 sample 3 1 0 unknown", "4100 sample 5 6 0.01 out",
      "5100 sample 9 8 - in", "6100 sample 1 1 0.25 unknown", "6200 finish",
    ].join("\n") }).trim().split("\n").map(line => JSON.parse(line));
    await dash.evaluate(stats => { window.recorder = stats; }, frames.at(-1).readings);
    await dash.getByText("Timer + live metrics").waitFor();
    await dash.locator(".feature .go").click();
    assert.deepEqual(await dash.evaluate(() => window.liveStarts), [await dash.evaluate(() => JSON.parse(localStorage.session).started)]);
    await button(dash, "Show Stride stats").click();
    await dash.getByText(/Peloton controls its own bar/).waitFor();
    assert.equal(await dash.evaluate(() => window.visibleBar), true);
    await button(dash, "Hide Stride stats").click();
    assert.equal(await dash.evaluate(() => window.visibleBar), false);
    assert.equal(await dash.getByText("4 mph · 2% requested incline").count(),0);
    await dash.getByRole("button", {name:/Data sources/}).click();
    await dash.getByText("4 mph · 2% requested incline").waitFor();
    await finish();
    await dash.getByText(/Observed peaks · 5.0 mph · 6.0% incline · Incomplete feed/).waitFor();
    await button(dash, "Save").click();
    const recorded = await lastSaved();
    assert.equal(recorded.miles, 0.01);
    assert.deepEqual(recorded.more, { peak_mph: 5, peak_grade: 6, tread_miles: 0.01, partial: 1 });
    assert.deepEqual(Object.keys(recorded).sort(), ["at", "miles", "minutes", "mode", "more"]);
    await button(dash, "Timer only").click();
    assert.equal(await dash.evaluate(() => window.liveStarts.length), 1);
    await finish();
    await button(dash, "Don't save").click();
    // Auto record is a one-session choice. Feed the actual JVM output to
    // the synthetic bridge. Waiting cannot manufacture a one-minute entry.
    const auto = execFileSync("bin/simulate-tread", ["-"], { encoding: "utf8", input: [
      "0 auto", "100 sample 3 1 0 unknown", "4100 sample 3 1 0 unknown", "8100 sample 3 1 0.01 unknown",
      "128101 tick",
    ].join("\n") }).trim().split("\n").map(line => JSON.parse(line).readings);
    const feed = index => dash.evaluate(stats => { window.recorder = stats; }, auto[index]);
    await feed(2);
    await button(dash, "Auto record").click();
    await dash.getByText("Auto record · Waiting for distance").waitFor();
    assert.equal(await dash.evaluate(() => window.autoOn), true);
    assert.equal(await dash.evaluate(() => window.liveStarts.length), 1);
    await finish();
    await dash.getByText(/Less than a second/).waitFor();
    assert.equal(await button(dash, "Save").count(), 0);
    await button(dash, "Don't save").click();
    assert.deepEqual(await lastSaved(), recorded);
    await button(dash, "Auto record").click();
    await button(dash, "Show Stride stats").click();
    await button(dash, "Use manual timer").click();
    await dash.getByText("Elapsed time", { exact: true }).waitFor();
    assert.equal(await dash.evaluate(() => window.visibleBar), false);
    assert.equal(await dash.evaluate(() => JSON.parse(localStorage.session).auto), false);
    await finish();
    await button(dash, "Don't save").click();
    await button(dash, "Auto record").click();
    await button(dash, "Show Stride stats").click();
    await dash.waitForFunction(() => window.visibleBar);
    await feed(3);
    await dash.getByText("Auto recording", { exact: true }).last().waitFor();
    await dash.waitForFunction(() => JSON.parse(localStorage.session).saved === 8000);
    if (process.env.STRIDE_DEMO_DIR) await dash.screenshot({ path: path.join(process.env.STRIDE_DEMO_DIR, "auto-record.png") });
    await feed(4);
    await dash.waitForFunction(() => !window.autoOn && !window.visibleBar);
    await finish();
    await button(dash, "Save").click();
    const automatic = await lastSaved();
    assert.equal(automatic.miles, 0.01);
    assert.equal(automatic.more.peak_mph, 3);
    assert.equal(automatic.more.peak_grade, 1);
    assert.equal(automatic.more.partial, 1);
    assert.equal(automatic.bpm, undefined);
    await feed(3);
    await button(dash, "Auto record").click();
    await dash.waitForFunction(() => JSON.parse(localStorage.session).saved === 8000);
    await dash.reload();
    await dash.waitForFunction(() => window.autoOn === false);
    assert.equal(await dash.evaluate(() => JSON.parse(localStorage.session).saved), 8000);
    await button(dash, "Workout details").click();
    await dash.getByText("Timer paused", { exact: true }).waitFor();
    await finish();
    await button(dash, "Don't save").click();
    await testHandsFree(dash, page);
    await viewer.goto(page);
    await viewer.getByText(/^Hands-free · /).first().waitFor();
    await button(viewer, "Settings").click();
    await button(viewer, "Recording").click();
    const recording = viewer.getByRole("switch", { name: "Hands-free recording" });
    assert.equal(await recording.getAttribute("aria-checked"), "true");
    if (process.env.STRIDE_DEMO_DIR) await viewer.screenshot({ path: path.join(process.env.STRIDE_DEMO_DIR, "recording-setting.png") });
    await recording.click();
    await dash.waitForFunction(() => !window.watching && JSON.parse(localStorage.dash).handsFree === false, undefined, { timeout: 18000 });
    await recording.click();
    await dash.waitForFunction(() => window.watching && JSON.parse(localStorage.dash).handsFree === true, undefined, { timeout: 18000 });
    assert.ok(!await dash.evaluate(() => window.liveStarts || JSON.parse(localStorage.session).active));
    console.log("Companion recording switch synced both ways while idle.");
    assert.deepEqual(errors, []);
    console.log("Passed viewer checks, private telemetry preview and synthetic recorder-to-history checks.");
  } finally {
    if (browser) await browser.close();
    if (server.exitCode === null && server.pid) {
      const exited = once(server, "exit");
      server.kill();
      await exited;
    }
    fs.rmSync(dir, { recursive: true, force: true });
  }
}
async function testHandsFree(dash, page) {
  const frames = execFileSync("bin/simulate-tread", ["-"], {encoding:"utf8",input:[
    "0 watch", "190000 sample 0 1 2 unknown", "191000 sample 3 2 2 unknown",
    "195000 sample 3 2 2.004 unknown", "195001 claim", "196000 sample 0 2 2.004 unknown",
    "198000 sample 0 2 2.004 unknown", "315000 tick"
  ].join("\n")}).trim().split("\n").map(line=>JSON.parse(line).readings);
  const feed = stats => dash.evaluate(s => { window.recorder=s; }, stats);
  const count = () => dash.evaluate(()=>JSON.parse(localStorage.history || "[]").length);
  const before = await count();
  await dash.goto("https://dash.local/index.html?settings=profile");
  const toggle = dash.getByRole("switch",{name:"Hands-free recording"});
  assert.equal(await toggle.getAttribute("aria-checked"),"false");
  await toggle.click();
  assert.ok(!await dash.evaluate(()=>window.watching));
  await dash.getByRole("button",{name:"Done",exact:true}).click();
  await dash.waitForFunction(()=>window.watching);
  await dash.goto("https://dash.local/index.html");
  await dash.waitForFunction(()=>window.watching);
  await feed(frames[1]);
  await dash.getByText("Hands-free · Ready").waitFor();
  assert.equal(await count(),before);
  assert.ok(!await dash.evaluate(()=>window.claimed));
  await feed(frames[3]);
  await dash.waitForFunction(()=>window.claimed && window.autoOn);
  assert.ok(!await dash.evaluate(()=>window.liveStarts));
  await feed(frames[6]);
  await dash.getByText(/Saves after two minutes/).waitFor();
  assert.equal(await count(),before);
  await feed(frames[7]);
  await dash.getByText(/saved · View activity/).waitFor();
  assert.equal(await count(),before+1);
  const entry=await dash.evaluate(()=>JSON.parse(localStorage.history).at(-1));
  assert.equal(entry.at,await dash.evaluate(()=>window.claimed));
  assert.equal(entry.more.active_seconds,4);
  assert.equal(entry.more.peak_grade,2);
  assert.equal(entry.miles,.004);
  assert.equal(entry.bpm,undefined);
  await dash.waitForFunction(()=>window.watching && !JSON.parse(localStorage.session).active);
  await dash.waitForTimeout(2600);
  const synced=await (await fetch(page+"/api/all")).json();
  assert.equal(synced.workouts.filter(w=>w.more?.from==="hands-free" && w.at===entry.at).length,1);
  assert.ok(synced.settings.some(s=>s.person==="me" && s.key==="handsFree" && s.value===true));
  // A broken feed while moving must not trigger a silent save.
  await feed(frames[3]);
  await dash.waitForFunction(()=>window.autoOn);
  await feed({...frames[7],confirmedRest:false});
  await dash.getByText(/Observed peaks/).waitFor();
  assert.equal(await count(),before+1);
  await dash.getByRole("button",{name:"Don't save"}).click();
  assert.ok(!await dash.evaluate(()=>window.liveStarts));
  console.log("Hands-free opt-in, detection, auto-save, sync, rearming and missing-stop review passed.");
}
test().catch(e => { console.error(e.message.slice(0, 350)); process.exitCode = 1; });
