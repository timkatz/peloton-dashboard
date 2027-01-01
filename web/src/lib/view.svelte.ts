// Local, opt-in sharing. The companion can receive frames but has no command channel.
import { sealFrame, viewCode, viewKeys, VIEW_MS } from "../../../shared/view";
import { native } from "./native";
import { people } from "./people.svelte";
import { ui } from "./store.svelte";
import { companion, dashboardView } from "./sync.svelte";

export const sharing = $state({ active: false, joining: false, remaining: 0, message: "" });
let epoch = 0, request = 0, writer = "", owner = "", expires = 0;
let timer: ReturnType<typeof setTimeout>, deadline: ReturnType<typeof setInterval>;
let pending: ((jpeg: string) => void) | undefined;

export function visibleDashboard() {
  return !document.hidden && !ui.away && !ui.settings && !ui.finish && !ui.activity &&
    !ui.apps && !ui.standby && !people.choosing && people.current === owner && !!companion.key;
}

export function endView(message = "") {
  if (!sharing.active && !sharing.joining) return;
  epoch++;
  sharing.active = sharing.joining = false;
  sharing.message = message;
  clearInterval(deadline);
  clearTimeout(timer);
  pending?.("");
  native.stopDashboardShare?.();
  if (writer) void dashboardView("end", { writer }).catch(() => {});
  writer = "";
}

window.dashShareLost = () => endView();
window.addEventListener("pagehide", () => endView());
document.addEventListener("visibilitychange", () => { if (document.hidden) endView(); });
window.dashFrame = (id, jpeg) => { if (request === id) pending?.(jpeg); };

function capture() {
  return new Promise<string>((resolve) => {
    const timeout = setTimeout(() => pending?.(""), 3000);
    pending = (frame) => { clearTimeout(timeout); pending = undefined; resolve(frame); };
    native.dashboardFrame!(++request);
  });
}

async function send(id: number, key: CryptoKey) {
  if (epoch !== id) return;
  try {
    if (!visibleDashboard() || Date.now() >= expires) return endView();
    const jpeg = await capture();
    if (epoch !== id) return;
    if (!jpeg || !visibleDashboard()) return endView("Dashboard view stopped.");
    const frame = await sealFrame(key, jpeg);
    if (epoch !== id) return;
    if (!visibleDashboard() || Date.now() >= expires) return endView();
    await dashboardView("frame", { writer, frame });
    if (epoch === id) timer = setTimeout(() => void send(id, key), 1500);
  } catch { if (epoch === id) endView("Dashboard view ended."); }
}

export async function shareDashboard(code: string) {
  if (sharing.active || sharing.joining || ui.settings !== "companion" || !/^\d{10}$/.test(code)) return;
  const id = ++epoch;
  sharing.message = "";
  sharing.joining = true;
  owner = people.current;
  const paired = companion.key;
  try {
    if (!native.dashboardFrame || !native.beginDashboardShare || !native.stopDashboardShare) throw new Error();
    const keys = await viewKeys();
    if (epoch !== id) return;
    const answer = await dashboardView("join", { code, publicKey: keys.publicKey });
    if (epoch !== id) {
      if (answer.writer && paired === companion.key) void dashboardView("end", { writer: answer.writer }).catch(() => {});
      return;
    }
    writer = answer.writer ?? "";
    if (!writer || !answer.publicKey || await viewCode(answer.publicKey) !== code) throw new Error();
    const key = await keys.shared(answer.publicKey);
    if (epoch !== id) return;
    if (ui.settings !== "companion" || paired !== companion.key || document.hidden ||
        ui.away || people.choosing || owner !== people.current) return endView();
    expires = Date.now() + VIEW_MS;
    sharing.remaining = VIEW_MS / 1000;
    sharing.joining = false;
    sharing.active = true;
    ui.settings = null;
    native.beginDashboardShare();
    deadline = setInterval(() => {
      sharing.remaining = Math.max(0, Math.ceil((expires - Date.now()) / 1000));
      if (!sharing.remaining || !visibleDashboard()) endView();
    }, 500);
    // Allow the settings sheet to leave the compositor before the first draw.
    timer = setTimeout(() => void send(id, key), 600);
  } catch { if (epoch === id) endView("Couldn’t start sharing. Check the viewer code and connection."); }
}
