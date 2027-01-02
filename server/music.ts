import { musicActions, song, type MusicAction, type Song } from "../shared/music";

type Channel = {
  owner: string; person: string; until: number; seen: number; revision: string;
  song: Song | null; command?: { action: MusicAction; until: number };
};

// Authenticated tablets can only request music controls for a live browser session.
// Nothing enters the workout database, revision stream, backups or application logs.
export class MusicRelay {
  private channels = new Map<string, Channel>();
  has(id:string) { this.sweep(); return this.channels.has(id); }
  forget(id: string) { this.channels.delete(id); }
  sweep(now = Date.now()) {
    for (const [id, channel] of this.channels) {
      if (channel.until <= now) this.forget(id);
      else if (channel.seen && channel.seen <= now - 9000) channel.song = null;
    }
  }

  browser(id: string, data: Record<string,unknown>, now = Date.now()) {
    this.sweep(now);
    const { owner, person } = data;
    if (typeof owner !== "string" || !/^[a-f0-9]{64}$/.test(owner) ||
        typeof person !== "string" || !person || person.length > 40) return null;
    let c = this.channels.get(id);
    if (c && (c.owner !== owner || c.person !== person)) return null;
    if (data.end) { this.forget(id); return {}; }
    if (!c) {
      c = { owner, person, until: 0, seen: 0, revision: crypto.randomUUID(), song: null };
      this.channels.set(id, c);
    }
    c.until = now + 15000;
    if ("song" in data) {
      const next = song(data.song);
      if (next?.url !== c.song?.url || next?.playing !== c.song?.playing) c.revision = crypto.randomUUID();
      c.song = next;
      // Updates can race with taps. Only the command poll consumes a queued action.
      return {};
    }
    const action = c.command && c.command.until > now ? c.command.action : undefined;
    delete c.command;
    return { watching: c.seen > 0 && c.seen > now - 9000, action };
  }

  tablet(id: string, data: Record<string,unknown>, now = Date.now()) {
    this.sweep(now);
    const c = this.channels.get(id);
    if (!c || data.person !== c.person) return {};
    c.seen = now;
    if (data.action !== undefined) {
      const action = data.action as MusicAction;
      if (c.command || !c.song || data.revision !== c.revision || !musicActions.includes(action)) return { rejected: true };
      c.command = { action, until: now + 4500 };
      c.revision = crypto.randomUUID();
    }
    return { active: true, song: c.song, revision: c.revision, pending: !!c.command };
  }
}
