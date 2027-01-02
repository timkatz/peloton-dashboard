// One opt-in relay. Only a paired tablet can request playback, only the
// browser that enabled persistence can manage it. Never serialize songs.
import { createCipheriv, createDecipheriv, createHash, randomBytes } from "node:crypto";
import { existsSync, mkdirSync, readFileSync, renameSync, rmSync, writeFileSync } from "node:fs";
import { join } from "node:path";
import { musicActions, playback, type MusicAction, type Song } from "../shared/music";

type Grant = { owner:string; tablet:string; person:string; id:string; refresh:string; blocked?:string; limits?:number; until?:number };
type Body = Record<string,unknown>;
const hash = (v:string) => createHash("sha256").update(v).digest("hex");
const cookie = "__Host-strideMusic";
const secret = () => randomBytes(32).toString("hex");
const denied = () => Response.json({error:"Unavailable"}, {status:403, headers:{"Cache-Control":"no-store"}});

export class Remember {
  private file:string;
  private keyFile:string;
  private grant?:Grant;
  private access = "";
  private expires = 0;
  private next = 0;
  private revision = secret();
  private song:Song|null = null;
  private pending = false;
  private note = "";
  constructor(dir:string, keys:string, private valid:(tablet:string,person:string)=>boolean,
      private request:(url:string, init:RequestInit)=>Promise<Response> = fetch) {
    this.file = join(dir,"grant");
    this.keyFile = join(keys,"key");
    mkdirSync(dir,{recursive:true,mode:0o700});
    mkdirSync(keys,{recursive:true,mode:0o700});
    if (existsSync(this.file)) {
      const raw = readFileSync(this.file);
      const d = createDecipheriv("aes-256-gcm",readFileSync(this.keyFile),raw.subarray(0,12));
      d.setAuthTag(raw.subarray(12,28));
      this.grant = JSON.parse(Buffer.concat([d.update(raw.subarray(28)),d.final()]).toString());
      this.reconcile();
    }
  }

  private save(g:Grant) {
    if (!existsSync(this.keyFile)) writeFileSync(this.keyFile,randomBytes(32),{mode:0o600,flag:"wx"});
    const iv = randomBytes(12);
    const c = createCipheriv("aes-256-gcm",readFileSync(this.keyFile),iv);
    const data = Buffer.concat([c.update(JSON.stringify(g)),c.final()]);
    writeFileSync(this.file+".new",Buffer.concat([iv,c.getAuthTag(),data]),{mode:0o600});
    renameSync(this.file+".new",this.file);
  }
  private clear() {
    this.grant = undefined;
    this.access = this.note = "";
    this.song = null;
    this.next = this.expires = 0;
    this.pending = false;
    this.revision = secret();
    rmSync(this.file,{force:true});
    rmSync(this.file+".new",{force:true});
  }
  reconcile() {
    const g = this.grant;
    if (g && !this.valid(g.tablet,g.person)) this.clear();
  }
  owns(id:string) { return this.grant?.tablet === id; }

  manage(req:Request, data:Body, available:(id:string)=>boolean) {
    const origin = req.headers.get("origin");
    if (!origin || origin !== "https://" + req.headers.get("host") ||
        req.headers.get("sec-fetch-site") !== "same-origin") return denied();
    const owner = req.headers.get("cookie")?.match(/(?:^|;\s*)__Host-strideMusic=([a-f0-9]{64})(?:;|$)/)?.[1];
    const headers = new Headers({"Cache-Control":"no-store"});
    if (!owner) headers.set("Set-Cookie",cookie+"="+secret()+"; Secure; HttpOnly; SameSite=Strict; Path=/; Max-Age=31536000");
    const existing = this.grant;
    if (existing && (!owner || existing.owner !== hash(owner))) return Response.json({occupied:true},{headers});
    if (data.action !== "status") {
      if (!owner) return denied();
      if (data.action === "remove" && existing) this.clear();
      else if (data.action === "retry" && existing && (existing.until ?? 0) <= Date.now()) {
        delete existing.blocked;
        delete existing.limits;
        this.next = 0;
        this.note = "";
        this.save(existing);
      } else if (data.action === "enable" && !existing) {
        const {tablet,person,id,refresh} = data;
        if (typeof tablet !== "string" || typeof person !== "string" || !this.valid(tablet,person) ||
            !available(tablet) || typeof id !== "string" || !/^[a-zA-Z0-9]{32}$/.test(id) ||
            typeof refresh !== "string" || !refresh || refresh.length > 4096) return denied();
        const grant = {owner:hash(owner),tablet,person,id,refresh};
        this.save(grant);
        this.grant = grant;
      } else return denied();
    }
    const g = this.grant;
    return Response.json(g ? {tablet:g.tablet,person:g.person,note:g.blocked || this.note,
      retry:!!g.blocked && (g.until ?? 0) <= Date.now()} : {available:true},{headers});
  }

  // Never wait for Spotify inside the tablet's HTTP request. Reject duplicate
  // taps by rotating the revision before starting any async work.
  tablet(id:string,data:Body) {
    const g = this.grant;
    if (!g || g.tablet !== id || data.person !== g.person) return {};
    const action = data.action as MusicAction | undefined;
    const paused = this.pending || g.blocked || Date.now() < (g.until ?? 0);
    if (action !== undefined && (paused || !this.song || !musicActions.includes(action) ||
        data.revision !== this.revision)) return {rejected:true};
    if (!paused && (action || Date.now() >= this.next)) {
      this.pending = true;
      if (action) this.revision = secret();
      void this.update(g,action).catch(() => {
        if (this.grant !== g) return;
        this.song = null;
        this.next = Date.now()+60000;
        if (!g.blocked && !this.note) this.note = "Spotify unavailable. Check the connection.";
      }).finally(() => { if (this.grant === g) this.pending = false; });
    }
    return {blocked:!!g.blocked, active:!g.blocked, song:this.song, revision:this.revision, pending:this.pending};
  }

  private async call(g:Grant,url:string,init:RequestInit) {
    if (this.grant !== g) throw Error();
    const res = await this.request(url,{...init,redirect:"error",cache:"no-store",signal:AbortSignal.timeout(10000)});
    if (this.grant !== g) throw Error();
    if (res.ok) return res;
    const body = await res.json().catch(()=>null);
    if (this.grant !== g) throw Error();
    if (res.status === 429) {
      const quota = (body?.error?.reason ?? body?.reason) === "QUOTA_EXCEEDED";
      const wait = Number(res.headers.get("retry-after"));
      g.until = Date.now()+1000*(Number.isFinite(wait) && wait > 0 ? Math.ceil(wait) : 60);
      if (quota) g.blocked = "Spotify quota exhausted. Retry manually when the quota resets.";
      else if ((g.limits = (g.limits ?? 0)+1) >= 3) g.blocked = "Repeated rate limits. Retry manually later.";
      else this.note = "Spotify rate limit reached. Waiting before the next read.";
      this.save(g);
    } else if (res.status === 401 || res.status === 400) {
      g.blocked = "Authorization expired. Remove sharing and reconnect Spotify.";
      this.save(g);
    } else if (res.status === 403) {
      g.blocked = "Check Premium for the app owner and playback user, allowlist and Spotify permissions.";
      this.save(g);
    } else this.note = res.status === 404 ? "Start playback on a Spotify device." : "Spotify unavailable. Try again later.";
    throw Error();
  }
  private async update(g:Grant,action?:MusicAction) {
    if (this.expires <= Date.now()+30000) {
      const res = await this.call(g,"https://accounts.spotify.com/api/token",{method:"POST",
        body:new URLSearchParams({grant_type:"refresh_token",client_id:g.id,refresh_token:g.refresh})});
      const token = await res.json();
      if (this.grant !== g || !token.access_token || !(token.expires_in > 0)) throw Error();
      if (token.refresh_token) { g.refresh = token.refresh_token; this.save(g); }
      this.access = token.access_token;
      this.expires = Date.now()+token.expires_in*1000;
    }
    const res = await this.call(g,"https://api.spotify.com/v1/me/player/"+(action ?? "currently-playing?additional_types=episode"),{
      method:!action ? "GET" : action === "next" || action === "previous" ? "POST" : "PUT",
      headers:{Authorization:"Bearer "+this.access}});
    const data = action || res.status === 204 ? null : await res.json();
    if (this.grant !== g) return;
    if (g.limits || g.until) {
      delete g.limits;
      delete g.until;
      this.save(g);
    }
    this.note = "";
    if (action) { this.next = Date.now()+500; return; }
    const song = data && playback(data.item,data.is_playing).song;
    if (song?.url !== this.song?.url || song?.playing !== this.song?.playing) this.revision = secret();
    this.song = song;
    this.next = Date.now()+(song ? 12000 : 25000);
    setTimeout(()=>{ if (this.song === song) this.song = null; }, 20000).unref();
  }
}
