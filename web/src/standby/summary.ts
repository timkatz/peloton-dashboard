// The facts Hearth's faces show beside the clock. Here only the weather is known.
import { weather } from "../lib/store.svelte";
import type { FaceContext } from "./types";

export function summary(_context: FaceContext) {
  return {
    temperature: weather.temperature === null ? undefined : `${weather.temperature}°`,
    condition: weather.condition,
    next: undefined as { title: string; time: string } | undefined,
    inside: undefined as string | undefined,
    doors: undefined as string | undefined,
    doorsOpen: false,
    playing: undefined as string | undefined,
    solar: undefined as string | undefined,
    solarValue: undefined as number | undefined,
  };
}
