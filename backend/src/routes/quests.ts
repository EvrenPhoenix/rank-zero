import { createRoute, OpenAPIHono, z } from "@hono/zod-openapi";
import { isAiEnabled } from "../ai/guard";
import type { TuneJob } from "../ai/tune";
import { addDays, gameConfig as cfg, titleProgress, type Track } from "../domain/game";
import { AppError, ErrorResponseSchema } from "../lib/errors";
import { localDate } from "../lib/time";
import type { AppBindings } from "../lib/types";
import { requireAuth } from "../middleware/auth";
import { applyOps, ensureQuest, type StoredQuest, type SyncOp } from "../services/game";
import { getBests, getOwnedTitles, getSettings, getStats, getTimezone, getTracks } from "../services/player";
import { recordRiftHits } from "../services/rift";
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
    const today = localDate(await getTimezone(c.env.DB, userId));
    const quests = [
      await ensureQuest(c.env.DB, userId, today, today),
      await ensureQuest(c.env.DB, userId, addDays(today, 1), today),
    ];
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
    const today = localDate(await getTimezone(c.env.DB, userId));
    // Each op is read on its own: one the server can't read is skipped, so the phone drops it.
    // Failing the whole batch would block every action after it for good (the phone retries it).
    const ops: SyncOp[] = [];
    const unreadable: { opId: string; reason: string }[] = [];
    for (const op of c.req.valid("json").ops) {
      const read = SyncOpSchema.safeParse(op);
      if (read.success) ops.push(read.data);
      else unreadable.push({ opId: op.opId, reason: "The server can't read this action." });
    }
    const r = await applyOps(c.env.DB, userId, ops, today);
    // Party Rift: synced quests hit this week's boss (and may clear it, adding XP before status is built).
    await recordRiftHits(c.env.DB, userId, r.dates);
    // A check-in today may change how today should feel: let the AI re-tune (ADR-0013).
    // Pain needs no AI: the rule engine already turns the day into gentle mobility.
    const queue = c.env.AI_QUEUE;
    if (
      queue &&
      isAiEnabled(c.env) &&
      ops.some((o) => o.type === "checkin" && o.date === today && !o.pain && r.applied.includes(o.opId)) &&
      (await getSettings(c.env.DB, userId))?.aiTuningAt != null
    )
      await queue.send({ userId, date: today, trigger: "checkin" } satisfies TuneJob);
    const dates = [...new Set([today, addDays(today, 1), ...r.dates])].sort();
    const quests: StoredQuest[] = [];
    for (const d of dates) {
      try {
        quests.push(await ensureQuest(c.env.DB, userId, d, today));
      } catch (e) {
        if (!(e instanceof AppError)) throw e;
      }
    }
    return c.json(
      {
        applied: r.applied,
        skipped: [...unreadable, ...r.skipped],
        events: r.events,
        quests: quests.map(view),
        status: await buildStatus(c.env.DB, userId, today),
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
    summary: "All titles with unlock state",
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
                unlocked: z.boolean(),
                progress: z
                  .object({ current: z.number().int(), target: z.number().int() })
                  .nullable()
                  .openapi({ description: "Locked titles that count up: how far along the Challenger is" }),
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
    const [owned, stats, tracks, bests] = await Promise.all([
      getOwnedTitles(db, userId),
      getStats(db, userId),
      getTracks(db, userId),
      getBests(db, userId),
    ]);
    const facts = stats && {
      questsCompleted: stats.questsCompleted,
      bestStreak: stats.bestStreak,
      trackStages: Object.fromEntries(tracks.map((t) => [t.track, t.stage])) as Record<Track, number>,
      bests,
      slippingCompleted: stats.slippingCompleted,
      hardRatings: stats.hardRatings,
    };
    return c.json(
      {
        titles: cfg.titles.map((t) => {
          const unlocked = owned.includes(t.id);
          return {
            id: t.id,
            category: t.category,
            rarity: t.rarity,
            unlocked,
            progress: !unlocked && facts ? titleProgress(t, facts) : null,
          };
        }),
      },
      200,
    );
  },
);
