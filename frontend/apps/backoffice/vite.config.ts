import react from "@vitejs/plugin-react";
import { defineConfig, loadEnv } from "vite";

export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, process.cwd(), "");
  return {
    plugins: [react()],
    server: {
      strictPort: true,
      proxy: {
        "/api/v1": {
          target:
            env.GATEWAY_PROXY_TARGET ||
            "https://dams5-02.students.polytech.lange.xyz",
          changeOrigin: true,
          secure: true,
        },
      },
    },
  };
});
