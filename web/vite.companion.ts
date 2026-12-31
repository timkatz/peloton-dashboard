import { svelte } from "@sveltejs/vite-plugin-svelte";
import { defineConfig } from "vite";

// The phone page, served by server/index.ts.
export default defineConfig({
  plugins: [svelte()],
  build: { outDir: "../dist-companion", emptyOutDir: true, target: "es2022", rolldownOptions: { input: "companion.html" } },
});
