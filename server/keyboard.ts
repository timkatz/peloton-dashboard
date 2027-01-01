import { fieldCode, FIELD_MS, validKey, validTarget, type Letter, type Target } from "../shared/keyboard";

type Request = { target: Target; id: string; code: string; expires: number; letter?: Letter };
type Body = Record<string, unknown>;
const reply = (value: unknown, status = 200) => Response.json(value, {
  status, headers: { "Cache-Control": "no-store", "X-Content-Type-Options": "nosniff" },
});
const gone = () => reply({ error: "Unavailable" }, 410);

// No database or viewer access. A paired tablet can request exactly one field.
// The browser must supply the code shown on that tablet for both lookup and send.
export class KeyboardRelay {
  private pending = new Map<string, Request>();
  private misses: number[] = [];
  constructor(private now = Date.now) {}
  forget(tablet: string) { this.pending.delete(tablet); }
  sweep() {
    for (const [tablet, r] of this.pending) if (r.expires <= this.now()) this.forget(tablet);
  }
  async tablet(action: string, tablet: string, body: Body, stillPaired: () => boolean) {
    this.sweep();
    if (action === "request") {
      const { site, host, kind, publicKey } = body;
      const target = { site, host, kind, publicKey } as Partial<Target>;
      if (!validTarget(target)) return gone();
      const code = await fieldCode(target);
      if (!stillPaired() || this.pending.size >= 16 || [...this.pending.values()].some(r => r.code === code)) return gone();
      const id = crypto.randomUUID();
      this.pending.set(tablet, { target, code, id, expires: this.now() + FIELD_MS });
      return reply({ id });
    }
    const current = this.pending.get(tablet);
    if (!current || current.id !== body.id || !stillPaired()) return gone();
    if (action === "end") {
      this.forget(tablet);
      return reply({});
    }
    if (action !== "poll") return gone();
    if (current.letter) this.forget(tablet);
    return reply({ letter: current.letter });
  }

  browser(action: string, body: Body) {
    this.sweep();
    this.misses = this.misses.filter(at => at > this.now() - 60_000);
    if (this.misses.length >= 10) return reply({ error: "Try again later" }, 429);
    const current = [...this.pending.values()].find(r => r.code === body.code && r.target.site === body.site);
    if (!current || current.letter) {
      this.misses.push(this.now());
      return gone();
    }
    if (action === "lookup") return reply(current.target);
    const { sender, box } = body;
    if (action !== "send" || !validKey(sender) || typeof box !== "string" || !/^[A-Za-z0-9+/]{1062}==$/.test(box)) return gone();
    current.letter = { sender, box };
    return reply({ queued: true });
  }
}
