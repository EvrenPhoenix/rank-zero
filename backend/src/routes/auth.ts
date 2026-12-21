import { createRoute, OpenAPIHono, z } from "@hono/zod-openapi";
import { revokeByToken, rotateRefreshToken, type SessionMeta } from "../lib/auth/session";
import type { AuthenticationResponseJSON, RegistrationResponseJSON } from "../lib/auth/webauthn";
import { ErrorResponseSchema } from "../lib/errors";
import type { AppBindings } from "../lib/types";
import { rateLimit } from "../middleware/rate-limit";
import {
  checkUsernameAvailability,
  deletedAccountMessage,
  finishAccountRecovery,
  finishLogin,
  finishRegistration,
  startAccountRecovery,
  startLogin,
  startRegistration,
} from "../services/passkey-auth";
import {
  AuthResultWithRecoverySchema,
  ChallengeOptionsResponseSchema,
  RecoveryChallengeResponseSchema,
  TokenPairSchema,
  WebAuthnCredentialResponseSchema,
} from "./schemas";

const json = <T extends z.ZodType>(schema: T) => ({ content: { "application/json": { schema } } });
const errors = {
  400: { description: "Bad request", ...json(ErrorResponseSchema) },
  401: { description: "Not signed in", ...json(ErrorResponseSchema) },
  403: { description: "Forbidden", ...json(ErrorResponseSchema) },
  409: { description: "Conflict", ...json(ErrorResponseSchema) },
  429: { description: "Too many requests", ...json(ErrorResponseSchema) },
};

export { deletedAccountMessage as deletedMessage };

function sessionMeta(
  c: { req: { header: (name: string) => string | undefined } },
  bodyDeviceName?: string | null,
): SessionMeta {
  return {
    deviceName: bodyDeviceName ?? c.req.header("x-device-name") ?? null,
    countryCode: c.req.header("cf-ipcountry") ?? null,
  };
}

const UsernameAvailabilitySchema = z
  .object({
    username: z.string(),
    available: z.boolean(),
    valid: z.boolean(),
    code: z.enum(["ok", "taken", "too_short", "too_long", "invalid_chars", "reserved", "banned"]),
    message: z.string(),
  })
  .openapi("UsernameAvailability");

const usernameAvailable = createRoute({
  method: "get",
  path: "/v1/auth/username-available",
  tags: ["auth"],
  summary: "Check whether a username is valid and available (case-insensitive uniqueness)",
  request: { query: z.object({ username: z.string().min(1).max(40) }) },
  responses: { 200: { description: "Availability status", ...json(UsernameAvailabilitySchema) }, ...errors },
});

const registerStart = createRoute({
  method: "post",
  path: "/v1/auth/register/start",
  tags: ["auth"],
  summary: "Begin passwordless passkey registration for a username",
  request: { body: json(z.object({ username: z.string().min(1).max(40) })) },
  responses: {
    200: { description: "WebAuthn registration options", ...json(ChallengeOptionsResponseSchema) },
    ...errors,
  },
});

const registerFinish = createRoute({
  method: "post",
  path: "/v1/auth/register/finish",
  tags: ["auth"],
  summary: "Verify passkey attestation, create the account atomically, and issue a 32-character recovery key",
  request: {
    body: json(
      z.object({
        challengeId: z.string().min(8).max(64),
        response: WebAuthnCredentialResponseSchema,
        label: z.string().max(60).nullable().optional(),
        deviceName: z.string().max(80).nullable().optional(),
      }),
    ),
  },
  responses: { 201: { description: "Account created", ...json(AuthResultWithRecoverySchema) }, ...errors },
});

const loginStart = createRoute({
  method: "post",
  path: "/v1/auth/login/start",
  tags: ["auth"],
  summary: "Begin discoverable (usernameless) passkey sign-in",
  request: { body: json(z.object({ username: z.string().max(40).nullable().optional() }).optional()) },
  responses: {
    200: { description: "WebAuthn authentication options", ...json(ChallengeOptionsResponseSchema) },
    ...errors,
  },
});

const loginFinish = createRoute({
  method: "post",
  path: "/v1/auth/login/finish",
  tags: ["auth"],
  summary: "Verify passkey assertion and start a new session",
  request: {
    body: json(
      z.object({
        challengeId: z.string().min(8).max(64),
        response: WebAuthnCredentialResponseSchema,
        deviceName: z.string().max(80).nullable().optional(),
      }),
    ),
  },
  responses: { 200: { description: "Signed in", ...json(TokenPairSchema) }, ...errors },
});

const recoverStart = createRoute({
  method: "post",
  path: "/v1/auth/recover/start",
  tags: ["auth"],
  summary: "Verify username and 32-character recovery key and issue a new passkey registration challenge",
  request: {
    body: json(
      z.object({
        username: z.string().min(1).max(40),
        recoveryKey: z.string().min(1).max(120),
      }),
    ),
  },
  responses: {
    200: { description: "Recovery challenge options", ...json(RecoveryChallengeResponseSchema) },
    ...errors,
  },
});

const recoverFinish = createRoute({
  method: "post",
  path: "/v1/auth/recover/finish",
  tags: ["auth"],
  summary: "Complete recovery: replace passkeys, revoke old sessions, rotate recovery key, and sign in",
  request: {
    body: json(
      z.object({
        challengeId: z.string().min(8).max(64),
        response: WebAuthnCredentialResponseSchema,
        label: z.string().max(60).nullable().optional(),
        deviceName: z.string().max(80).nullable().optional(),
      }),
    ),
  },
  responses: { 200: { description: "Account recovered", ...json(AuthResultWithRecoverySchema) }, ...errors },
});

const refresh = createRoute({
  method: "post",
  path: "/v1/auth/refresh",
  tags: ["auth"],
  summary: "Rotate a refresh token (single-use with reuse detection and lost-reply grace window)",
  request: {
    body: json(
      z.object({
        refreshToken: z.string().min(20).max(200),
        deviceName: z.string().max(80).nullable().optional(),
      }),
    ),
  },
  responses: { 200: { description: "New tokens", ...json(TokenPairSchema) }, ...errors },
});

const logout = createRoute({
  method: "post",
  path: "/v1/auth/logout",
  tags: ["auth"],
  summary: "End the current session immediately",
  request: { body: json(z.object({ refreshToken: z.string().min(20).max(200) })) },
  responses: { 204: { description: "Signed out" }, ...errors },
});

export const authRoutes = new OpenAPIHono<AppBindings>();

authRoutes.use("/v1/auth/username-available", rateLimit("RL_USERNAME"));
for (const path of [
  "/v1/auth/register/start",
  "/v1/auth/register/finish",
  "/v1/auth/login/start",
  "/v1/auth/login/finish",
  "/v1/auth/recover/start",
  "/v1/auth/recover/finish",
  "/v1/auth/refresh",
  "/v1/auth/logout",
]) {
  authRoutes.use(path, rateLimit("RL_AUTH"));
}

authRoutes.openapi(usernameAvailable, async (c) => {
  const { username } = c.req.valid("query");
  return c.json(await checkUsernameAvailability(c.env, username), 200);
});

authRoutes.openapi(registerStart, async (c) => {
  const { username } = c.req.valid("json");
  const out = await startRegistration(c.env, username);
  return c.json(
    {
      challengeId: out.challengeId,
      expiresAt: out.expiresAt,
      options: out.options as unknown as Record<string, unknown>,
    },
    200,
  );
});

authRoutes.openapi(registerFinish, async (c) => {
  const body = c.req.valid("json");
  const out = await finishRegistration(
    c.env,
    {
      challengeId: body.challengeId,
      response: body.response as unknown as RegistrationResponseJSON,
      label: body.label,
    },
    sessionMeta(c, body.deviceName),
  );
  return c.json(out, 201);
});

authRoutes.openapi(loginStart, async (c) => {
  const body = c.req.valid("json");
  const out = await startLogin(c.env, body?.username);
  return c.json(
    {
      challengeId: out.challengeId,
      expiresAt: out.expiresAt,
      options: out.options as unknown as Record<string, unknown>,
    },
    200,
  );
});

authRoutes.openapi(loginFinish, async (c) => {
  const body = c.req.valid("json");
  const out = await finishLogin(
    c.env,
    {
      challengeId: body.challengeId,
      response: body.response as unknown as AuthenticationResponseJSON,
    },
    sessionMeta(c, body.deviceName),
  );
  return c.json(out, 200);
});

authRoutes.openapi(recoverStart, async (c) => {
  const body = c.req.valid("json");
  const out = await startAccountRecovery(c.env, body);
  return c.json(
    {
      challengeId: out.challengeId,
      expiresAt: out.expiresAt,
      username: out.username,
      options: out.options as unknown as Record<string, unknown>,
    },
    200,
  );
});

authRoutes.openapi(recoverFinish, async (c) => {
  const body = c.req.valid("json");
  const out = await finishAccountRecovery(
    c.env,
    {
      challengeId: body.challengeId,
      response: body.response as unknown as RegistrationResponseJSON,
      label: body.label,
    },
    sessionMeta(c, body.deviceName),
  );
  return c.json(out, 200);
});

authRoutes.openapi(refresh, async (c) => {
  const body = c.req.valid("json");
  const tokens = await rotateRefreshToken(c.env, body.refreshToken, sessionMeta(c, body.deviceName));
  return c.json({ ...tokens, isNewUser: false }, 200);
});

authRoutes.openapi(logout, async (c) => {
  await revokeByToken(c.env, c.req.valid("json").refreshToken);
  return c.body(null, 204);
});
