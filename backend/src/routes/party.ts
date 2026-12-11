import { createRoute, OpenAPIHono, z } from "@hono/zod-openapi";
import { ErrorResponseSchema } from "../lib/errors";
import type { AppBindings } from "../lib/types";
import { requireAuth } from "../middleware/auth";
import { rateLimit } from "../middleware/rate-limit";
import { afterMembersChanged, partyEnded } from "../services/chat";
import { findMatch, matchingSince, stopMatching } from "../services/match";
import { createParty, joinParty, leaveParty, myParty, PARTY_MAX, removeMember, renewInvite } from "../services/party";

const json = <T extends z.ZodType>(schema: T) => ({ content: { "application/json": { schema } } });
const errors = {
  400: { description: "Bad request", ...json(ErrorResponseSchema) },
  401: { description: "Not signed in", ...json(ErrorResponseSchema) },
  403: { description: "Not allowed", ...json(ErrorResponseSchema) },
  404: { description: "Not found", ...json(ErrorResponseSchema) },
  409: { description: "Conflict", ...json(ErrorResponseSchema) },
  429: { description: "Too many requests", ...json(ErrorResponseSchema) },
};
const security = [{ bearer: [] }];

const PartyMemberSchema = z
  .object({
    userId: z.string(),
    username: z.string(),
    avatarId: z.string(),
    role: z.enum(["leader", "member"]),
    rank: z.string(),
    level: z.number().int(),
    streak: z.number().int(),
    titleId: z.string().nullable(),
    today: z.enum(["done", "open", "rest"]).openapi({ description: "This member's quest for their own local today" }),
  })
  .openapi("PartyMember");

const PartySchema = z
  .object({
    id: z.string(),
    inviteCode: z.string().nullable().openapi({ description: "Share to invite; null once expired (leader renews)" }),
    inviteExpiresAt: z.string().nullable(),
    maxMembers: z.number().int().openapi({ example: PARTY_MAX }),
    members: z.array(PartyMemberSchema),
    rift: z
      .object({
        weekStart: z.string().openapi({ description: "Monday of this week (your local dates)" }),
        hp: z.number().int(),
        damage: z.number().int().openapi({ description: "Never above hp" }),
        clearedAt: z.string().nullable(),
        hits: z.array(z.object({ userId: z.string(), damage: z.number().int() })),
      })
      .openapi("Rift", { description: "The party's weekly shared boss (ADR-0014)" }),
    matched: z.boolean().openapi({ description: "Made by matchmaking (strangers): signals-only chat" }),
  })
  .openapi("Party");

const PartyResponse = z.object({
  party: PartySchema.nullable(),
  matchingSince: z.string().nullable().optional().openapi({ description: "Set while you wait for a match (GET only)" }),
});

export const partyRoutes = new OpenAPIHono<AppBindings>();
partyRoutes.use("/v1/party", requireAuth);
partyRoutes.use("/v1/party/*", requireAuth);
// Per-user limit on top of the per-IP one: invite codes can't be guessed at speed.
partyRoutes.use(
  "/v1/party",
  rateLimit("RL_SOCIAL", (c) => c.get("userId")),
);
partyRoutes.use(
  "/v1/party/*",
  rateLimit("RL_SOCIAL", (c) => c.get("userId")),
);

partyRoutes.openapi(
  createRoute({
    method: "get",
    path: "/v1/party",
    tags: ["party"],
    security,
    summary: "Your party, or null",
    responses: { 200: { description: "Party", ...json(PartyResponse) }, ...errors },
  }),
  async (c) => {
    const userId = c.get("userId");
    const party = await myParty(c.env.DB, userId);
    const since = party ? null : await matchingSince(c.env.DB, userId);
    return c.json({ party, matchingSince: since === null ? null : new Date(since).toISOString() }, 200);
  },
);

const MatchResponse = z
  .object({
    status: z.enum(["matched", "waiting"]),
    party: PartySchema.nullable(),
    waitingSince: z.string().nullable(),
  })
  .openapi("MatchResult");

partyRoutes.openapi(
  createRoute({
    method: "post",
    path: "/v1/party/match",
    tags: ["party"],
    security,
    summary: "Find a party (18+): join a matched party, make one with someone waiting, or wait",
    responses: { 200: { description: "Matched or waiting", ...json(MatchResponse) }, ...errors },
  }),
  async (c) => {
    const r = await findMatch(c.env.DB, c.get("userId"));
    if (r.status === "matched") {
      await afterMembersChanged(c.env, r.party.id);
      return c.json({ status: r.status, party: r.party, waitingSince: null }, 200);
    }
    return c.json({ status: r.status, party: null, waitingSince: new Date(r.since).toISOString() }, 200);
  },
);

partyRoutes.openapi(
  createRoute({
    method: "delete",
    path: "/v1/party/match",
    tags: ["party"],
    security,
    summary: "Stop looking for a party",
    responses: { 204: { description: "Stopped" }, ...errors },
  }),
  async (c) => {
    await stopMatching(c.env.DB, c.get("userId"));
    return c.body(null, 204);
  },
);

partyRoutes.openapi(
  createRoute({
    method: "post",
    path: "/v1/party",
    tags: ["party"],
    security,
    summary: "Create a party (you lead it) with a fresh invite code",
    responses: { 201: { description: "Created", ...json(PartyResponse) }, ...errors },
  }),
  async (c) => c.json({ party: await createParty(c.env.DB, c.get("userId")) }, 201),
);

partyRoutes.openapi(
  createRoute({
    method: "post",
    path: "/v1/party/join",
    tags: ["party"],
    security,
    summary: "Join a party with its invite code",
    request: { body: json(z.object({ code: z.string().min(4).max(20) })) },
    responses: { 200: { description: "Joined", ...json(PartyResponse) }, ...errors },
  }),
  async (c) => {
    const party = await joinParty(c.env.DB, c.get("userId"), c.req.valid("json").code);
    await afterMembersChanged(c.env, party.id);
    return c.json({ party }, 200);
  },
);

partyRoutes.openapi(
  createRoute({
    method: "post",
    path: "/v1/party/leave",
    tags: ["party"],
    security,
    summary: "Leave your party (a leaving leader hands over; the last one out ends it)",
    responses: { 204: { description: "Left" }, ...errors },
  }),
  async (c) => {
    const userId = c.get("userId");
    const left = await leaveParty(c.env.DB, userId);
    if (left?.ended) await partyEnded(c.env, left.partyId);
    else if (left) await afterMembersChanged(c.env, left.partyId, userId);
    return c.body(null, 204);
  },
);

partyRoutes.openapi(
  createRoute({
    method: "post",
    path: "/v1/party/invite",
    tags: ["party"],
    security,
    summary: "New invite code (leader only); the old one stops working",
    responses: { 200: { description: "Renewed", ...json(PartyResponse) }, ...errors },
  }),
  async (c) => c.json({ party: await renewInvite(c.env.DB, c.get("userId")) }, 200),
);

partyRoutes.openapi(
  createRoute({
    method: "delete",
    path: "/v1/party/members/{userId}",
    tags: ["party"],
    security,
    summary: "Remove a member (leader only)",
    request: { params: z.object({ userId: z.string().min(1).max(64) }) },
    responses: { 200: { description: "Removed", ...json(PartyResponse) }, ...errors },
  }),
  async (c) => {
    const memberId = c.req.valid("param").userId;
    const party = await removeMember(c.env.DB, c.get("userId"), memberId);
    await afterMembersChanged(c.env, party.id, memberId);
    return c.json({ party }, 200);
  },
);
