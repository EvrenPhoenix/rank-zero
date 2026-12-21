import { createRoute, OpenAPIHono, z } from "@hono/zod-openapi";
import { isAiEnabled } from "../ai/guard";
import type { AppBindings } from "../lib/types";

export const HealthResponseSchema = z
  .object({
    status: z.enum(["ok", "degraded"]),
    service: z.literal("rank-zero-api"),
    env: z.string().openapi({ example: "staging" }),
    db: z.enum(["ok", "error"]),
    features: z.object({
      ai: z.boolean().openapi({ description: "Whether AI quest features are switched on" }),
      passkeys: z.boolean().openapi({ description: "Whether WebAuthn passkey authentication is enabled" }),
      assetLinksConfigured: z
        .boolean()
        .openapi({ description: "Whether Android Digital Asset Links fingerprints are configured" }),
    }),
    time: z.string().openapi({ example: "2026-12-08T12:00:00.000Z" }),
  })
  .openapi("HealthResponse");

const route = createRoute({
  method: "get",
  path: "/health",
  tags: ["system"],
  summary: "Liveness + database check",
  responses: {
    200: { description: "Service is up", content: { "application/json": { schema: HealthResponseSchema } } },
    503: { description: "Service is degraded", content: { "application/json": { schema: HealthResponseSchema } } },
  },
});

export const healthRoutes = new OpenAPIHono<AppBindings>().openapi(route, async (c) => {
  let db: "ok" | "error" = "ok";
  try {
    await c.env.DB.prepare("SELECT 1").first();
  } catch (err) {
    console.error("health: D1 check failed", err);
    db = "error";
  }
  const hasFingerprints = (c.env.ASSETLINKS_SHA256_FINGERPRINTS || "").trim().length > 0;
  const body = {
    status: db === "ok" ? ("ok" as const) : ("degraded" as const),
    service: "rank-zero-api" as const,
    env: c.env.APP_ENV,
    db,
    features: {
      ai: isAiEnabled(c.env),
      passkeys: true,
      assetLinksConfigured: hasFingerprints,
    },
    time: new Date().toISOString(),
  };
  return db === "ok" ? c.json(body, 200) : c.json(body, 503);
});
