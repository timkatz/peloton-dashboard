import { expect, test } from "bun:test";
import { mkdtempSync, readFileSync, existsSync, rmSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { Remember } from "./remember";

const url = "https://companion.test";
const request = (cookie="", origin=url) => new Request(url+"/api/music/remember", {
  method:"POST", headers:{origin,host:"companion.test","sec-fetch-site":"same-origin",cookie}});
const grant = {action:"enable",tablet:"t",person:"p",id:"a".repeat(32),refresh:"fixture-refresh"};
const yes = () => true;
const tick = () => Bun.sleep(10);

test("owner cookie, opt-in encryption, restart, rotation, one-shot commands and deletion",async()=>{
  const dir = mkdtempSync(join(tmpdir(),"remember-"));
  try {
    const calls:string[] = [];
    let valid = true;
    const open = () => new Remember(dir,join(dir,"keys"),(t,p)=>valid && t==="t" && p==="p", async (path,opts)=>{
      calls.push(opts.method+" "+path);
      if (path.includes("api/token")) return Response.json({access_token:"fixture-access",refresh_token:"rotated",expires_in:3600});
      return Response.json({item:{type:"track",name:"Fixture",artists:[],external_urls:{spotify:"https://open.spotify.com/track/test"}}, is_playing:true});
    });
    let relay = open();
    expect(relay.manage(request("","https://other.test"),grant,yes).status).toBe(403);
    expect(relay.manage(request(),grant,yes).status).toBe(403);
    const cookie = relay.manage(request(),{action:"status"},yes).headers.get("set-cookie")!.split(";")[0]!;
    const manage = (action:string) => relay.manage(request(cookie),{action},yes);
    expect(relay.manage(request(cookie),grant,()=>false).status).toBe(403);
    expect(await relay.manage(request(cookie),grant,yes).json()).toMatchObject({tablet:"t"});
    expect(await relay.manage(request(),{action:"remove"},yes).json()).toEqual({occupied:true});
    const file = join(dir,"grant");
    expect(readFileSync(file).toString()).not.toContain("fixture-refresh");
    relay=open();
    expect(relay.tablet("t",{person:"x"})).toEqual({});
    expect(relay.tablet("x",{person:"p"})).toEqual({});
    expect(calls.length).toBe(0);
    const poll = (action?:string,revision?:string) => relay.tablet("t",{person:"p",action,revision});
    poll(); poll(); await tick();
    const song = poll();
    expect(song.song?.title).toBe("Fixture");
    expect(calls.length).toBe(2);
    expect(readFileSync(file).toString()).not.toContain("rotated");
    expect(await manage("status").text()).not.toContain("rotated");
    poll("next",song.revision);
    expect(poll("next",song.revision)).toEqual({rejected:true});
    await tick();
    expect(calls.filter(c=>c.endsWith("/next")).length).toBe(1);
    manage("remove");
    expect(existsSync(file)).toBe(false);
    relay.manage(request(cookie),grant,yes);
    valid=false;
    relay.reconcile();
    expect(open().owns("t")).toBe(false);
  } finally { rmSync(dir,{recursive:true,force:true}); }
});

test("quota stops automatic reads even after restart",async()=>{
  const dir = mkdtempSync(join(tmpdir(),"remember-"));
  try {
    let hits=0;
    const open=()=>new Remember(dir,join(dir,"keys"),yes,async()=>{
      hits++;
      return Response.json({error:{reason:"QUOTA_EXCEEDED"}},{status:429,headers:{"Retry-After":"1"}});
    });
    const relay=open();
    const cookie=relay.manage(request(),{action:"status"},yes).headers.get("set-cookie")!.split(";")[0]!;
    relay.manage(request(cookie),grant,yes);
    relay.tablet("t",{person:"p"});
    await tick();
    const restored=open();
    expect((await restored.manage(request(cookie),{action:"status"},yes).json()).note).toContain("quota");
    expect(restored.tablet("t",{person:"p"}).active).toBe(false);
    expect(hits).toBe(1);
  } finally { rmSync(dir,{recursive:true,force:true}); }
});
