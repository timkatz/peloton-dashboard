// Only the bundled dashboard can talk to native. No provider page gets this bridge.
import { fieldReceiver, FIELD_MS, type Site, type Target } from "../../../shared/keyboard";
import { native } from "./native";
import { companion, keyboardPost } from "./sync.svelte";
import { session } from "./store.svelte";

let generation = 0;
let end: (() => void) | undefined;
window.stopKeyboard = () => { generation++; end?.(); end = undefined; };
window.addEventListener("pagehide", window.stopKeyboard);

window.startKeyboard = async (request: number, site: Site, host: string, kind: Target["kind"]) => {
  window.stopKeyboard?.();
  const current = generation;
  const paired = companion.key;
  const until = Date.now() + FIELD_MS;
  const available = () => current === generation && paired === companion.key &&
    !!paired && !document.hidden && !session.active && Date.now() < until;
  try {
    if (!available()) throw new Error();
    const receiver = await fieldReceiver(site, host, kind);
    if (!available()) throw new Error();
    const { id } = await keyboardPost("request", receiver.target);
    if (!id) throw new Error();
    const cancel = () => {
      if (paired === companion.key) void keyboardPost("end", { id }).catch(() => {});
    };
    if (!available()) { cancel(); throw new Error(); }
    end = cancel;
    native.keyboardCode?.(request, receiver.code);
    while (available()) {
      await new Promise(resolve => setTimeout(resolve, 1200));
      if (!available()) break;
      const { letter } = await keyboardPost("poll", { id });
      if (!available()) break;
      if (letter) {
        const text = await receiver.open(letter);
        if (!available()) break;
        end = undefined;
        native.keyboardField?.(request, text);
        return;
      }
    }
  } catch { /* Do not log a sign-in request or response. */ }
  if (current === generation) {
    window.stopKeyboard?.();
    native.keyboardCode?.(request, session.active ? "timer" : !companion.key ? "unpaired" :
      Date.now() >= until ? "expired" : "unavailable");
  }
};
