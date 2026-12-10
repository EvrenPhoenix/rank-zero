import { z } from "@hono/zod-openapi";
import { gameConfig, mobilityDef, TRACKS, type GameConfig } from "../domain/game/config";
import { startAmounts, weightedVolume } from "../domain/game/dose";
import type { Quest, QuestExercise } from "../domain/game/types";

/**
 * The AI's whole say over a quest (ADR-0013): one item from a closed menu of
 * safe adjustments to the rule quest. No free text ever reaches the player.
 */
export const AI_ACTIONS = ["keep", "ease", "light"] as const;
export type AiAction = (typeof AI_ACTIONS)[number];
export const EASE_PERCENTS = [70, 80, 90] as const;

/** Reason lines (system_lines in game-strings.en.json) allowed per action. */
const EASE_REASONS = [
  "ai_reason_low_energy",
  "ai_reason_poor_sleep",
  "ai_reason_sore",
  "ai_reason_hard_sessions",
] as const;
export const AI_REASONS: Record<AiAction, readonly string[]> = {
  keep: ["ai_reason_steady", "ai_reason_ready"],
  ease: EASE_REASONS,
  light: EASE_REASONS,
};
export const ALL_AI_REASON_KEYS: readonly string[] = [...new Set(Object.values(AI_REASONS).flat())];

const DecisionSchema = z
  .object({
    action: z.enum(AI_ACTIONS),
    easePercent: z.number().int().optional(),
    reasonKey: z.string().max(64),
  })
  .strip();

export interface AiDecision {
  action: AiAction;
  easePercent?: (typeof EASE_PERCENTS)[number];
  reasonKey: string;
}

export type Checked<T> = { ok: true; value: T } | { ok: false; reason: string };

/** Parses the model's reply. Tolerates a ```json fence; anything else must be exactly the JSON object. */
export function parseDecision(text: string): Checked<AiDecision> {
  const body = text
    .trim()
    .replace(/^```(?:json)?\s*/i, "")
    .replace(/\s*```$/, "");
  let raw: unknown;
  try {
    raw = JSON.parse(body);
  } catch {
    // Some models wrap the object in a sentence; take the outermost {...} (still schema-checked).
    const from = body.indexOf("{");
    const to = body.lastIndexOf("}");
    try {
      raw = from >= 0 && to > from ? JSON.parse(body.slice(from, to + 1)) : undefined;
    } catch {
      raw = undefined;
    }
    if (raw === undefined) return { ok: false, reason: "not_json" };
  }
  const parsed = DecisionSchema.safeParse(raw);
  if (!parsed.success) return { ok: false, reason: "schema" };
  const d = parsed.data;
  if (!AI_REASONS[d.action].includes(d.reasonKey)) return { ok: false, reason: "reason_not_allowed" };
  if (d.action === "ease") {
    if (!EASE_PERCENTS.includes(d.easePercent as (typeof EASE_PERCENTS)[number]))
      return { ok: false, reason: "ease_percent" };
    return {
      ok: true,
      value: { action: "ease", easePercent: d.easePercent as AiDecision["easePercent"], reasonKey: d.reasonKey },
    };
  }
  return { ok: true, value: { action: d.action, reasonKey: d.reasonKey } };
}

const trackVolume = (q: Quest, cfg: GameConfig) => {
  const out = new Map<string, number>();
  for (const e of q.exercises)
    out.set(
      e.track,
      (out.get(e.track) ?? 0) + weightedVolume(e.amounts, e.stage, cfg.rules.progression.stageWeightQuarters),
    );
  return out;
};

/**
 * Applies a parsed decision to the rule quest. Only `normal` quests are ever
 * tuned; the result can never hold more volume (per track) or more sets than
 * the rule quest. Any violation returns `ok: false` and the caller keeps the rule quest.
 */
export function applyDecision(rule: Quest, d: AiDecision, cfg: GameConfig = gameConfig): Checked<Quest> {
  if (rule.kind !== "normal") return { ok: false, reason: "not_normal" };
  let out: Quest;
  switch (d.action) {
    case "keep":
      out = { ...rule, messageKey: d.reasonKey };
      break;
    case "ease": {
      const pct = d.easePercent!;
      out = {
        ...rule,
        messageKey: d.reasonKey,
        exercises: rule.exercises.map((e): QuestExercise => ({
          ...e,
          amounts: e.amounts.map((a) => Math.max(1, Math.floor((a * pct) / 100))),
          adapted: true,
        })),
      };
      break;
    }
    case "light": {
      const def = mobilityDef(cfg, "mobility_flow");
      out = {
        ...rule,
        kind: "light",
        messageKey: d.reasonKey,
        exercises: [
          {
            track: "mobility",
            exerciseId: def.id,
            stage: def.stage,
            unit: def.unit,
            perSide: def.perSide ?? false,
            amounts: startAmounts(def),
            restS: def.restS,
          },
        ],
      };
      break;
    }
  }
  // Defence in depth: never more strength volume or sets than the rules prescribed.
  const before = trackVolume(rule, cfg);
  const after = trackVolume(out, cfg);
  for (const t of TRACKS) if ((after.get(t) ?? 0) > (before.get(t) ?? 0)) return { ok: false, reason: "volume" };
  for (const e of out.exercises) {
    if (e.track === "mobility") continue;
    const r = rule.exercises.find((x) => x.track === e.track);
    if (!r || e.amounts.length > r.amounts.length || e.stage !== r.stage || e.exerciseId !== r.exerciseId)
      return { ok: false, reason: "exercise" };
  }
  return { ok: true, value: out };
}
