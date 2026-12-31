import { expect, test } from "bun:test";
import catalog from "./art.json";

test("every offline collection has a wide painting, local images and museum credits", async () => {
  for (const collection of catalog) {
    expect(collection.items.some(w => w.ratio >= 1.3)).toBe(true);
    for (const work of collection.items) {
      expect(["www.metmuseum.org", "www.artic.edu"]).toContain(new URL(work.link).hostname);
      const file = Bun.file(import.meta.dir + "/../../public" + work.image);
      expect(await file.exists()).toBe(true);
      expect(await file.slice(0, 2).bytes()).toEqual(new Uint8Array([255, 216]));
    }
  }
});
