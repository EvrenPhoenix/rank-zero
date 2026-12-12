import { z } from "@hono/zod-openapi";
import progressionJson from "../../../shared/game-config/progression.json";
import gameStringsJson from "../../../shared/game-config/game-strings.en.json";

export const ProgressionConfigSchema = z
  .object({
    version: z.number().int().positive(),
    levelCurve: z.object({
      base: z.number().positive(),
      exponent: z.number().positive(),
      maxLevel: z.number().int().min(2),
    }),
    streak: z.object({ minQuestCompletion: z.number().min(0).max(1) }),
    ranks: z.array(z.enum(["F", "E", "D", "C", "B", "A", "S"])).length(7),
  })
  .openapi("ProgressionConfig");

export const GameStringsSchema = z
  .object({
    version: z.number().int().positive(),
    terms: z.record(z.string(), z.string()),
    system_lines: z.record(z.string(), z.string()),
    exercises: z.record(z.string(), z.string()),
    titles: z.record(z.string(), z.string()),
  })
  .openapi("GameStrings");

export type ProgressionConfig = z.infer<typeof ProgressionConfigSchema>;
export type GameStrings = z.infer<typeof GameStringsSchema>;

/** Bundled defaults, validated at module load so a bad edit fails tests and deploys. */
export const bundledProgression: ProgressionConfig = ProgressionConfigSchema.parse(progressionJson);
export const gameStrings: GameStrings = GameStringsSchema.parse(gameStringsJson);

export const PROGRESSION_KV_KEY = "progression:v1";

/**
 * Progression config with an optional KV override, so numbers can be tuned
 * without an app or Worker release. An invalid override is ignored (logged)
 * rather than breaking every client.
 */
export async function loadProgression(kv: KVNamespace): Promise<ProgressionConfig> {
  const raw = await kv.get(PROGRESSION_KV_KEY, { type: "json", cacheTtl: 60 });
  if (raw == null) return bundledProgression;
  const parsed = ProgressionConfigSchema.safeParse(raw);
  if (!parsed.success) {
    console.error("Ignoring invalid KV progression override", parsed.error.issues);
    return bundledProgression;
  }
  return parsed.data;
}
