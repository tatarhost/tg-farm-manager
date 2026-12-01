import { defineConfig } from "vite";
import { resolve } from "node:path";

export default defineConfig({
  root: resolve(process.cwd(), "mtproto"),
  base: "./",
  define: {
    __TG_API_ID__: JSON.stringify(process.env.TELEGRAM_API_ID || ""),
    __TG_API_HASH__: JSON.stringify(process.env.TELEGRAM_API_HASH || "")
  },
  build: {
    outDir: resolve(process.cwd(), "app/src/main/assets/mtproto"),
    emptyOutDir: true,
    target: "es2022",
    minify: "esbuild",
    sourcemap: false
  }
});
