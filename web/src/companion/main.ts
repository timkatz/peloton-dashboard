import { mount, unmount } from "svelte";
import "@fontsource-variable/inter/index.css";
import "@fontsource-variable/nunito/wght.css";
import "@fontsource-variable/fredoka/wght.css";
import "@fontsource-variable/fraunces/wght.css";
import "@fontsource-variable/roboto-slab/wght.css";
import "@fontsource-variable/jetbrains-mono/wght.css";
import "@fontsource-variable/oswald/wght.css";
import "../app.css";
import Companion from "./Companion.svelte";

import PhoneKeyboard from "./PhoneKeyboard.svelte";
import { sites, type Site } from "../../../shared/keyboard";

const target = document.getElementById("app")!;
let app: ReturnType<typeof mount>;
function openKeyboard() {
  const match = /^#keyboard\/([a-z]+)\/(\d{10})$/.exec(location.hash);
  if (!match || !Object.hasOwn(sites, match[1]!)) return false;
  history.replaceState(null, "", location.pathname);
  if (app) void unmount(app);
  app = mount(PhoneKeyboard, { target, props: { site: match[1] as Site, code: match[2]! } });
  return true;
}
if (!openKeyboard()) app = mount(Companion, { target });
window.addEventListener("hashchange", openKeyboard);
