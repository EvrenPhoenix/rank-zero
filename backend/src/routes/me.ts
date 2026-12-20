import { createRoute, OpenAPIHono, z } from "@hono/zod-openapi";
import avatarsJson from "../../../shared/game-config/avatars.json";
import { gameConfig as cfg, placeAwakening, restDays, validateTrainingDays } from "../domain/game";
import { validateUsername } from "../lib/auth/password";
import { AppError, ErrorResponseSchema, isUniqueError } from "../lib/errors";
import { isValidTimeZone, localDate } from "../lib/time";
import type { AppBindings } from "../lib/types";
import { isAiEnabled } from "../ai/guard";
import { requireAuth } from "../middleware/auth";
import { rateLimit } from "../middleware/rate-limit";
import { deleteChatOf, exportChatOf, afterMembersChanged, partyEnded } from "../services/chat";
import {
  changeAccountPassword,
  changeOwnershipPassword,
  getPasswordCredentialForUser,
  isUsernameTaken,
  verifyOwnershipPasswordForUser,
} from "../services/password-auth";
import { leaveParty } from "../services/party";
import { getSettings, readTogether, saveTrackStmt, settingsRead } from "../services/player";
import { buildStatus } from "../services/status";
import {
  LimitationEnum,
  MeSchema,
  ProfileSchema,
  SettingsSchema,
  StatusSchema,
  TokenPairSchema,
  TrackStateSchema,
} from "./schemas";

export { validateUsername };

const json = <T extends z.ZodType>(schema: T) => ({ content: { "application/json": { schema } } });
const errors = {
  400: { description: "Bad request", ...json(ErrorResponseSchema) },
  401: { description: "Not signed in", ...json(ErrorResponseSchema) },
  403: { description: "Forbidden", ...json(ErrorResponseSchema) },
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
meRoutes.use("/v1/me/password", rateLimit("RL_AUTH"));
meRoutes.use("/v1/me/ownership-password", rateLimit("RL_AUTH"));
meRoutes.use("/v1/me/delete", rateLimit("RL_AUTH"));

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
    const [identity, pwCred, p, s] = await readTogether(db, [
      {
        stmt: db
          .prepare("SELECT email, provider FROM auth_identities WHERE user_id = ? ORDER BY created_at LIMIT 1")
          .bind(userId),
        parse: (rows) => rows[0] as { email: string | null; provider: "google" | "email" } | undefined,
      },
      {
        stmt: db.prepare("SELECT username FROM password_credentials WHERE user_id = ?").bind(userId),
        parse: (rows) => rows[0] as { username: string } | undefined,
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
        email: identity?.email ?? null,
        accountUsername: pwCred?.username ?? p?.username ?? null,
        authMethod: pwCred ? ("password" as const) : (identity?.provider ?? null),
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
    summary: "Set username, built-in avatar, visibility and confirm age (13+)",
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
    const pwCred = await c.env.DB.prepare("SELECT username FROM password_credentials WHERE user_id = ?")
      .bind(userId)
      .first<{ username: string }>();
    if (pwCred && b.username !== pwCred.username) {
      throw new AppError("bad_request", "Username is locked to your account credentials.");
    }
    if (await isUsernameTaken(c.env, b.username.toLowerCase(), userId)) {
      throw new AppError("conflict", "Username already taken");
    }
    const now = Date.now();
    // Someone may take the name between that check and this write: the UNIQUE index decides.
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
  ["auth_identities", "user_id"],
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
  "refresh_tokens.user_id": "sign-in credentials (hashes of the tokens), not data about the Challenger",
  "password_credentials.user_id": "sign-in credentials (salted password hashes and lockout counters), never exported",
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
    env.DB.prepare("DELETE FROM match_queue WHERE user_id = ?").bind(userId),
  ]);
  // Gone from the party at once (a leader hands over), not only at the 30-day purge,
  // and their chat messages with it (ADR-0014).
  const left = await leaveParty(env.DB, userId);
  if (left?.ended) await partyEnded(env, left.partyId);
  else if (left) await afterMembersChanged(env, left.partyId, userId);
  await deleteChatOf(env, userId);
}

meRoutes.openapi(
  createRoute({
    method: "post",
    path: "/v1/me/password",
    tags: ["me"],
    security,
    summary: "Change account password (requires ownership password; rotates all sessions)",
    request: {
      body: json(
        z.object({
          ownershipPassword: z.string().min(1).max(128),
          newAccountPassword: z.string().min(1).max(128),
        }),
      ),
    },
    responses: { 200: { description: "Password changed and session rotated", ...json(TokenPairSchema) }, ...errors },
  }),
  async (c) => {
    const tokens = await changeAccountPassword(c.env, c.get("userId"), c.req.valid("json"));
    return c.json(tokens, 200);
  },
);

meRoutes.openapi(
  createRoute({
    method: "post",
    path: "/v1/me/ownership-password",
    tags: ["me"],
    security,
    summary: "Change ownership password (requires current ownership password and account password)",
    request: {
      body: json(
        z.object({
          currentOwnershipPassword: z.string().min(1).max(128),
          accountPassword: z.string().min(1).max(128),
          newOwnershipPassword: z.string().min(1).max(128),
        }),
      ),
    },
    responses: {
      200: { description: "Ownership password changed and session rotated", ...json(TokenPairSchema) },
      ...errors,
    },
  }),
  async (c) => {
    const tokens = await changeOwnershipPassword(c.env, c.get("userId"), c.req.valid("json"));
    return c.json(tokens, 200);
  },
);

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
    method: "post",
    path: "/v1/me/delete",
    tags: ["me"],
    security,
    summary: "Delete your account (requires ownership password for password-based accounts)",
    request: {
      body: json(z.object({ ownershipPassword: z.string().min(1).max(128).optional() })),
    },
    responses: { 204: { description: "Deleted" }, ...errors },
  }),
  async (c) => {
    const userId = c.get("userId");
    const { ownershipPassword } = c.req.valid("json");
    const pwCred = await getPasswordCredentialForUser(c.env, userId);
    if (pwCred) {
      if (!ownershipPassword) {
        throw new AppError("forbidden", "Ownership password required to delete this account.");
      }
      await verifyOwnershipPasswordForUser(c.env, userId, ownershipPassword);
    }
    await deleteAccountForUser(c.env, userId);
    return c.body(null, 204);
  },
);

meRoutes.openapi(
  createRoute({
    method: "delete",
    path: "/v1/me",
    tags: ["me"],
    security,
    summary: "Delete your account (signed out everywhere now; data purged after 30 days)",
    responses: { 204: { description: "Deleted" }, ...errors },
  }),
  async (c) => {
    const userId = c.get("userId");
    const pwCred = await getPasswordCredentialForUser(c.env, userId);
    if (pwCred) {
      throw new AppError("forbidden", "Ownership password required to delete this account.");
    }
    await deleteAccountForUser(c.env, userId);
    return c.body(null, 204);
  },
);
