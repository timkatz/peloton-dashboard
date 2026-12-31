import { mount } from "svelte";
import "@fontsource-variable/inter/index.css";
import "@fontsource-variable/nunito/wght.css";
import "../app.css";
import Companion from "./Companion.svelte";

mount(Companion, { target: document.getElementById("app")! });
