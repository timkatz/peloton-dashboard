import { mount } from "svelte";
import "@fontsource-variable/inter/index.css";
import "@fontsource-variable/nunito/wght.css";
import "@fontsource-variable/fredoka/wght.css";
import "@fontsource-variable/fraunces/wght.css";
import "@fontsource-variable/roboto-slab/wght.css";
import "@fontsource-variable/jetbrains-mono/wght.css";
import "@fontsource-variable/oswald/wght.css";
import "../app.css";
import Companion from "./Companion.svelte";

mount(Companion, { target: document.getElementById("app")! });
