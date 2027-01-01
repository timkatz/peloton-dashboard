// Local integration check. Disposable companion, simulated bridge, synthetic sign-in page.
const { chromium } = require("playwright");
const assert = require("node:assert/strict");
const { spawn } = require("node:child_process");
const fs = require("node:fs"), path = require("node:path"), os = require("node:os");
const { once } = require("node:events");
const sample = "fixture-only-🍊-<>&";
async function test() {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), "stride-signin-"));
  const server = spawn("bun", ["--no-env-file", "server/index.ts"], { env: {
    PATH: process.env.PATH, STRIDE_LOOPBACK_ONLY: "1", DATA_DIR: dir, PORT: "0", TABLET_PORT: "0",
  }, stdio: ["ignore", "pipe", "inherit"] });
  let browser;
  try {
    let line = "";
    while (!line.includes("tablets on ")) line += (await once(server.stdout, "data"))[0];
    const [, port, pairedPort] = /page on (\d+), tablets on (\d+)/.exec(String(line));
    const companion = "http://127.0.0.1:" + port, paired = "http://127.0.0.1:" + pairedPort;
    const post = (url, value) => fetch(url, {method:"POST",headers:{"content-type":"application/json"},body:JSON.stringify(value)}).then(r => r.json());
    const { code } = await post(companion + "/api/code", {});
    const { key } = await post(paired + "/pair", { code, name: "Demo tablet" });
    assert.ok(key);
    browser = await chromium.launch({ headless: true, executablePath: process.env.CHROMIUM_PATH });
    const context = await browser.newContext({ viewport: {width: 1280, height: 850}, serviceWorkers: "block" });
    const tablet = await context.newPage(), page = await context.newPage();
    const errors = [];
    for (const p of [tablet, page]) {
      p.setDefaultTimeout(5500);
      p.on("pageerror", e => errors.push(e.message));
    }
    await context.route("**/*", route => {
      const req = route.request(), url = new URL(req.url());
      if ((req.postData() || "").includes(sample)) errors.push("plaintext in request");
      if (url.origin === companion) return route.continue();
      if (url.origin === "https://tablet.test") {
        const root = path.resolve("app/src/main/assets/web"), file = path.resolve(root, "." + url.pathname);
        if (file.startsWith(root + path.sep) && fs.existsSync(file)) return route.fulfill({ path: file });
      }
      if (url.origin === "https://form.test") return route.fulfill({contentType:"text/html",body:'<input type="password"><input type="search">'});
      return route.abort();
    });
    await tablet.exposeFunction("bridgePost", async (url, token, body) => {
      assert.equal(new URL(url).origin, paired);
      assert.ok(!body.includes(sample));
      const res = await fetch(url, { method: "POST", headers: {authorization: "Bearer " + token, "content-type": "application/json"}, body });
      return [res.status, await res.text()];
    });
    await tablet.addInitScript(({key, paired}) => {
      if (location.host !== "tablet.test") return;
      localStorage.setItem("companion",JSON.stringify({key,url:paired}));
      window.Native = new Proxy({
        apps: () => JSON.stringify([{id:"com.peloton.activity",name:"Peloton"},{id:"org.mozilla.firefox",name:"Firefox"},{id:"com.netflix.mediaclient",name:"Netflix"}]),
        machine: () => "tread", readings: () => "{}", heart: () => '{"state":"off","found":{}}',
        audio: () => '{"open":false}', bluetooth: () => '{"devices":[]}', justRunStatus: () => '{}',
        keyboardCode: (id, c) => { window.pairCode = c; },
        keyboardField: (id, text) => { window.received = text; },
        post: async (id, url, auth, body) => window.dashReply(id, ...await window.bridgePost(url,auth,body))
      }, {get: (t,k) => t[k] || (()=>{})});
    }, {key, paired});
    await tablet.goto("https://tablet.test/index.html");
    await tablet.waitForFunction(() => !!window.startKeyboard);
    await tablet.evaluate(() => { window.dashAway(true); void window.startKeyboard(1, "spotify", "accounts.spotify.com", "password"); });
    await tablet.waitForFunction(() => window.pairCode?.length === 10);
    await page.goto(companion);
    const click = name => page.getByRole("button", {name, exact:true}).click();
    await click("Apps & sign-in");
    await page.locator(".dockrow").first().waitFor();
    await page.goto(companion + "/#apps");
    await page.reload();
    await page.goto(companion + "/#apps");
    await page.locator(".dockrow").first().waitFor();
    const rows = page.locator(".dockrow");
    assert.equal(await rows.count(), 7);
    const icons = await rows.locator("svg.icon image").evaluateAll(els => els.map(el => el.href.baseVal));
    assert.equal(new Set(icons).size, 7);
    assert.ok(icons.every(i => i.startsWith("/assets/") || i.startsWith("data:image/")));
    await page.evaluate(() => document.fonts.ready);
    await page.waitForTimeout(380);
    const shot = async name => {
      if (process.env.STRIDE_DEMO_DIR) await page.screenshot({path:path.join(process.env.STRIDE_DEMO_DIR, name + ".png")});
    };
    await shot("service-dock");
    await click("Sign in to Firefox");
    assert.equal(await page.locator(".signin a").getAttribute("href"), "https://firefox.com/pair");
    await click("Sign in to Peloton");
    assert.equal(await page.locator(".signin input").count(), 0);
    await click("Sign in to Spotify");
    await page.getByLabel("Tablet code").fill(await tablet.evaluate(() => window.pairCode));
    await click("Connect");
    const password = page.getByLabel("Password for accounts.spotify.com");
    assert.equal(await password.getAttribute("type"), "password");
    await shot("service-type");
    await password.fill(sample);
    await click("Send to tablet");
    await page.getByText(/Tap Insert/).waitFor();
    await tablet.waitForFunction(s => window.received === s, sample);
    for (const p of [tablet,page]) assert.ok(!await p.evaluate(v => JSON.stringify(localStorage).includes(v), sample));
    assert.ok(!(await (await fetch(companion + "/api/all")).text()).includes(sample));
    for (const width of [390,320,768]) {
      await page.setViewportSize({ width, height:844 });
      await page.locator(".signin").scrollIntoViewIfNeeded();
      const clipped = await page.locator(".pane,.dockrow,.signin").evaluateAll(nodes => nodes.some(n=>n.scrollWidth > n.clientWidth + 1));
      assert.ok(!clipped, "horizontal overflow at " + width);
      await shot("service-phone-" + width);
    }
    // Run the real field closure in an isolated mock origin with a transferred message port.
    await page.goto("https://form.test/");
    const script = fs.readFileSync("app/src/main/assets/field.js", "utf8");
    const result = await page.evaluate(async ([source, value]) => {
      const begin = (0,eval)(source), input = document.querySelector("input"), search = document.querySelector('[type=search]');
      const send = async (blur) => {
        input.focus(); input.value = "";
        if (!begin("request", location.origin)) throw new Error("no field");
        const {port1,port2} = new MessageChannel();
        const msg = new Promise(resolve => {port1.onmessage = e => resolve(e.data);});
        window.postMessage("request", location.origin, [port2]);
        if (await msg !== "password") throw new Error("bad field");
        if (blur) search.focus();
        port1.postMessage(value);
        await new Promise(resolve=>setTimeout(resolve,75));
        return input.value;
      };
      const accepted = await send(false), denied = await send(true);
      return [accepted === value, denied === "", !begin("request",location.origin)];
    }, [script, sample]);
    assert.deepEqual(result, [true,true,true]);
    assert.deepEqual(errors, []);
    console.log("Dock artwork, device links, encrypted keyboard, one-field delivery and focus loss passed.");
  } finally {
    await browser?.close();
    server.kill();
    if (server.exitCode === null && !server.signalCode) await once(server,"exit");
    fs.rmSync(dir, {recursive:true,force:true});
  }
}
test().catch(e => {console.error(e); process.exitCode = 1;});
