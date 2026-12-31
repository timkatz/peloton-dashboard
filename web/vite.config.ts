import { svelte } from "@sveltejs/vite-plugin-svelte";
import { defineConfig } from "vite";

export default defineConfig({
  plugins: [svelte()],
  // Bundled into the Android app. The Tread's web view is Chromium 127.
  build: { outDir: "../app/src/main/assets/web", emptyOutDir: true, target: "chrome110" },
});
