import { FRAME_MS, MAX_FRAME, VIEW_MS, viewCode } from "../shared/view";

type Session = {
  tablet: string;
  viewer: string;
  viewerKey: string;
  code: string;
  expires: number;
  polled: number;
  writer?: string;
  senderKey?: string;
  frame?: string;
  updated?: number;
};

const reply = (value: unknown, status = 200) => Response.json(value, {
  status, headers: { "Cache-Control": "no-store", "X-Content-Type-Options": "nosniff" },
});
const gone = () => reply({ error: "Unavailable" }, 410);
type Body = Record<string, unknown>;

// Sessions are intentionally absent from the database, tablet list and sync protocol.
export class ViewRelay {
  private sessions = new Map<string, Session>();
  constructor(private now = Date.now) {}

  sweep() {
    const now = this.now();
    for (const s of this.sessions.values()) {
      if (s.expires <= now || s.polled + 12_000 <= now ||
          (s.updated !== undefined && s.updated + FRAME_MS <= now)) this.forget(s.tablet);
    }
  }

  forget(tablet: string) { this.sessions.delete(tablet); }

  async viewer(action: string, body: Body, known: (tablet: string) => boolean) {
    const id = body.tablet;
    if (typeof id !== "string" || !known(id)) return gone();
    if (action === "request") {
      const key = body.publicKey;
      if (typeof key !== "string" || key.length !== 88) return gone();
      const code = await viewCode(key);
      this.sweep();
      if (!known(id) || this.sessions.has(id) || this.sessions.size >= 8) return reply({ error: "Busy" }, 409);
      const viewer = crypto.randomUUID();
      this.sessions.set(id, { tablet: id, viewer, viewerKey: key, code,
        expires: this.now() + 90_000, polled: this.now() });
      return reply({ viewer });
    }
    this.sweep();
    const s = this.sessions.get(id);
    if (!s || s.viewer !== body.viewer) return gone();
    if (action === "end") {
      this.forget(id);
      return reply({ ended: true });
    }
    if (action !== "poll") return gone();
    s.polled = this.now();
    return reply({ publicKey: s.senderKey, frame: s.frame, remaining: s.expires - this.now() });
  }

  tablet(action: string, id: string, body: Body) {
    this.sweep();
    const s = this.sessions.get(id);
    if (!s) return gone();
    if (action === "join") {
      const key = body.publicKey;
      if (s.writer || s.code !== body.code || typeof key !== "string" || !/^B[A-Za-z0-9+/]{86}=$/.test(key)) return gone();
      s.senderKey = key;
      s.writer = crypto.randomUUID();
      s.expires = this.now() + VIEW_MS;
      s.updated = this.now();
      return reply({ writer: s.writer, publicKey: s.viewerKey });
    }
    if (!s.writer || s.writer !== body.writer) return gone();
    if (action === "end") {
      this.forget(id);
      return reply({ ended: true });
    }
    const frame = body.frame;
    if (action !== "frame" || typeof frame !== "string" || frame.length < 40 ||
        frame.length > MAX_FRAME || !/^[A-Za-z0-9+/]+={0,2}$/.test(frame)) return gone();
    s.updated = this.now();
    s.frame = frame;
    return reply({ ok: true });
  }
}
