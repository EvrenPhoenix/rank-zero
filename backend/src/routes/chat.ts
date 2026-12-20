import { createRoute, OpenAPIHono, z } from "@hono/zod-openapi";
import { AppError, ErrorResponseSchema } from "../lib/errors";
import type { AppBindings } from "../lib/types";
import { requireAuth } from "../middleware/auth";
import { rateLimit } from "../middleware/rate-limit";
import {
  block,
  blockedByRead,
  chatModeRead,
  chatPage,
  listBlocks,
  PAGE_MAX,
  postMessage,
  REPORT_REASONS,
  reportMessage,
  room,
  SIGNALS,
  syncBlockedInRoom,
  TEXT_MAX,
  unblock,
} from "../services/chat";
import { getMembership } from "../services/party";
import { readTogether } from "../services/player";

const json = <T extends z.ZodType>(schema: T) => ({ content: { "application/json": { schema } } });
const errors = {
  400: { description: "Bad request", ...json(ErrorResponseSchema) },
  401: { description: "Not signed in", ...json(ErrorResponseSchema) },
  403: { description: "Not allowed", ...json(ErrorResponseSchema) },
  404: { description: "Not found", ...json(ErrorResponseSchema) },
  429: { description: "Too many requests", ...json(ErrorResponseSchema) },
};
const security = [{ bearer: [] }];

const ChatMessageSchema = z
  .object({
    id: z.string(),
    userId: z.string(),
    kind: z.enum(["text", "signal"]),
    body: z.string().openapi({ description: "The text, or the signal id for kind signal" }),
    createdAt: z.number().int().openapi({ description: "Epoch ms (server time)" }),
  })
  .openapi("ChatMessage");

const ChatPageSchema = z
  .object({
    mode: z.enum(["text", "signals"]).openapi({ description: "text only when every member is 18+" }),
    signals: z.array(z.enum(SIGNALS)),
    messages: z.array(ChatMessageSchema).openapi({ description: "Newest first" }),
    nextBefore: z.number().int().nullable(),
  })
  .openapi("ChatPage");

/**
 * Party chat (ADR-0014). Sign-in and the per-user RL_SOCIAL limit for /v1/party/* come
 * from partyRoutes (mounted first); this router adds its own for /v1/blocks.
 */
export const chatRoutes = new OpenAPIHono<AppBindings>();
chatRoutes.use("/v1/blocks", requireAuth);
chatRoutes.use("/v1/blocks/*", requireAuth);
chatRoutes.use(
  "/v1/blocks",
  rateLimit("RL_SOCIAL", (c) => c.get("userId")),
);
chatRoutes.use(
  "/v1/blocks/*",
  rateLimit("RL_SOCIAL", (c) => c.get("userId")),
);

chatRoutes.openapi(
  createRoute({
    method: "get",
    path: "/v1/party/chat",
    tags: ["party"],
    security,
    summary: "Party chat history (30 days), newest first; blocked Challengers left out",
    request: {
      query: z.object({
        before: z.coerce.number().int().positive().optional(),
        limit: z.coerce.number().int().min(1).max(PAGE_MAX).default(PAGE_MAX),
      }),
    },
    responses: { 200: { description: "Messages", ...json(ChatPageSchema) }, ...errors },
  }),
  async (c) => {
    const q = c.req.valid("query");
    return c.json(await chatPage(c.env, c.get("userId"), q.before ?? null, q.limit), 200);
  },
);

chatRoutes.openapi(
  createRoute({
    method: "post",
    path: "/v1/party/chat",
    tags: ["party"],
    security,
    summary: "Send text (only when every member is 18+) or a signal; safe to retry with the same clientId",
    request: {
      body: json(
        z.object({
          clientId: z.string().min(8).max(64).openapi({ description: "Made on the phone; makes retries safe" }),
          text: z
            .string()
            .max(TEXT_MAX * 4)
            .optional(),
          signal: z.enum(SIGNALS).optional(),
        }),
      ),
    },
    responses: { 201: { description: "Sent", ...json(z.object({ message: ChatMessageSchema })) }, ...errors },
  }),
  async (c) => c.json({ message: await postMessage(c.env, c.get("userId"), c.req.valid("json")) }, 201),
);

chatRoutes.openapi(
  createRoute({
    method: "post",
    path: "/v1/party/chat/{messageId}/report",
    tags: ["party"],
    security,
    summary: "Report a message (a copy is kept for review)",
    request: {
      params: z.object({ messageId: z.string().min(1).max(64) }),
      body: json(z.object({ reason: z.enum(REPORT_REASONS).optional() })),
    },
    responses: { 204: { description: "Reported" }, ...errors },
  }),
  async (c) => {
    await reportMessage(c.env, c.get("userId"), c.req.valid("param").messageId, c.req.valid("json").reason);
    return c.body(null, 204);
  },
);

// Live messages: a WebSocket to the party's room. Not in the OpenAPI document (101 upgrade).
// Frames from the server: {"type":"message","message":ChatMessage} and {"type":"mode","mode":...};
// the client sends "ping" every ~30 s (answered "pong" without waking the room). Close 4001: you
// left; 4002: the party ended.
chatRoutes.get("/v1/party/chat/ws", async (c) => {
  if (c.req.header("upgrade")?.toLowerCase() !== "websocket")
    throw new AppError("bad_request", "Expected a WebSocket upgrade.");
  const userId = c.get("userId");
  const m = await getMembership(c.env.DB, userId);
  if (!m) throw new AppError("not_found", "You're not in a party.");
  const [blocked, mode] = await readTogether(c.env.DB, [
    blockedByRead(c.env.DB, userId),
    chatModeRead(c.env.DB, m.partyId),
  ]);
  const req = new Request(c.req.raw);
  req.headers.set("x-rz-user", userId);
  req.headers.set("x-rz-blocked", blocked.join(","));
  req.headers.set("x-rz-mode", mode);
  return room(c.env, m.partyId).fetch(req);
});

const BlockSchema = z
  .object({ userId: z.string(), username: z.string(), createdAt: z.number().int() })
  .openapi("Block");

chatRoutes.openapi(
  createRoute({
    method: "get",
    path: "/v1/blocks",
    tags: ["party"],
    security,
    summary: "Challengers you blocked",
    responses: { 200: { description: "Blocks", ...json(z.object({ blocks: z.array(BlockSchema) })) }, ...errors },
  }),
  async (c) => c.json({ blocks: await listBlocks(c.env.DB, c.get("userId")) }, 200),
);

chatRoutes.openapi(
  createRoute({
    method: "put",
    path: "/v1/blocks/{userId}",
    tags: ["party"],
    security,
    summary: "Block a Challenger: their messages are hidden from you",
    request: { params: z.object({ userId: z.string().min(1).max(64) }) },
    responses: { 204: { description: "Blocked" }, ...errors },
  }),
  async (c) => {
    const userId = c.get("userId");
    await block(c.env.DB, userId, c.req.valid("param").userId);
    await syncBlockedInRoom(c.env, userId);
    return c.body(null, 204);
  },
);

chatRoutes.openapi(
  createRoute({
    method: "delete",
    path: "/v1/blocks/{userId}",
    tags: ["party"],
    security,
    summary: "Unblock a Challenger",
    request: { params: z.object({ userId: z.string().min(1).max(64) }) },
    responses: { 204: { description: "Unblocked" }, ...errors },
  }),
  async (c) => {
    const userId = c.get("userId");
    await unblock(c.env.DB, userId, c.req.valid("param").userId);
    await syncBlockedInRoom(c.env, userId);
    return c.body(null, 204);
  },
);
