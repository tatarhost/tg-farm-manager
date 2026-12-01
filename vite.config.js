import { defineConfig } from "vite";
import { resolve } from "node:path";

export default defineConfig({
  root: resolve(process.cwd(), "mtproto"),
  base: "./",
  build: {
    outDir: resolve(process.cwd(), "app/src/main/assets/mtproto"),
    emptyOutDir: true,
    target: "es2022",
    minify: "esbuild",
    sourcemap: false
  }
});
