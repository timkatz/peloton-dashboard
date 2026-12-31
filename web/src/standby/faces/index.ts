// The standby face catalogue. A new face is one component file plus one line here.
import type { Component } from "svelte";
import type { StandbyProps } from "../types";
import Aurora from "./Aurora.svelte";
import Day from "./Day.svelte";
import Digital from "./Digital.svelte";
import Duo from "./Duo.svelte";
import Flip from "./Flip.svelte";
import Float from "./Float.svelte";
import Landscape from "./Landscape.svelte";
import Neon from "./Neon.svelte";
import Night from "./Night.svelte";
import Analog from "./Analog.svelte";
import Rings from "./Rings.svelte";
import Stacked from "./Stacked.svelte";
import Tall from "./Tall.svelte";
import Words from "./Words.svelte";
import World from "./World.svelte";

export interface FaceChoice {
  id: string;
  name: string;
  values: { id: string; name: string }[];
  /** The value used until one is chosen. */
  initial: string;
  /** The part of the face it changes. Parts are what you tap on the preview to edit. */
  part: string;
}

const pick = (...names: string[]) => names.map((name) => ({ id: name.toLowerCase().replace(/[^a-z0-9]+/g, "-"), name }));

const LANDSCAPE_CHOICES: FaceChoice[] = [
  { id: "scene", name: "Scene", values: pick("Hills", "Mountains", "Dunes", "Ocean", "Forest", "City"), initial: "hills", part: "Scene" },
  { id: "style", name: "Art style", values: pick("Soft", "Poster", "Ink", "Synthwave", "Color"), initial: "soft", part: "Scene" },
  { id: "sky", name: "Sky", values: pick("Follows the day", "Dawn", "Day", "Dusk", "Night"), initial: "follows-the-day", part: "Sky" },
  { id: "clock", name: "Clock", values: pick("Corner", "Centre", "Small", "Hidden"), initial: "corner", part: "Clock" },
  { id: "extra", name: "Under the clock", values: pick("Date", "Weather", "Nothing"), initial: "date", part: "Clock" },
];

const ANALOG_CHOICES: FaceChoice[] = [
  { id: "dial", name: "Dial", values: pick("Green", "Blush", "Cream", "Black", "Navy", "Silver", "Color"), initial: "green", part: "Dial" },
  { id: "numerals", name: "Numerals", values: pick("Four", "Quarters", "Twelve", "Turned", "Roman", "None"), initial: "four", part: "Numerals" },
  { id: "markers", name: "Markers", values: pick("None", "Ticks", "Batons", "Dots"), initial: "none", part: "Markers" },
  { id: "hands", name: "Hands", values: pick("Bold", "Baton", "Sword", "Thin"), initial: "bold", part: "Hands" },
  { id: "seconds", name: "Second hand", values: pick("Shown", "Hidden"), initial: "shown", part: "Hands" },
  { id: "date", name: "Date", values: pick("Shown", "Hidden"), initial: "shown", part: "Extras" },
];

const TALL_CHOICES: FaceChoice[] = [
  { id: "weight", name: "Weight", values: pick("Light", "Regular", "Bold"), initial: "regular", part: "Clock" },
  { id: "hours", name: "Hours", values: pick("12 hour", "24 hour"), initial: "12-hour", part: "Clock" },
  { id: "under", name: "Under the clock", values: pick("Date", "Weather", "Nothing"), initial: "date", part: "Extras" },
];

const RINGS_CHOICES: FaceChoice[] = [
  { id: "colors", name: "Colors", values: pick("Classic", "Color", "Mono"), initial: "classic", part: "Rings" },
  { id: "hours", name: "Hours", values: pick("12 hour", "24 hour"), initial: "12-hour", part: "Rings" },
  { id: "key", name: "Ring names", values: pick("Shown", "Hidden"), initial: "shown", part: "Key" },
];

// A line along the bottom that the simpler clock faces can carry.
const ALSO: FaceChoice = { id: "also", name: "Along the bottom", values: pick("Nothing", "Date", "Weather"), initial: "nothing", part: "Extras" };

export interface StandbyFace {
  id: string;
  name: string;
  component: Component<StandbyProps>;
  /** Follows the standby color. */
  color?: boolean;
  /** Set in type, so its typeface can be changed (faces with drawn numerals cannot). */
  font?: boolean;
  /** The facts it can show, each of which can be switched off: weather, next, inside, doors, playing, solar. */
  facts?: string[];
  /** Has a look of its own when no color is chosen, so the first choice is "Original", not "Match Home". */
  ownPalette?: boolean;
  /** Its widget slots, by position name, each of which can hold any small widget. */
  slots?: { names: string[]; defaults: string[] };
  /** Choices particular to this face, each a short list to pick one from. */
  choices?: FaceChoice[];
  /** Hangs paintings, from a collection that can be chosen. */
  art?: boolean;
}

export const standbyFaces: StandbyFace[] = [
  { id: "numerals", name: "Analog", component: Analog, color: true, font: true, choices: ANALOG_CHOICES },
  { id: "tall", name: "Tall", component: Tall, color: true, choices: TALL_CHOICES },
  { id: "landscape", name: "Landscape", component: Landscape, font: true, color: true, choices: LANDSCAPE_CHOICES },
  { id: "duo", name: "Duo", component: Duo, color: true, choices: [ALSO] },
  { id: "neon", name: "Neon", component: Neon, color: true, choices: [ALSO] },
  { id: "day", name: "Day", component: Day, font: true, choices: [ALSO] },
  { id: "digital", name: "Digital", component: Digital, color: true, font: true, facts: ["weather", "next", "inside", "doors", "playing", "solar"] },
  { id: "stacked", name: "Stacked", component: Stacked, color: true, font: true },
  { id: "flip", name: "Flip", component: Flip, font: true, choices: [ALSO] },
  { id: "words", name: "Words", component: Words, color: true, font: true },
  { id: "rings", name: "Rings", component: Rings, color: true, font: true, choices: RINGS_CHOICES },
  { id: "world", name: "World", component: World, color: true, font: true },
  { id: "aurora", name: "Aurora", component: Aurora, choices: [ALSO] },
  { id: "float", name: "Float", component: Float, color: true, font: true, choices: [ALSO] },
  { id: "night", name: "Night", component: Night, choices: [ALSO] },
];
