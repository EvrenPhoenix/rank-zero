import { createRoute, OpenAPIHono, z } from "@hono/zod-openapi";
import avatarsJson from "../../../shared/game-config/avatars.json";
import { gameConfig as cfg, placeAwakening, restDays, validateTrainingDays } from "../domain/game";
import { validateUsername } from "../lib/auth/username";
import { listSessions, revokeOtherSessions, revokeSessionForUser } from "../lib/auth/session";
import type { AuthenticationResponseJSON, RegistrationResponseJSON } from "../lib/auth/webauthn";
import { AppError, ErrorResponseSchema, isUniqueError } from "../lib/errors";
import { isValidTimeZone, localDate } from "../lib/time";
import type { AppBindings } from "../lib/types";
import { isAiEnabled } from "../ai/guard";
import { requireAuth } from "../middleware/auth";
import { rateLimit } from "../middleware/rate-limit";
import { deleteChatOf, exportChatOf, afterMembersChanged, partyEnded } from "../services/chat";
import {
  changeUsername,
  confirmRecoveryKeySaved,
  consumeReauthGrant,
  finishAddPasskey,
  finishReauth,
  getRecoveryKeyStatus,
  isUsernameTaken,
  listPasskeys,
  regenerateRecoveryKey,
  removePasskey,
  startAddPasskey,
  startReauth,
} from "../services/passkey-auth";
import { leaveParty } from "../services/party";
import { getSettings, readTogether, saveTrackStmt, settingsRead } from "../services/player";
import { buildStatus } from "../services/status";
import {
  ActiveSessionSchema,
  ChallengeOptionsResponseSchema,
  LimitationEnum,
  MeSchema,
  PasskeyInfoSchema,
  ProfileSchema,
  ReauthScopeEnum,
  RecoveryKeyStatusSchema,
  SettingsSchema,
  StatusSchema,
  TrackStateSchema,
  WebAuthnCredentialResponseSchema,
} from "./schemas";

export { validateUsername };

const json = <T extends z.ZodType>(schema: T) => ({ content: { "application/json": { schema } } });
const errors = {
  400: { description: "Bad request", ...json(ErrorResponseSchema) },
  401: { description: "Not signed in", ...json(ErrorResponseSchema) },
  403: { description: "Forbidden", ...json(ErrorResponseSchema) },
  404: { description: "Not found", ...json(ErrorResponseSchema) },
  409: { description: "Conflict", ...json(ErrorResponseSchema) },
  429: { description: "Too many requests", ...json(ErrorResponseSchema) },
};
const security = [{ bearer: [] }];
const AVATAR_IDS = avatarsJson.avatars.map((a) => a.id) as [string, ...string[]];
const GOALS = ["strength", "energy", "habit", "mobility", "confidence", "stress"] as const;

/** The signed-in player's local date (`requireAuth` read their time zone). */
function today(c: { get: (k: "timezone") => string }) {
  return localDate(c.get("timezone"));
}

export const meRoutes = new OpenAPIHono<AppBindings>();
meRoutes.use("/v1/me", requireAuth);
meRoutes.use("/v1/me/*", requireAuth);
meRoutes.use("/v1/awakening", requireAuth);
meRoutes.use("/v1/status", requireAuth);
for (const path of [
  "/v1/me/reauth/start",
  "/v1/me/reauth/finish",
  "/v1/me/passkeys/start",
  "/v1/me/passkeys/finish",
  "/v1/me/username",
  "/v1/me/recovery-key/regenerate",
]) {
  meRoutes.use(path, rateLimit("RL_AUTH"));
}
meRoutes.use("/v1/me/passkeys/:id", async (c, next) => {
  if (c.req.method === "DELETE") return rateLimit("RL_AUTH")(c, next);
  return next();
});
meRoutes.use("/v1/me", async (c, next) => {
  if (c.req.method === "DELETE") return rateLimit("RL_AUTH")(c, next);
  return next();
});

meRoutes.openapi(
  createRoute({
    method: "get",
    path: "/v1/me",
    tags: ["me"],
    security,
    summary: "Who am I + onboarding state",
    responses: { 200: { description: "Me", ...json(MeSchema) }, ...errors },
  }),
  async (c) => {
    const userId = c.get("userId");
    const db = c.env.DB;
    // One round trip for these, one for the status.
    const [acct, passkeyAgg, rkRow, p, s] = await readTogether(db, [
      {
        stmt: db.prepare("SELECT username FROM accounts WHERE user_id = ?").bind(userId),
        parse: (rows) => rows[0] as { username: string } | undefined,
      },
      {
        stmt: db.prepare("SELECT COUNT(*) AS n FROM passkeys WHERE user_id = ?").bind(userId),
        parse: (rows) => (rows[0] as { n: number } | undefined)?.n ?? 0,
      },
      {
        stmt: db
          .prepare("SELECT issued_at, confirmed_at FROM recovery_keys WHERE user_id = ? AND status = 'active'")
          .bind(userId),
        parse: (rows) => rows[0] as { issued_at: number; confirmed_at: number | null } | undefined,
      },
      {
        stmt: db
          .prepare("SELECT username, avatar_id, visibility, equipped_title_id FROM profiles WHERE user_id = ?")
          .bind(userId),
        parse: (rows) =>
          rows[0] as
            | {
                username: string;
                avatar_id: string;
                visibility: "public" | "friends" | "private";
                equipped_title_id: string | null;
              }
            | undefined,
      },
      settingsRead(db, userId),
    ]);
    const tz = c.get("timezone");
    const t = localDate(tz);
    return c.json(
      {
        userId,
        username: acct?.username ?? p?.username ?? null,
        passkeyCount: passkeyAgg,
        recoveryKeyConfirmed: rkRow ? rkRow.confirmed_at !== null : false,
        recoveryKeyIssuedAt: rkRow?.issued_at ?? null,
        profile: p
          ? {
              username: p.username,
              avatarId: p.avatar_id,
              visibility: p.visibility,
              equippedTitleId: p.equipped_title_id,
            }
          : null,
        settings: s
          ? {
              goals: s.goals,
              limitations: s.limitations,
              limitationsNote: s.limitationsNote,
              trainingDays: s.trainingDays,
              restDays: restDays(cfg, s.trainingDays),
              reminderTime: s.reminderTime,
              timezone: tz,
              healthConsent: s.healthConsentAt !== null,
              startDate: s.startDate,
              aiTuning: s.aiTuningAt !== null,
              aiPersonal: s.aiPersonalAt !== null,
            }
          : null,
        awakened: !!s?.startDate,
        aiAvailable: isAiEnabled(c.env),
        today: t,
        status: await buildStatus(db, userId, t),
      },
      200,
    );
  },
);

meRoutes.openapi(
  createRoute({
    method: "put",
    path: "/v1/me/profile",
    tags: ["me"],
    security,
    summary:
      "Set built-in avatar, visibility and confirm age (13+); username changes require fresh passkey verification",
    request: {
      body: json(
        z.object({
          username: z.string().max(20),
          avatarId: z.enum(AVATAR_IDS),
          visibility: z.enum(["public", "friends", "private"]).default("friends"),
          birthYear: z.number().int().min(1900).max(2100),
        }),
      ),
    },
    responses: { 200: { description: "Saved", ...json(ProfileSchema) }, ...errors },
  }),
  async (c) => {
    const userId = c.get("userId");
    const b = c.req.valid("json");
    validateUsername(b.username);
    if (new Date().getUTCFullYear() - b.birthYear < 13)
      throw new AppError("forbidden", "Rank Zero is for ages 13 and up.");
    const acct = await c.env.DB.prepare("SELECT username FROM accounts WHERE user_id = ?")
      .bind(userId)
      .first<{ username: string }>();
    if (acct && b.username !== acct.username) {
      throw new AppError(
        "bad_request",
        "To change your username, use Account & Security and confirm with your passkey.",
      );
    }
    if (await isUsernameTaken(c.env, b.username.toLowerCase(), userId)) {
      throw new AppError("conflict", "Username already taken");
    }
    const now = Date.now();
    await c.env.DB.batch([
      c.env.DB.prepare(
        `INSERT INTO profiles (user_id, username, username_lower, avatar_id, visibility, updated_at) VALUES (?, ?, ?, ?, ?, ?)
         ON CONFLICT (user_id) DO UPDATE SET username = excluded.username, username_lower = excluded.username_lower,
           avatar_id = excluded.avatar_id, visibility = excluded.visibility, updated_at = excluded.updated_at`,
      ).bind(userId, b.username, b.username.toLowerCase(), b.avatarId, b.visibility, now),
      c.env.DB.prepare("UPDATE users SET birth_year = ?, updated_at = ? WHERE id = ?").bind(b.birthYear, now, userId),
    ]).catch((e: unknown) => {
      if (isUniqueError(e, "profiles.username_lower")) throw new AppError("conflict", "Username already taken");
      throw e;
    });
    const eq = await c.env.DB.prepare("SELECT equipped_title_id FROM profiles WHERE user_id = ?")
      .bind(userId)
      .first<{ equipped_title_id: string | null }>();
    return c.json(
      {
        username: b.username,
        avatarId: b.avatarId,
        visibility: b.visibility,
        equippedTitleId: eq?.equipped_title_id ?? null,
      },
      200,
    );
  },
);

meRoutes.openapi(
  createRoute({
    method: "put",
    path: "/v1/me/settings",
    tags: ["me"],
    security,
    summary: "Goals, limitations (health data: needs consent), training days, reminder, timezone",
    request: {
      body: json(
        z.object({
          goals: z.array(z.enum(GOALS)).max(6),
          limitations: z.array(LimitationEnum).max(6),
          limitationsNote: z.string().max(200).nullable().optional(),
          trainingDays: z.array(z.number().int().min(1).max(7)).max(7),
          reminderTime: z
            .string()
            .regex(/^([01]\d|2[0-3]):[0-5]\d$/)
            .nullable()
            .optional(),
          timezone: z.string().max(64),
          healthConsent: z
            .literal(true)
            .openapi({ description: "Explicit consent to process injury/pain information" }),
        }),
      ),
    },
    responses: { 200: { description: "Saved", ...json(SettingsSchema) }, ...errors },
  }),
  async (c) => {
    const userId = c.get("userId");
    const b = c.req.valid("json");
    const current = await getSettings(c.env.DB, userId);
    const startDate = current?.startDate ?? null;
    try {
      validateTrainingDays(cfg, b.trainingDays);
    } catch (e) {
      throw new AppError("bad_request", (e as Error).message);
    }
    if (!isValidTimeZone(b.timezone)) throw new AppError("bad_request", "Unknown timezone");
    const now = Date.now();
    const days = [...b.trainingDays].sort((x, y) => x - y);
    await c.env.DB.batch([
      c.env.DB.prepare(
        `INSERT INTO player_settings (user_id, goals_json, limitations_json, limitations_note, training_days_json, days_per_week, reminder_time, health_consent_at, updated_at)
         VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
         ON CONFLICT (user_id) DO UPDATE SET goals_json = excluded.goals_json, limitations_json = excluded.limitations_json,
           limitations_note = excluded.limitations_note, training_days_json = excluded.training_days_json, days_per_week = excluded.days_per_week,
           reminder_time = excluded.reminder_time, health_consent_at = COALESCE(player_settings.health_consent_at, excluded.health_consent_at),
           updated_at = excluded.updated_at`,
      ).bind(
        userId,
        JSON.stringify(b.goals),
        JSON.stringify(b.limitations),
        b.limitationsNote ?? null,
        JSON.stringify(days),
        days.length,
        b.reminderTime ?? null,
        now,
        now,
      ),
      c.env.DB.prepare("UPDATE users SET timezone = ?, updated_at = ? WHERE id = ?").bind(b.timezone, now, userId),
      // schedule/limitation changes affect upcoming quests
      c.env.DB.prepare("UPDATE player_stats SET state_version = state_version + 1 WHERE user_id = ?").bind(userId),
    ]);
    return c.json(
      {
        goals: b.goals,
        limitations: b.limitations,
        limitationsNote: b.limitationsNote ?? null,
        trainingDays: days,
        restDays: restDays(cfg, days),
        reminderTime: b.reminderTime ?? null,
        timezone: b.timezone,
        healthConsent: true,
        startDate,
        aiTuning: (current?.aiTuningAt ?? null) !== null,
        aiPersonal: (current?.aiPersonalAt ?? null) !== null,
      },
      200,
    );
  },
);

meRoutes.openapi(
  createRoute({
    method: "put",
    path: "/v1/me/timezone",
    tags: ["me"],
    security,
    summary: "Follow the phone's time zone (after travel or a move): the Challenger's 'today' moves with it",
    request: { body: json(z.object({ timezone: z.string().min(1).max(64) })) },
    responses: {
      200: {
        description: "Saved",
        ...json(z.object({ timezone: z.string(), today: z.string().openapi({ example: "2026-12-13" }) })),
      },
      ...errors,
    },
  }),
  async (c) => {
    const { timezone } = c.req.valid("json");
    if (!isValidTimeZone(timezone)) throw new AppError("bad_request", "Unknown timezone");
    // Only the zone: quests are planned per date, so nothing upcoming has to be rebuilt.
    await c.env.DB.prepare("UPDATE users SET timezone = ?, updated_at = ? WHERE id = ? AND timezone <> ?")
      .bind(timezone, Date.now(), c.get("userId"), timezone)
      .run();
    return c.json({ timezone, today: localDate(timezone) }, 200);
  },
);

const AwakeningResultSchema = z
  .object({
    tracks: z.array(TrackStateSchema),
    stats: z.object({
      strength: z.number().int(),
      endurance: z.number().int(),
      agility: z.number().int(),
      vitality: z.number().int(),
    }),
    rank: z.literal("F"),
    startDate: z.string(),
  })
  .openapi("AwakeningResult");

meRoutes.openapi(
  createRoute({
    method: "post",
    path: "/v1/awakening",
    tags: ["game"],
    security,
    summary: "Submit the Awakening test: sets starting stages, stats and Rank F",
    request: {
      body: json(
        z.object({
          pushups: z.number().int().min(0).max(500),
          pushupsPartial: z.boolean(),
          squats: z.number().int().min(0).max(1000),
          coreReps: z.number().int().min(0).max(1000),
          cardioMinutes: z.number().int().min(0).max(300),
          cardioMode: z.enum(["walk", "jog"]),
        }),
      ),
    },
    responses: { 200: { description: "Awakened", ...json(AwakeningResultSchema) }, ...errors },
  }),
  async (c) => {
    const userId = c.get("userId");
    const db = c.env.DB;
    const settings = await getSettings(db, userId);
    if (!settings) throw new AppError("conflict", "Set up your schedule first.");
    const completed = await db
      .prepare("SELECT COUNT(*) AS n FROM daily_quests WHERE user_id = ? AND completed_at IS NOT NULL")
      .bind(userId)
      .first<{ n: number }>();
    if ((completed?.n ?? 0) > 0)
      throw new AppError("conflict", "The Awakening can only be redone before your first quest.");
    const a = c.req.valid("json");
    const placed = placeAwakening({ ...a, limitations: settings.limitations });
    const start = today(c);
    const now = Date.now();
    await db.batch([
      db.prepare("DELETE FROM daily_quests WHERE user_id = ?").bind(userId),
      db
        .prepare(
          "INSERT INTO awakening_results (id, user_id, pushups, pushups_partial, squats, core_reps, cardio_minutes, cardio_mode, taken_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
        )
        .bind(
          crypto.randomUUID(),
          userId,
          a.pushups,
          a.pushupsPartial ? 1 : 0,
          a.squats,
          a.coreReps,
          a.cardioMinutes,
          a.cardioMode,
          now,
        ),
      ...placed.tracks.map((t) => saveTrackStmt(db, userId, t)),
      db
        .prepare(
          `INSERT INTO player_stats (user_id, level, xp, strength, endurance, agility, vitality, rank, streak, best_streak, state_version, updated_at)
         VALUES (?, 1, 0, ?, ?, ?, ?, 'F', 0, 0, 1, ?)
         ON CONFLICT (user_id) DO UPDATE SET level = 1, xp = 0, strength = excluded.strength, endurance = excluded.endurance,
           agility = excluded.agility, vitality = excluded.vitality, rank = 'F', streak = 0, best_streak = 0,
           state_version = player_stats.state_version + 1, updated_at = excluded.updated_at`,
        )
        .bind(userId, placed.stats.strength, placed.stats.endurance, placed.stats.agility, placed.stats.vitality, now),
      db
        .prepare("UPDATE player_settings SET start_date = ?, updated_at = ? WHERE user_id = ?")
        .bind(start, now, userId),
    ]);
    return c.json(
      {
        tracks: placed.tracks.map((t) => ({
          track: t.track,
          stage: t.stage,
          exerciseId: cfg.ladders.tracks[t.track][t.stage]!.id,
          amounts: t.amounts,
          stageCount: cfg.ladders.tracks[t.track].length,
          hits: t.hits,
          hardStreak: t.hardStreak,
        })),
        stats: placed.stats,
        rank: "F" as const,
        startDate: start,
      },
      200,
    );
  },
);

meRoutes.openapi(
  createRoute({
    method: "get",
    path: "/v1/status",
    tags: ["game"],
    security,
    summary: "Status window",
    responses: { 200: { description: "Status", ...json(StatusSchema) }, ...errors },
  }),
  async (c) => {
    const status = await buildStatus(c.env.DB, c.get("userId"), today(c));
    if (!status) throw new AppError("conflict", "Complete the Awakening first.");
    return c.json(status, 200);
  },
);

meRoutes.openapi(
  createRoute({
    method: "put",
    path: "/v1/me/title",
    tags: ["me"],
    security,
    summary: "Equip an unlocked title (or null to clear)",
    request: { body: json(z.object({ titleId: z.string().max(64).nullable() })) },
    responses: {
      200: { description: "Equipped", ...json(z.object({ equippedTitleId: z.string().nullable() })) },
      ...errors,
    },
  }),
  async (c) => {
    const userId = c.get("userId");
    const { titleId } = c.req.valid("json");
    if (titleId) {
      const owned = await c.env.DB.prepare("SELECT 1 FROM player_titles WHERE user_id = ? AND title_id = ?")
        .bind(userId, titleId)
        .first();
      if (!owned) throw new AppError("forbidden", "You haven't unlocked that title yet.");
    }
    const r = await c.env.DB.prepare("UPDATE profiles SET equipped_title_id = ?, updated_at = ? WHERE user_id = ?")
      .bind(titleId, Date.now(), userId)
      .run();
    if (r.meta.changes === 0) throw new AppError("conflict", "Create your profile first.");
    return c.json({ equippedTitleId: titleId }, 200);
  },
);

meRoutes.openapi(
  createRoute({
    method: "put",
    path: "/v1/me/ai-tuning",
    tags: ["me"],
    security,
    summary: "Switch System tuning (AI) on or off for this Challenger (opt-in, off by default)",
    request: { body: json(z.object({ enabled: z.boolean() })) },
    responses: {
      200: { description: "Saved", ...json(z.object({ aiTuning: z.boolean(), aiPersonal: z.boolean() })) },
      ...errors,
    },
  }),
  async (c) => {
    const userId = c.get("userId");
    const { enabled } = c.req.valid("json");
    // Keep the first opt-in time while it stays on; clear it (and Personalisation) when switched off.
    const row = await c.env.DB.prepare(
      `UPDATE player_settings SET ai_tuning_at = CASE WHEN ? THEN COALESCE(ai_tuning_at, ?) ELSE NULL END,
         ai_personal_at = CASE WHEN ? THEN ai_personal_at ELSE NULL END, updated_at = ?
       WHERE user_id = ? RETURNING ai_personal_at`,
    )
      .bind(enabled ? 1 : 0, Date.now(), enabled ? 1 : 0, Date.now(), userId)
      .first<{ ai_personal_at: number | null }>();
    if (!row) throw new AppError("conflict", "Save your settings first.");
    return c.json({ aiTuning: enabled, aiPersonal: row.ai_personal_at !== null }, 200);
  },
);

meRoutes.openapi(
  createRoute({
    method: "put",
    path: "/v1/me/ai-personal",
    tags: ["me"],
    security,
    summary:
      "Switch Personalisation on or off: System tuning also uses goals, limitations and the note (opt-in, needs System tuning)",
    request: { body: json(z.object({ enabled: z.boolean() })) },
    responses: {
      200: { description: "Saved", ...json(z.object({ aiPersonal: z.boolean() })) },
      ...errors,
    },
  }),
  async (c) => {
    const userId = c.get("userId");
    const { enabled } = c.req.valid("json");
    const r = await c.env.DB.prepare(
      `UPDATE player_settings SET ai_personal_at = CASE WHEN ? THEN COALESCE(ai_personal_at, ?) ELSE NULL END, updated_at = ?
       WHERE user_id = ? AND (? = 0 OR ai_tuning_at IS NOT NULL)`,
    )
      .bind(enabled ? 1 : 0, Date.now(), Date.now(), userId, enabled ? 1 : 0)
      .run();
    if (r.meta.changes === 0) {
      const settings = await getSettings(c.env.DB, userId);
      throw new AppError("conflict", settings ? "Turn on System tuning first." : "Save your settings first.");
    }
    return c.json({ aiPersonal: enabled }, 200);
  },
);

export const EXPORT_TABLES = [
  ["users", "id"],
  ["accounts", "user_id"],
  ["profiles", "user_id"],
  ["player_settings", "user_id"],
  ["awakening_results", "user_id"],
  ["track_progress", "user_id"],
  ["personal_bests", "user_id"],
  ["daily_quests", "user_id"],
  ["checkins", "user_id"],
  ["xp_events", "user_id"],
  ["player_stats", "user_id"],
  ["rank_history", "user_id"],
  ["player_titles", "user_id"],
  ["party_members", "user_id"],
  ["rift_hits", "user_id"],
  ["blocks", "user_id"],
  ["reports", "reporter_id"],
  ["match_queue", "user_id"],
  ["ai_generations", "user_id"],
  ["sync_ops", "user_id"],
] as const;

/**
 * Columns that point at a Challenger but stay out of their export, and why. A test checks that every
 * column referring to `users` is either exported or listed here, so a new table can't be forgotten.
 */
export const NOT_EXPORTED: Record<string, string> = {
  "refresh_tokens.user_id": "sign-in session credentials (hashes of refresh tokens), never exported",
  "passkeys.user_id": "WebAuthn public keys and authenticator counters, never exported",
  "recovery_keys.user_id": "non-reversible recovery key verifiers, never exported",
  "auth_challenges.user_id": "short-lived single-use WebAuthn challenges, never exported",
  "reauth_grants.user_id": "short-lived single-use re-authentication grant hashes, never exported",
  "chat_authors.user_id": "which party chats hold their messages; the messages themselves are exported",
  "blocks.blocked_id": "who blocked them belongs to the one who blocked",
};

async function deleteAccountForUser(env: Env, userId: string): Promise<void> {
  const now = Date.now();
  await env.DB.batch([
    env.DB.prepare("UPDATE users SET deleted_at = ?, updated_at = ? WHERE id = ?").bind(now, now, userId),
    env.DB.prepare("UPDATE profiles SET visibility = 'private' WHERE user_id = ?").bind(userId),
    env.DB.prepare("UPDATE refresh_tokens SET revoked_at = ? WHERE user_id = ? AND revoked_at IS NULL").bind(
      now,
      userId,
    ),
    env.DB.prepare(
      "UPDATE recovery_keys SET status = 'revoked', revoked_at = ? WHERE user_id = ? AND status = 'active'",
    ).bind(now, userId),
    env.DB.prepare("DELETE FROM auth_challenges WHERE user_id = ?").bind(userId),
    env.DB.prepare("DELETE FROM reauth_grants WHERE user_id = ?").bind(userId),
    env.DB.prepare("DELETE FROM match_queue WHERE user_id = ?").bind(userId),
  ]);
  // Gone from the party at once (a leader hands over), not only at the 30-day purge,
  // and their chat messages with it (ADR-0014).
  const left = await leaveParty(env.DB, userId);
  if (left?.ended) await partyEnded(env, left.partyId);
  else if (left) await afterMembersChanged(env, left.partyId, userId);
  await deleteChatOf(env, userId);
}

// ------------------------------------------------------------------ fresh re-authentication

meRoutes.openapi(
  createRoute({
    method: "post",
    path: "/v1/me/reauth/start",
    tags: ["me"],
    security,
    summary: "Begin fresh passkey verification for a sensitive account action",
    responses: {
      200: { description: "WebAuthn authentication options", ...json(ChallengeOptionsResponseSchema) },
      ...errors,
    },
  }),
  async (c) => {
    const out = await startReauth(c.env, c.get("userId"));
    return c.json(
      {
        challengeId: out.challengeId,
        expiresAt: out.expiresAt,
        options: out.options as unknown as Record<string, unknown>,
      },
      200,
    );
  },
);

meRoutes.openapi(
  createRoute({
    method: "post",
    path: "/v1/me/reauth/finish",
    tags: ["me"],
    security,
    summary: "Complete fresh passkey verification and receive a single-use, scoped re-auth token",
    request: {
      body: json(
        z.object({
          challengeId: z.string().min(8).max(64),
          scope: ReauthScopeEnum,
          response: WebAuthnCredentialResponseSchema,
        }),
      ),
    },
    responses: {
      200: {
        description: "Re-authentication grant",
        ...json(z.object({ reauthToken: z.string(), scope: ReauthScopeEnum, expiresAt: z.number().int() })),
      },
      ...errors,
    },
  }),
  async (c) => {
    const b = c.req.valid("json");
    const out = await finishReauth(c.env, c.get("userId"), {
      challengeId: b.challengeId,
      scope: b.scope,
      response: b.response as unknown as AuthenticationResponseJSON,
    });
    return c.json(out, 200);
  },
);

// ------------------------------------------------------------------ username change

meRoutes.openapi(
  createRoute({
    method: "put",
    path: "/v1/me/username",
    tags: ["me"],
    security,
    summary: "Change username (requires fresh passkey verification; internal account ID and progress are preserved)",
    request: {
      body: json(
        z.object({
          username: z.string().min(1).max(40),
          reauthToken: z.string().min(20).max(200),
        }),
      ),
    },
    responses: { 200: { description: "Username updated", ...json(z.object({ username: z.string() })) }, ...errors },
  }),
  async (c) => {
    const b = c.req.valid("json");
    return c.json(await changeUsername(c.env, c.get("userId"), b.username, b.reauthToken), 200);
  },
);

// ------------------------------------------------------------------ passkeys

meRoutes.openapi(
  createRoute({
    method: "get",
    path: "/v1/me/passkeys",
    tags: ["me"],
    security,
    summary: "List passkeys registered on this account",
    responses: { 200: { description: "Registered passkeys", ...json(z.array(PasskeyInfoSchema)) }, ...errors },
  }),
  async (c) => {
    return c.json(await listPasskeys(c.env, c.get("userId")), 200);
  },
);

meRoutes.openapi(
  createRoute({
    method: "post",
    path: "/v1/me/passkeys/start",
    tags: ["me"],
    security,
    summary: "Begin adding an additional passkey (requires fresh passkey verification)",
    request: { body: json(z.object({ reauthToken: z.string().min(20).max(200) })) },
    responses: {
      200: { description: "WebAuthn registration options", ...json(ChallengeOptionsResponseSchema) },
      ...errors,
    },
  }),
  async (c) => {
    const out = await startAddPasskey(c.env, c.get("userId"), c.req.valid("json").reauthToken);
    return c.json(
      {
        challengeId: out.challengeId,
        expiresAt: out.expiresAt,
        options: out.options as unknown as Record<string, unknown>,
      },
      200,
    );
  },
);

meRoutes.openapi(
  createRoute({
    method: "post",
    path: "/v1/me/passkeys/finish",
    tags: ["me"],
    security,
    summary: "Verify and store an additional passkey",
    request: {
      body: json(
        z.object({
          challengeId: z.string().min(8).max(64),
          response: WebAuthnCredentialResponseSchema,
          label: z.string().max(60).nullable().optional(),
        }),
      ),
    },
    responses: { 201: { description: "Passkey added", ...json(PasskeyInfoSchema) }, ...errors },
  }),
  async (c) => {
    const b = c.req.valid("json");
    const out = await finishAddPasskey(
      c.env,
      c.get("userId"),
      {
        challengeId: b.challengeId,
        response: b.response as unknown as RegistrationResponseJSON,
        label: b.label,
      },
      { deviceName: c.req.header("x-device-name") ?? null },
    );
    return c.json(out, 201);
  },
);

meRoutes.openapi(
  createRoute({
    method: "delete",
    path: "/v1/me/passkeys/{id}",
    tags: ["me"],
    security,
    summary: "Remove a passkey (requires fresh passkey verification; cannot remove the final passkey)",
    request: {
      params: z.object({ id: z.string().min(8).max(64) }),
      headers: z.object({ "x-reauth-token": z.string().min(20).max(200) }),
    },
    responses: { 204: { description: "Passkey removed" }, ...errors },
  }),
  async (c) => {
    const { id } = c.req.valid("param");
    const { "x-reauth-token": reauthToken } = c.req.valid("header");
    await removePasskey(c.env, c.get("userId"), id, reauthToken);
    return c.body(null, 204);
  },
);

// ------------------------------------------------------------------ active sessions

meRoutes.openapi(
  createRoute({
    method: "get",
    path: "/v1/me/sessions",
    tags: ["me"],
    security,
    summary: "List active sessions across devices",
    responses: { 200: { description: "Active sessions", ...json(z.array(ActiveSessionSchema)) }, ...errors },
  }),
  async (c) => {
    return c.json(await listSessions(c.env, c.get("userId"), c.get("sessionId")), 200);
  },
);

meRoutes.openapi(
  createRoute({
    method: "delete",
    path: "/v1/me/sessions/{sessionId}",
    tags: ["me"],
    security,
    summary: "Sign out of a specific session immediately",
    request: { params: z.object({ sessionId: z.string().min(8).max(64) }) },
    responses: { 204: { description: "Session revoked" }, ...errors },
  }),
  async (c) => {
    const { sessionId } = c.req.valid("param");
    const revoked = await revokeSessionForUser(c.env, c.get("userId"), sessionId);
    if (!revoked) throw new AppError("not_found", "Session not found.");
    return c.body(null, 204);
  },
);

meRoutes.openapi(
  createRoute({
    method: "post",
    path: "/v1/me/sessions/revoke-others",
    tags: ["me"],
    security,
    summary: "Sign out of every other session except the current device",
    responses: {
      200: { description: "Other sessions revoked", ...json(z.object({ revokedCount: z.number().int() })) },
      ...errors,
    },
  }),
  async (c) => {
    const revokedCount = await revokeOtherSessions(c.env, c.get("userId"), c.get("sessionId"));
    return c.json({ revokedCount }, 200);
  },
);

// ------------------------------------------------------------------ recovery key lifecycle

meRoutes.openapi(
  createRoute({
    method: "get",
    path: "/v1/me/recovery-key/status",
    tags: ["me"],
    security,
    summary: "Check whether an active 32-character recovery key exists and has been confirmed",
    responses: { 200: { description: "Recovery key status", ...json(RecoveryKeyStatusSchema) }, ...errors },
  }),
  async (c) => {
    return c.json(await getRecoveryKeyStatus(c.env, c.get("userId")), 200);
  },
);

meRoutes.openapi(
  createRoute({
    method: "post",
    path: "/v1/me/recovery-key/confirm",
    tags: ["me"],
    security,
    summary: "Mark the current active recovery key as saved by the user",
    responses: { 200: { description: "Confirmed", ...json(z.object({ confirmed: z.literal(true) })) }, ...errors },
  }),
  async (c) => {
    return c.json(await confirmRecoveryKeySaved(c.env, c.get("userId")), 200);
  },
);

meRoutes.openapi(
  createRoute({
    method: "post",
    path: "/v1/me/recovery-key/regenerate",
    tags: ["me"],
    security,
    summary:
      "Issue a new 32-character recovery key and immediately invalidate the previous one (requires fresh passkey verification)",
    request: { body: json(z.object({ reauthToken: z.string().min(20).max(200) })) },
    responses: {
      200: {
        description: "New recovery key (displayed once)",
        ...json(z.object({ recoveryKey: z.string(), issuedAt: z.number().int() })),
      },
      ...errors,
    },
  }),
  async (c) => {
    return c.json(await regenerateRecoveryKey(c.env, c.get("userId"), c.req.valid("json").reauthToken), 200);
  },
);

// ------------------------------------------------------------------ export & delete

meRoutes.openapi(
  createRoute({
    method: "get",
    path: "/v1/me/export",
    tags: ["me"],
    security,
    summary: "Download all your data (GDPR)",
    responses: {
      200: {
        description: "Everything we store about you",
        ...json(z.record(z.string(), z.array(z.record(z.string(), z.unknown())))),
      },
      ...errors,
    },
  }),
  async (c) => {
    const userId = c.get("userId");
    const db = c.env.DB;
    const tables = await db.batch<Record<string, unknown>>([
      ...EXPORT_TABLES.map(([table, col]) => db.prepare(`SELECT * FROM ${table} WHERE ${col} = ?`).bind(userId)),
      db
        .prepare("SELECT e.* FROM quest_exercises e JOIN daily_quests q ON q.id = e.quest_id WHERE q.user_id = ?")
        .bind(userId),
    ]);
    const out: Record<string, Record<string, unknown>[]> = {};
    EXPORT_TABLES.forEach(([table], i) => (out[table] = tables[i]!.results));
    out.quest_exercises = tables[EXPORT_TABLES.length]!.results;
    out.chat_messages = await exportChatOf(c.env, userId);
    c.header("Content-Disposition", 'attachment; filename="rank-zero-export.json"');
    return c.json(out, 200);
  },
);

meRoutes.openapi(
  createRoute({
    method: "delete",
    path: "/v1/me",
    tags: ["me"],
    security,
    summary: "Permanently delete your account (requires fresh passkey verification; signed out everywhere now)",
    request: {
      headers: z.object({ "x-reauth-token": z.string().min(20).max(200) }),
    },
    responses: { 204: { description: "Deleted" }, ...errors },
  }),
  async (c) => {
    const userId = c.get("userId");
    const { "x-reauth-token": reauthToken } = c.req.valid("header");
    await consumeReauthGrant(c.env, userId, "delete_account", reauthToken);
    await deleteAccountForUser(c.env, userId);
    return c.body(null, 204);
  },
);
