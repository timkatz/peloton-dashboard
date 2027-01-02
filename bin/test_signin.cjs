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
    await tablet.evaluate(() => {
      window.Native.openApp = id => window.opened = id;
      window.Native.openSite = url => window.opened = url;
    });
    const plex = tablet.locator(".dock").getByRole("button", { name: "Plex", exact: true });
    const youtube = tablet.locator(".dock").getByRole("button", {name:"YouTube",exact:true});
    await youtube.click();
    assert.equal(await tablet.evaluate(() => window.opened), "https://www.youtube.com/");
    await plex.click();
    assert.equal(await tablet.evaluate(() => window.opened), "https://app.plex.tv/desktop/");
    await tablet.evaluate(() => {
      window.initialApps = window.Native.apps;
      window.Native.apps = () => JSON.stringify([...JSON.parse(window.initialApps()), {id:"com.edde746.plezy",name:"Plezy"},{id:"dev.local.viewtubelandscape",name:"ViewTube Landscape"},{id:"io.github.aleixrodriala.arc",name:"ViewTube"}]);
      window.dashAway(false);
    });
    await plex.click();
    assert.equal(await tablet.evaluate(() => window.opened), "com.edde746.plezy");
    await tablet.getByRole("button",{name:"All apps",exact:true}).click();
    await tablet.getByRole("button",{name:"Plex Web",exact:true}).click();
    assert.equal(await tablet.evaluate(() => window.opened), "https://app.plex.tv/desktop/");
    await youtube.click();
    assert.equal(await tablet.evaluate(() => window.opened), "dev.local.viewtubelandscape");
    await tablet.getByRole("button",{name:"All apps",exact:true}).click();
    assert.equal(await tablet.getByRole("button",{name:"ViewTube",exact:true}).count(),0);
    await tablet.getByRole("button",{name:"YouTube Web",exact:true}).click();
    assert.equal(await tablet.evaluate(() => window.opened), "https://www.youtube.com/");
    await tablet.evaluate(() => { window.Native.apps = window.initialApps; window.dashAway(false); });
    console.log("Plex dock native launch and web fallback passed.");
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
    await page.getByLabel("Stride code").fill(await tablet.evaluate(() => window.pairCode));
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
    await tablet.evaluate(() => {
      window.received = window.pairCode = "";
      void window.startKeyboard(2, "plex", "app.plex.tv", "account");
    });
    await tablet.waitForFunction(() => window.pairCode?.length === 10);
    const scan = companion + "/#keyboard/plex/" + await tablet.evaluate(() => window.pairCode);
    const phone = await context.newPage();
    phone.setDefaultTimeout(6000);
    await phone.setViewportSize({width:320,height:700});
    await phone.goto(scan);
    const email = phone.getByLabel("Email or username for app.plex.tv");
    await email.waitFor();
    assert.equal(phone.url(), companion + "/");
    assert.ok(await phone.evaluate(() => document.querySelector("main").scrollWidth <= innerWidth));
    if (process.env.STRIDE_DEMO_DIR) await phone.screenshot({path:path.join(process.env.STRIDE_DEMO_DIR,"qr-phone.png")});
    await email.fill(sample);
    await phone.getByRole("button",{name:"Send to tablet"}).click();
    await phone.getByText(/Tap Insert/).waitFor();
    await tablet.waitForFunction(s => window.received === s, sample);
    await phone.goto(scan);
    await phone.getByText(/Couldn’t connect/).waitFor();
    await phone.close();
    console.log("QR field lookup, fragment removal, encrypted delivery and replay rejection passed.");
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
    const focused = await page.evaluate(source => {
      const begin = (0,eval)(source);
      const field = document.createElement("input");
      field.placeholder = "Email or username";
      document.body.append(field);
      const before = begin("fixture", location.origin);
      field.focus();
      const ready = begin("fixture", location.origin);
      field.blur();
      field.autocomplete = "one-time-code";
      field.focus();
      return [before, ready, begin("fixture", location.origin)];
    }, script);
    assert.deepEqual(focused, [false, true, false]);
    // Intercept all Plex traffic. Only the embedded, same-origin form may receive input.
    await page.route("https://app.plex.tv/**", route => route.fulfill({
      contentType:"text/html", body:new URL(route.request().url()).pathname === "/form"
        ? '<input type="email"><input type="password">'
        : '<iframe src="/form"></iframe><iframe src="https://form.test/"></iframe>'
    }));
    await page.goto("https://app.plex.tv/");
    const embedded = page.frameLocator("iframe").first();
    for (const type of ["email", "password"]) {
      const input = embedded.locator("input[type=" + type + "]");
      await input.focus();
      const kind = await page.evaluate(async ([source, value]) => {
        if (!(0,eval)(source)("fixture",location.origin)) return "missing";
        const {port1,port2} = new MessageChannel();
        const result = new Promise(resolve => { port1.onmessage = e => resolve(e.data); });
        window.postMessage("fixture", location.origin, [port2]);
        const kind = await result;
        port1.postMessage(value);
        return kind;
      }, [script, sample]);
      assert.equal(kind, type === "email" ? "account" : "password");
      await page.waitForFunction(({type, sample}) =>
        document.querySelector("iframe").contentDocument.querySelector("input[type="+type+"]").value === sample,
        {type, sample});
    }
    await page.frameLocator("iframe").last().locator("input[type=password]").focus();
    assert.equal(await page.evaluate(source => (0,eval)(source)("fixture",location.origin), script), false);
    await page.goto(companion + "/#apps");
    await click("Sign in to Plex");
    await page.getByText(/the email sign-in option/).waitFor();
    assert.equal(await page.locator(".signin a").count(), 0);
    await shot("plex-help");
    await click("Sign in to Netflix");
    assert.equal(await page.locator(".signin a").count(), 0);
    await click("Sign in to Spotify");
    await page.getByText("Connect Spotify for playback controls", {exact:false}).click();
    await page.setViewportSize({width:375,height:812});
    await page.getByText("Have a TV activation code?").click();
    assert.deepEqual(await page.locator("details a.item").evaluateAll(links => links.map(a => a.href)),
      ["https://plex.tv/link","https://www.netflix.com/tv2","https://www.hulu.com/activate","https://www.disneyplus.com/begin","https://www.hbomax.com/signin"]);
    await page.getByText("Have a TV activation code?").click();
    const client = page.getByLabel("Public Client ID");
    await page.evaluate(() => { Object.defineProperty(navigator, "clipboard", {value:{writeText: async text => { window.copied = text; }}}); });
    await click("Copy redirect URI");
    assert.equal(await page.evaluate(() => window.copied), companion + "/");
    await page.waitForTimeout(400);
    await shot("spotify-register");
    await client.fill("a".repeat(32));
    await shot("spotify-setup");
    let challenge, invalid = true, exchanges = 0;
    const commands = [];
    let reads = 0, limitedAt = 0;
    await page.route("https://accounts.spotify.com/authorize**", route => {
      const q = new URL(route.request().url()).searchParams;
      assert.equal(q.get("redirect_uri"), companion + "/");
      assert.equal(q.get("code_challenge_method"), "S256");
      assert.equal(q.get("scope"),"user-read-currently-playing user-modify-playback-state");
      challenge = q.get("code_challenge");
      const state = invalid ? "wrong" : q.get("state");
      return route.fulfill({status:302, headers:{location:companion + "/?code=fixture&state=" + state}});
    });
    await page.route("https://accounts.spotify.com/api/token", route => {
      const body = new URLSearchParams(route.request().postData());
      assert.ok(!body.has("client_secret"));
      if (++exchanges === 1) {
        assert.equal(require("node:crypto").createHash("sha256").update(body.get("code_verifier")).digest("base64url"), challenge);
        return route.fulfill({json:{access_token:"short-lived",refresh_token:"fixture-refresh",expires_in:1}});
      }
      assert.equal(body.get("refresh_token"),"fixture-refresh");
      return route.fulfill({json:{access_token:"fixture-access",expires_in:3600}});
    });
    await page.route("https://api.spotify.com/**", route => {
      const r = route.request();
      assert.equal(r.headers().authorization,"Bearer fixture-access");
      const action = new URL(r.url()).pathname.split("/").pop();
      if (action === "currently-playing" && ++reads === 1) {
        limitedAt = Date.now();
        return route.fulfill({status:429,headers:{"Access-Control-Expose-Headers":"Retry-After","Retry-After":"1"}, json:{error:{status:429}}});
      }
      if (action === "currently-playing") return route.fulfill({json:{item:{name:"Demo track",artists:[{name:"Example artist"}],album:{images:[{url:"https://i.scdn.co/image/fixture",width:300}]},type:"track",external_urls:{spotify:"https://open.spotify.com/track/fixture"}},is_playing:true}});
      commands.push([action,r.method()]);
      return route.fulfill({status:204});
    });
    await click("Connect Spotify");
    await page.getByText(/didn’t match this tab/).waitFor();
    assert.equal(exchanges, 0);
    invalid = false;
    await click("Connect Spotify");
    await page.getByText("Playing · Demo track").waitFor();
    assert.equal(exchanges,2);
    assert.ok(Date.now()-limitedAt >= 990);
    await click("Refresh");
    await page.getByText("Playing · Demo track").waitFor();
    assert.equal(reads,2);
    assert.equal(page.url(),companion + "/");
    assert.ok(await page.evaluate(() => !JSON.stringify(localStorage).includes("fixture-") && document.documentElement.scrollWidth <= innerWidth));
    await page.waitForTimeout(400);
    await shot("spotify-controls");
    assert.equal(await page.locator(".accounts [role=status] a").getAttribute("href"),"https://open.spotify.com/track/fixture");
    for (const name of ["Next","Pause","Play","Previous"]) {
      await page.getByRole("button",{ name: new RegExp("^"+name+"$","i") }).click();
      await page.getByText("Playing · Demo track").waitFor();
    }
    assert.deepEqual(commands,[["next","POST"],["pause","PUT"],["play","PUT"],["previous","POST"]]);
    await tablet.route("https://i.scdn.co/image/fixture", route => route.fulfill({
      contentType:"image/svg+xml",body:'<svg xmlns="http://www.w3.org/2000/svg" width="300" height="300"><rect width="300" height="300" fill="#154066"/><circle cx="150" cy="120" r="72" fill="#ffbf65"/><path d="M0 240L110 160L180 210L300 140V300H0Z" fill="#36ba88"/></svg>'
    }));
    await click("Add widget and share");
    await tablet.reload();
    const card = tablet.locator(".tile.spotify");
    await card.getByText("Example artist").waitFor({timeout:22000});
    await tablet.waitForFunction(() => document.querySelector(".spotify .cover")?.naturalWidth > 0);
    if (process.env.STRIDE_DEMO_DIR) await tablet.screenshot({path:path.join(process.env.STRIDE_DEMO_DIR,"music-widget.png")});
    await card.getByRole("button",{name:"Spotify pause"}).click();
    assert.ok(await card.getByRole("button",{name:"Spotify pause"}).isDisabled());
    await page.waitForTimeout(3000);
    assert.deepEqual(commands.slice(4), [["pause","PUT"]]);
    await click("Stop sharing");
    await card.getByText("Share from Connected Accounts").waitFor({timeout:8500});
    assert.ok(!(await (await fetch(companion+"/api/all")).text()).includes("Example artist"));
    const automatic = page.getByRole("checkbox",{name:/Keep sharing past/});
    assert.equal(await automatic.isChecked(), false);
    await automatic.check();
    await click("Share with tablet");
    await card.getByText("Example artist").waitFor({timeout:22000});
    await page.reload();
    await page.getByText("Spotify sharing · Apps").waitFor();
    await page.evaluate(() => { location.hash = "accounts"; });
    await page.getByText(/Sharing while this tab stays open/).waitFor();
    await card.getByText("Example artist").waitFor({timeout:22000});
    await click("Stop sharing");
    assert.equal(await page.evaluate(() => sessionStorage.getItem("stride.music.resume")),null);
    await card.getByText("Share from Connected Accounts").waitFor({timeout:8500});
    assert.equal(commands.length,5);
    let quotaCalls = 0;
    await page.route("https://api.spotify.com/v1/me/player/next", route => {
      quotaCalls++;
      return route.fulfill({status:429, headers:{"Access-Control-Expose-Headers":"Retry-After","Retry-After":"90"}, json:{error:{reason:"QUOTA_EXCEEDED"}}});
    });
    for (let n=0; n<2; n++) {
      await page.getByRole("button",{name:/^next$/i}).click();
      await page.getByText(/Spotify quota exhausted/).waitFor();
    }
    assert.equal(quotaCalls,1);
    await page.route("https://api.spotify.com/v1/me/player/play", route => route.fulfill({status:403,json:{error:{status:403}}}));
    await page.getByRole("button",{name:/^play$/i}).click();
    await page.getByText(/app owner has Premium/).waitFor();
    await click("Disconnect");
    assert.ok(await page.evaluate(() => !JSON.stringify(sessionStorage).includes("fixture-")));
    assert.ok(!JSON.stringify(await (await fetch(companion+"/api/all")).json()).includes("fixture-"));
    console.log("Spotify PKCE, invalid state, renewal, controls, local disconnect and Netflix mobile guidance passed.");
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
