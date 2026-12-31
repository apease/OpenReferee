import { defineConfig } from "vite";
import react from "@vitejs/plugin-react";

/** The path the app is served under, such as "/openreferee"; empty for the site root. */
const basePath = (process.env.OPENREFEREE_BASE_PATH ?? "").replace(/\/+$/, "");

export default defineConfig({
  base: basePath + "/",
  plugins: [react()],
  server: {
    port: 5173,
    proxy: {
      [basePath + "/api"]: "http://localhost:8080",
    },
  },
});
