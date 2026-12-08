import { createRoute, OpenAPIHono, z } from "@hono/zod-openapi";
import { gameStrings, GameStringsSchema, loadProgression, ProgressionConfigSchema } from "../config/game-config";
import type { AppBindings } from "../lib/types";

export const GameConfigResponseSchema = z
  .object({
    progression: ProgressionConfigSchema,
    strings: GameStringsSchema,
  })
  .openapi("GameConfigResponse");

const route = createRoute({
  method: "get",
  path: "/v1/config",
  tags: ["config"],
  summary: "Game configuration (progression numbers + game wording)",
  description:
    "Clients cache this and revalidate with If-None-Match. Numbers can be tuned server-side via KV without an app release.",
  responses: {
    200: { description: "Current config", content: { "application/json": { schema: GameConfigResponseSchema } } },
    304: { description: "Not modified" },
  },
});

export const configRoutes = new OpenAPIHono<AppBindings>().openapi(route, async (c) => {
  const progression = await loadProgression(c.env.CONFIG_KV);
  c.header("Cache-Control", "public, max-age=300");
  return c.json({ progression, strings: gameStrings }, 200);
});
