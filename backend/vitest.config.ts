import path from "node:path";
import { cloudflareTest, readD1Migrations } from "@cloudflare/vitest-plugin";
import { defineConfig } from "vitest/config";

export default defineConfig(async () => {
  const migrations = await readD1Migrations(path.join(import.meta.dirname, "migrations"));
  return {
    plugins: [
      cloudflareTest({
        wrangler: { configPath: "./wrangler.jsonc" },
        miniflare: {
          // Never use real secrets in tests.
          bindings: {
            TEST_MIGRATIONS: migrations,
            NVIDIA_API_KEY: "test-key-not-real",
            JWT_SECRET: "test-only-jwt-secret-0123456789abcdef0123456789",
          },
        },
      }),
    ],
    test: {
      setupFiles: ["./test/setup/apply-migrations.ts"],
      testTimeout: 15_000,
    },
  };
});
