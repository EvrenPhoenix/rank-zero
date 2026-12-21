import { OpenAPIHono } from "@hono/zod-openapi";
import { etag } from "hono/etag";
import { HTTPException } from "hono/http-exception";
import { requestId } from "hono/request-id";
import { secureHeaders } from "hono/secure-headers";
import { buildAssetLinks } from "./lib/auth/webauthn";
import { AppError, errorBody } from "./lib/errors";
import { rateLimit } from "./middleware/rate-limit";
import type { AppBindings } from "./lib/types";
import { authRoutes } from "./routes/auth";
import { chatRoutes } from "./routes/chat";
import { configRoutes } from "./routes/config";
import { healthRoutes } from "./routes/health";
import { meRoutes } from "./routes/me";
import { partyRoutes } from "./routes/party";
import { questRoutes } from "./routes/quests";

export const API_VERSION = "0.1.0";

export function createApp() {
  const app = new OpenAPIHono<AppBindings>({
    // Zod validation failures become our standard error shape.
    defaultHook: (result, c) => {
      if (!result.success) {
        return c.json(
          errorBody("bad_request", "Request validation failed", c.get("requestId"), result.error.issues),
          400,
        );
      }
    },
  });

  app.use("*", requestId());
  const secure = secureHeaders();
  // A WebSocket upgrade is answered (101) by the party room, whose headers can't be changed.
  app.use("*", (c, next) => (c.req.header("upgrade")?.toLowerCase() === "websocket" ? next() : secure(c, next)));
  // Per-IP limit on every public route (abuse + cost protection).
  app.use("*", rateLimit("RL_PUBLIC"));
  app.use("/v1/config", etag());
  // Never cache authentication responses, recovery keys, or user-specific account endpoints.
  for (const path of ["/v1/auth/*", "/v1/me", "/v1/me/*", "/v1/status", "/v1/awakening"]) {
    app.use(path, async (c, next) => {
      await next();
      c.header("Cache-Control", "no-store");
      c.header("Pragma", "no-cache");
    });
  }

  // Android Digital Asset Links for passkey & Credential Manager domain verification.
  app.get("/.well-known/assetlinks.json", (c) => {
    c.header("Cache-Control", "public, max-age=300");
    return c.json(buildAssetLinks(c.env), 200);
  });

  app.openAPIRegistry.registerComponent("securitySchemes", "bearer", {
    type: "http",
    scheme: "bearer",
    bearerFormat: "JWT",
  });

  app.route("/", healthRoutes);
  app.route("/", configRoutes);
  app.route("/", authRoutes);
  app.route("/", meRoutes);
  app.route("/", questRoutes);
  app.route("/", partyRoutes);
  // After partyRoutes: its /v1/party/* sign-in and limit also cover the chat routes.
  app.route("/", chatRoutes);

  app.doc31("/openapi.json", {
    openapi: "3.1.0",
    info: {
      title: "Rank Zero API",
      version: API_VERSION,
      description: "Backend for Rank Zero, the fitness RPG. Everyone starts at zero.",
    },
  });

  app.notFound((c) => c.json(errorBody("not_found", "Route not found", c.get("requestId")), 404));

  app.onError((err, c) => {
    const id = c.get("requestId");
    if (err instanceof AppError) return c.json(errorBody(err.code, err.message, id, err.details), err.status);
    if (err instanceof HTTPException) {
      return c.json(errorBody(err.status === 404 ? "not_found" : "bad_request", err.message, id), err.status);
    }
    console.error(`[${id}] unhandled error`, err);
    return c.json(errorBody("internal", "Something went wrong", id), 500);
  });

  return app;
}

export const app = createApp();
