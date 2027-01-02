// Run after both web builds. Local files and synthetic profiles only.
const { chromium } = require("playwright");
const assert = require("node:assert/strict");
const path = require("node:path");
const fs = require("node:fs");

async function test() {
  const browser = await chromium.launch({ headless: true, executablePath: process.env.CHROMIUM_PATH });
  try {
    const context = await browser.newContext({ viewport: { width: 1280, height: 720 }, hasTouch:true,serviceWorkers: "block" });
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
    const today = new Date();
    today.setHours(12,0,0,0);
    for (let i=24;i>=0;i--) all.workouts.push({person:"Alex",at:+today-1000-i*86400000,mode:["walk","run","workout"][i%3],
      minutes:5+i,miles:i ? i/10 : .01,bpm:110,more:{title:"A scenic session along the lakeshore",peak_mph:3,peak_grade:2}});
    all.workouts.sort((a,b) => a.at-b.at);
    await page.setViewportSize({width:1795,height:993});
    await page.goto("https://companion.test/companion.html");
    await page.getByText(/0.01 mi/).first().waitFor();
    await page.waitForTimeout(550);
    await shot("overview");
    await page.getByText("Calendar",{exact:true}).click();
    await page.locator(".month button").nth(today.getDate()-1).click();
    assert.equal(await page.locator(".workout").count(),2);
    await shot("month");
    await page.setViewportSize({width:375,height:812});
    assert.ok(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth));
    await shot("small");
    await page.setViewportSize({width:1280,height:720});
    all.settings.push({person:"*", key:"apps", at:1, value:[{id:"com.edde746.plezy",name:"Plezy"},{id:"io.github.aleixrodriala.arc", name:"ViewTube"},{id:"dev.local.viewtubelandscape",name:"ViewTube Landscape"}]});
    await page.reload();
    await page.getByRole("button",{name:"Apps & sign-in",exact:true}).click();
    await page.getByRole("button",{name:"Sign in to Plex",exact:true}).click();
    await page.getByText("Show QR Code",{exact:true}).waitFor();
    assert.equal(await page.locator(".signin input,.signin a").count(),0);
    assert.equal(await page.getByRole("button",{name:"Add Plezy"}).count(),0);
    await page.getByRole("button",{name:"Sign in to YouTube",exact:true}).click();
    await page.getByText("Sign in with ViewTube Landscape",{exact:true}).waitFor();
    assert.equal(await page.locator(".signin input").count(),0);
    await page.locator(".catalog-toggle").click();
    await page.locator(".catalog input").fill("ViewTube");
    await page.locator(".catalog article").getByText("Installed",{exact:true}).waitFor();
    await page.setViewportSize({width:375,height:812});
    assert.ok(await page.locator(".catalog").evaluate(e => e.scrollWidth <= e.clientWidth+1));
    await page.setViewportSize({width:1280,height:720});
    await page.goto("https://tablet.test/index.html?settings=look");
    await page.getByRole("button",{name:/Nature/}).click();
    await page.getByText("Painted canyon",{exact:true}).click();
    await page.goto("https://tablet.test/index.html");
    assert.ok(await page.locator(".wp-canyon").count());
    const touch = await context.newCDPSession(page);
    async function drag(a,b) {
      const start = await a.boundingBox(), end = await b.boundingBox();
      const send = (type,box) => touch.send("Input.dispatchTouchEvent",{type,touchPoints:box?[{x:box.x+box.width/2,y:box.y+box.height/2}]:[]});
      await send("touchStart",start);
      await page.waitForTimeout(580);
      await send("touchMove",end);
      await page.waitForTimeout(120);
      await send("touchEnd");
      await page.waitForTimeout(230);
    }
    await drag(page.locator(".progress-card"),page.locator(".streak"));
    await page.locator(".editor").waitFor();
    assert.ok(await page.locator(".streak + .progress-card").count());
    await shot("editing");
    const dock = page.locator(".dock button");
    const first = await dock.first().getAttribute("aria-label");
    await drag(dock.first(),dock.nth(1));
    assert.equal(await dock.nth(1).getAttribute("aria-label"),first);
    await page.getByText("Done",{exact:true}).click();
    await page.reload();
    assert.equal("Unpin " + await dock.nth(1).getAttribute("aria-label"),first);
    await page.locator(".streak + .progress-card").waitFor();
    await page.getByText("Weather",{exact:true}).click();
    await page.getByText("Choose a town").waitFor();
    await page.evaluate(() => localStorage.setItem("dash",JSON.stringify({...JSON.parse(localStorage.getItem("dash")),place:{name:"Sample",latitude:0,longitude:0}})));
    const series = Array(8).fill(1);
    let fail = false;
    await page.route("https://api.open-meteo.com/**",r=>fail?r.abort():r.fulfill({json:{
      current:{temperature_2m:68,weather_code:0,time:"2026-03-01T09:00",wind_speed_10m:6,relative_humidity_2m:30,apparent_temperature:67},
      hourly:{time:series.map((_,i)=> "2026-03-01T"+(10+i)+":00"),temperature_2m:series.map((_,i)=>69+i),weather_code:series,precipitation_probability:series,is_day:series},
      daily:{time:series.slice(1).map((_,i)=> "2026-03-0"+(i+1)),temperature_2m_min:series.map(()=>55),temperature_2m_max:series.map(()=>79),weather_code:series,precipitation_probability_max:series}
    }}));
    await page.reload();
    await page.getByText(/68° Clear/).click();
    await page.locator(".hours").waitFor();
    assert.equal(await page.locator(".week div").count(),7);
    await page.waitForTimeout(400);
    await shot("forecast");
    fail=true;
    await page.getByText("Refresh",{exact:true}).click();
    await page.getByText("Offline · Last forecast",{exact:true}).waitFor();
    assert.deepEqual(errors,[]);
    console.log("Calendar, short distances, nested scenes, touch reordering, persistence and weather passed.");
  } finally { await browser.close(); }
}
test().catch(e => { console.error(e); process.exitCode = 1; });
