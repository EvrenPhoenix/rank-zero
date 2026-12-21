import { createRoute, OpenAPIHono, z } from "@hono/zod-openapi";
import { isAiEnabled } from "../ai/guard";
import type { TuneJob } from "../ai/tune";
import {
  addDays,
  describeTitleHowTo,
  describeTitleRequirement,
  gameConfig as cfg,
  newTitles,
  titleProgress,
  type Track,
} from "../domain/game";
import { ErrorResponseSchema } from "../lib/errors";
import { localDate } from "../lib/time";
import type { AppBindings } from "../lib/types";
import { requireAuth } from "../middleware/auth";
import { applyOps, ensureQuests, syncAnswerCalls, type StoredQuest, type SyncOp } from "../services/game";
import { bestsRead, ownedTitleRowsRead, readTogether, settingsRead, statsRead, tracksRead } from "../services/player";
import { recordRiftHits } from "../services/rift";
import { countD1 } from "../lib/d1-count";
import { buildStatus } from "../services/status";
import { GameEventSchema, LocalDate, QuestSchema, StatusSchema, SyncOpSchema, UnreadableOpSchema } from "./schemas";

const json = <T extends z.ZodType>(schema: T) => ({ content: { "application/json": { schema } } });
const errors = {
  400: { description: "Bad request", ...json(ErrorResponseSchema) },
  401: { description: "Not signed in", ...json(ErrorResponseSchema) },
  409: { description: "Conflict", ...json(ErrorResponseSchema) },
};
const security = [{ bearer: [] }];
const view = (q: StoredQuest) => q;

export const questRoutes = new OpenAPIHono<AppBindings>();
questRoutes.use("/v1/quests", requireAuth);
questRoutes.use("/v1/sync", requireAuth);
questRoutes.use("/v1/titles", requireAuth);

questRoutes.openapi(
  createRoute({
    method: "get",
    path: "/v1/quests",
    tags: ["game"],
    security,
    summary: "Today's and tomorrow's quests (for offline pre-cache)",
    responses: {
      200: { description: "Quests", ...json(z.object({ today: LocalDate, quests: z.array(QuestSchema) })) },
      ...errors,
    },
  }),
  async (c) => {
    const userId = c.get("userId");
    const today = localDate(c.get("timezone"));
    const quests = await ensureQuests(c.env.DB, userId, [today, addDays(today, 1)], today);
    return c.json({ today, quests: quests.map(view) }, 200);
  },
);

questRoutes.openapi(
  createRoute({
    method: "post",
    path: "/v1/sync",
    tags: ["game"],
    security,
    summary: "Apply offline actions (idempotent by opId) and get results",
    request: { body: json(z.object({ ops: z.array(z.union([SyncOpSchema, UnreadableOpSchema])).max(200) })) },
    responses: {
      200: {
        description: "Applied",
        ...json(
          z.object({
            applied: z.array(z.string()),
            skipped: z.array(z.object({ opId: z.string(), reason: z.string() })),
            events: z.array(GameEventSchema),
            quests: z.array(QuestSchema),
            status: StatusSchema.nullable(),
          }),
        ),
      },
      ...errors,
    },
  }),
  async (c) => {
    const userId = c.get("userId");
    const tz = c.get("timezone");
    const today = localDate(tz);
    // Each op is read on its own: one the server can't read is skipped, so the phone drops it.
    // Failing the whole batch would block every action after it for good (the phone retries it).
    const ops: SyncOp[] = [];
    const unreadable: { opId: string; reason: string }[] = [];
    for (const op of c.req.valid("json").ops) {
      const read = SyncOpSchema.safeParse(op);
      if (read.success) ops.push(read.data);
      else unreadable.push({ opId: op.opId, reason: "The server can't read this action." });
    }
    // D1 fails a request at its 51st round trip, and the phone would send the same ops again for good:
    // the ops that don't fit wait for its next request (applyOps).
    const counted = countD1(c.env.DB);
    const db = counted.db;
    const r = await applyOps(db, userId, ops, today, tz, counted.calls);
    const afterOps = counted.calls();
    // Party Rift: synced quests hit this week's boss (and may clear it, adding XP before status is built).
    await recordRiftHits(db, userId, r.dates, tz);
    // A check-in today may change how today should feel: let the AI re-tune (ADR-0013).
    // Pain needs no AI: the rule engine already turns the day into gentle mobility.
    // (A check-in applied here read the settings: `r.settings`.)
    const queue = c.env.AI_QUEUE;
    if (
      queue &&
      isAiEnabled(c.env) &&
      ops.some((o) => o.type === "checkin" && o.date === today && !o.pain && r.applied.includes(o.opId)) &&
      r.settings?.aiTuningAt != null
    )
      await queue.send({ userId, date: today, trigger: "checkin" } satisfies TuneJob);
    const dates = [...new Set([today, addDays(today, 1), ...r.dates])].sort();
    const quests = await ensureQuests(db, userId, dates, today, true);
    const status = await buildStatus(db, userId, today);
    const answer = counted.calls() - afterOps;
    if (answer > syncAnswerCalls(r.answerDays))
      console.warn("a sync's answer took more D1 round trips than allowed for", { answer, days: r.answerDays });
    return c.json(
      {
        applied: r.applied,
        skipped: [...unreadable, ...r.skipped],
        events: r.events,
        quests: quests.map(view),
        status,
      },
      200,
    );
  },
);

questRoutes.openapi(
  createRoute({
    method: "get",
    path: "/v1/titles",
    tags: ["game"],
    security,
    summary: "All titles with unlock state, timestamps, frame motifs, and requirements",
    responses: {
      200: {
        description: "Titles",
        ...json(
          z.object({
            titles: z.array(
              z.object({
                id: z.string(),
                category: z.string(),
                rarity: z.string(),
                frame: z.string(),
                unlocked: z.boolean(),
                unlockedAt: z.number().int().nullable(),
                progress: z
                  .object({ current: z.number().int(), target: z.number().int() })
                  .nullable()
                  .openapi({ description: "Locked titles that count up: how far along the Challenger is" }),
                requirement: z.string(),
                howTo: z.string(),
              }),
            ),
          }),
        ),
      },
      ...errors,
    },
  }),
  async (c) => {
    const db = c.env.DB;
    const userId = c.get("userId");
    const [ownedRows, stats, tracks, bests, settings] = await readTogether(db, [
      ownedTitleRowsRead(db, userId),
      statsRead(db, userId),
      tracksRead(db, userId),
      bestsRead(db, userId),
      settingsRead(db, userId),
    ]);
    const unlockedAtMap = new Map<string, number>();
    for (const row of ownedRows) unlockedAtMap.set(row.titleId, row.unlockedAt);

    const facts = stats && {
      questsCompleted: stats.questsCompleted,
      bestStreak: stats.bestStreak,
      trackStages: Object.fromEntries(tracks.map((t) => [t.track, t.stage])) as Record<Track, number>,
      bests,
      slippingCompleted: stats.slippingCompleted,
      hardRatings: stats.hardRatings,
      level: stats.level,
      rank: stats.rank,
      dungeonsCleared: stats.dungeonsCleared,
      stats: {
        strength: stats.strength,
        endurance: stats.endurance,
        agility: stats.agility,
        vitality: stats.vitality,
      },
      limitations: settings?.limitations,
    };

    // Retrospectively award any newly introduced titles whose requirements legitimate stats already meet.
    if (facts) {
      const newlyEarned = newTitles(facts, [...unlockedAtMap.keys()], cfg);
      if (newlyEarned.length > 0) {
        const now = Date.now();
        await db.batch(
          newlyEarned.map((id) =>
            db
              .prepare("INSERT OR IGNORE INTO player_titles (user_id, title_id, unlocked_at) VALUES (?, ?, ?)")
              .bind(userId, id, now),
          ),
        );
        for (const id of newlyEarned) unlockedAtMap.set(id, now);
      }
    }

    return c.json(
      {
        titles: cfg.titles.map((t) => {
          const unlockedAt = unlockedAtMap.get(t.id) ?? null;
          const unlocked = unlockedAt !== null;
          return {
            id: t.id,
            category: t.category,
            rarity: t.rarity,
            frame: t.frame ?? t.id,
            unlocked,
            unlockedAt,
            progress: !unlocked && facts ? titleProgress(t, facts, cfg) : null,
            requirement: describeTitleRequirement(t, cfg),
            howTo: describeTitleHowTo(t),
          };
        }),
      },
      200,
    );
  },
);
