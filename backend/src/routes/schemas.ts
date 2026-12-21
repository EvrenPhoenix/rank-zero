/** Request/response schemas shared by routes (they also generate the OpenAPI contract). */
import { z } from "@hono/zod-openapi";
import { LIMITATIONS, RANKS } from "../domain/game";

export const TokenPairSchema = z
  .object({
    accessToken: z.string(),
    refreshToken: z.string(),
    expiresIn: z.number().int().openapi({ description: "Access token lifetime in seconds" }),
    sessionId: z.string().openapi({ description: "Identifier for the active session" }),
    isNewUser: z.boolean(),
  })
  .openapi("TokenPair");

export const ReauthScopeEnum = z.enum([
  "change_username",
  "add_passkey",
  "remove_passkey",
  "regenerate_recovery_key",
  "delete_account",
]);

export const PasskeyInfoSchema = z
  .object({
    id: z.string(),
    label: z.string(),
    deviceType: z.enum(["singleDevice", "multiDevice"]),
    backedUp: z.boolean(),
    createdAt: z.number().int(),
    lastUsedAt: z.number().int().nullable(),
  })
  .openapi("PasskeyInfo");

export const AuthResultWithRecoverySchema = TokenPairSchema.extend({
  username: z.string(),
  passkey: PasskeyInfoSchema,
  recoveryKey: z.string().openapi({
    description: "32-character unambiguous recovery key formatted in eight groups of four separated by hyphens",
  }),
}).openapi("AuthResultWithRecovery");

export const ActiveSessionSchema = z
  .object({
    sessionId: z.string(),
    deviceName: z.string(),
    countryCode: z.string().nullable(),
    createdAt: z.number().int(),
    lastUsedAt: z.number().int(),
    expiresAt: z.number().int(),
    current: z.boolean(),
  })
  .openapi("ActiveSession");

export const RecoveryKeyStatusSchema = z
  .object({
    hasActiveKey: z.boolean(),
    issuedAt: z.number().int().nullable(),
    confirmed: z.boolean(),
  })
  .openapi("RecoveryKeyStatus");

export const ChallengeOptionsResponseSchema = z
  .object({
    challengeId: z.string(),
    expiresAt: z.number().int(),
    options: z.record(z.string(), z.unknown()),
  })
  .openapi("ChallengeOptionsResponse");

export const RecoveryChallengeResponseSchema = ChallengeOptionsResponseSchema.extend({
  username: z.string(),
}).openapi("RecoveryChallengeResponse");

export const WebAuthnCredentialResponseSchema = z
  .object({
    id: z.string().min(1).max(1024),
    rawId: z.string().min(1).max(1024),
    type: z.literal("public-key"),
    response: z.record(z.string(), z.unknown()),
    authenticatorAttachment: z.enum(["platform", "cross-platform"]).optional(),
    clientExtensionResults: z.record(z.string(), z.unknown()).default({}),
  })
  .passthrough()
  .openapi("WebAuthnCredentialResponse");

export const LocalDate = z
  .string()
  .regex(/^\d{4}-\d{2}-\d{2}$/)
  .openapi({ example: "2026-12-10" });
export const TrackEnum = z.enum(["push", "legs", "core", "cardio"]);
export const LimitationEnum = z.enum(LIMITATIONS);

export const ProfileSchema = z
  .object({
    username: z.string(),
    avatarId: z.string(),
    visibility: z.enum(["public", "friends", "private"]),
    equippedTitleId: z.string().nullable(),
  })
  .openapi("Profile");

export const SettingsSchema = z
  .object({
    goals: z.array(z.string()),
    limitations: z.array(LimitationEnum),
    limitationsNote: z.string().nullable(),
    trainingDays: z.array(z.number().int().min(1).max(7)),
    restDays: z.array(z.number().int()),
    reminderTime: z.string().nullable(),
    timezone: z.string(),
    healthConsent: z.boolean(),
    startDate: z.string().nullable().openapi({ description: "Local date of the Awakening (null before it)" }),
    aiTuning: z
      .boolean()
      .openapi({ description: "Opted in to System tuning (AI). Off by default; set with PUT /v1/me/ai-tuning" }),
    aiPersonal: z.boolean().openapi({
      description:
        "Opted in to Personalisation: the AI also sees goals, limitations and the note. Needs aiTuning; set with PUT /v1/me/ai-personal",
    }),
  })
  .openapi("Settings");

export const TrackStateSchema = z
  .object({
    track: TrackEnum,
    stage: z.number().int(),
    exerciseId: z.string(),
    amounts: z.array(z.number().int()),
    stageCount: z.number().int(),
    hits: z
      .number()
      .int()
      .openapi({ description: "Sessions at this stage's target so far (2 move to the next stage)" }),
    hardStreak: z.number().int().openapi({ description: "Finished sessions rated hard in a row" }),
  })
  .openapi("TrackProgress");

export const StatusSchema = z
  .object({
    level: z.number().int(),
    xp: z.number().int(),
    xpIntoLevel: z.number().int(),
    xpForNextLevel: z.number().int(),
    rank: z.enum(RANKS),
    stats: z.object({
      strength: z.number().int(),
      endurance: z.number().int(),
      agility: z.number().int(),
      vitality: z.number().int(),
    }),
    streak: z.number().int(),
    bestStreak: z.number().int(),
    restDaysLeftThisWeek: z.number().int(),
    dungeonsCleared: z.number().int(),
    questsCompleted: z.number().int(),
    tracks: z.array(TrackStateSchema),
    nextRank: z
      .object({
        rank: z.enum(RANKS),
        minLevel: z.number().int(),
        minBestStreak: z.number().int(),
        bests: z.array(
          z.object({
            track: TrackEnum,
            minStage: z.number().int(),
            minAmount: z.number().int(),
            met: z.boolean(),
            stage: z.number().int().openapi({
              description:
                "The stage this Challenger meets the milestone on (or works toward it on now): past the milestone's stage, or the last one their limitations allow",
            }),
            amount: z.number().int().openapi({ description: "The best set that meets it on `stage`" }),
          }),
        ),
      })
      .nullable(),
  })
  .openapi("Status");

export const MeSchema = z
  .object({
    userId: z.string(),
    username: z.string().nullable(),
    passkeyCount: z.number().int(),
    recoveryKeyConfirmed: z.boolean(),
    recoveryKeyIssuedAt: z.number().int().nullable(),
    profile: ProfileSchema.nullable(),
    settings: SettingsSchema.nullable(),
    awakened: z.boolean(),
    aiAvailable: z
      .boolean()
      .openapi({ description: "AI tuning is live on this server (show the System tuning switch only then)" }),
    today: LocalDate,
    status: StatusSchema.nullable(),
  })
  .openapi("Me");

export const QuestExerciseSchema = z
  .object({
    position: z.number().int(),
    track: z.enum(["push", "legs", "core", "cardio", "mobility"]),
    exerciseId: z.string(),
    stage: z.number().int(),
    unit: z.enum(["reps", "seconds"]),
    perSide: z.boolean(),
    amounts: z.array(z.number().int()),
    restS: z.number().int(),
    done: z.array(z.number().int().nullable()),
    rating: z.enum(["easy", "okay", "hard"]).nullable(),
    finalized: z.boolean(),
    adapted: z.boolean().openapi({ description: "Eased by the AI for today (never changes progression)" }),
  })
  .openapi("QuestExercise");

export const QuestCheckinSchema = z
  .object({
    energy: z.number().int().nullable(),
    soreness: z.number().int().nullable(),
    sleep: z.number().int().nullable(),
    pain: z.boolean(),
    painArea: z.string().nullable(),
  })
  .openapi("QuestCheckin");

export const QuestSchema = z
  .object({
    id: z.string(),
    date: LocalDate,
    kind: z.enum(["normal", "light", "rest", "recovery", "slipping", "mobility"]),
    dayType: z.enum(["training", "light", "rest"]),
    source: z
      .enum(["rules", "rules_local", "ai"])
      .openapi({ description: "ai = rule quest tuned by the AI (ADR-0013)" }),
    messageKey: z.string(),
    completion: z.number().int(),
    completedAt: z.number().int().nullable(),
    checkedIn: z.boolean().openapi({ description: "The daily check-in for this date is saved" }),
    checkin: QuestCheckinSchema.nullable().openapi({
      description: "The saved check-in answers, so an update starts from them",
    }),
    exercises: z.array(QuestExerciseSchema),
  })
  .openapi("Quest");

export const GameEventSchema = z
  .object({ type: z.enum(["xp", "level_up", "stage_up", "title_unlocked", "rank_up", "quest_completed"]) })
  .passthrough()
  .openapi("GameEvent");

const opBase = { opId: z.string().min(8).max(64), date: LocalDate };
const QuestIdField = z.string().max(64).optional().openapi({
  description:
    "The quest the phone acted on: the op goes to that quest as it is, even if the server would build it anew",
});
export const SyncOpSchema = z
  .discriminatedUnion("type", [
    z.object({
      ...opBase,
      type: z.literal("set_done"),
      questId: QuestIdField,
      position: z.number().int().min(0).max(10),
      setIndex: z.number().int().min(0).max(9),
      amount: z.number().int().min(0).max(7200),
    }),
    z.object({
      ...opBase,
      type: z.literal("exercise_rated"),
      questId: QuestIdField,
      position: z.number().int().min(0).max(10),
      rating: z.enum(["easy", "okay", "hard"]),
      at: z.number().int().optional(),
    }),
    z.object({
      ...opBase,
      type: z.literal("checkin"),
      energy: z.number().int().min(1).max(5).optional(),
      soreness: z.number().int().min(1).max(5).optional(),
      sleep: z.number().int().min(1).max(5).optional(),
      pain: z.boolean(),
      painArea: z.string().max(80).optional(),
    }),
  ])
  .openapi("SyncOp");

/** An op this server can't read (a value out of range, or one from a newer app): skipped by its id. */
export const UnreadableOpSchema = z
  .object({ opId: z.string().min(1).max(64) })
  .passthrough()
  .openapi("UnreadableOp");
