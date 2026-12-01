import { defineConfig } from "vite";
import { resolve } from "node:path";

export default defineConfig({
  base: "./",
  build: {
    outDir: resolve(process.cwd(), "app/src/main/assets/mtproto"),
    emptyOutDir: true,
    target: "es2022",
    minify: "esbuild",
    sourcemap: false
  }
});
