import { describe, expect, it } from "vitest";
import { AiCallError, type ChatFn } from "../src/ai/client";
import { AI_REASONS } from "../src/ai/decision";
import { EVAL_SCENARIOS, gradeAnswer, runEval, summarize } from "../src/ai/eval";
import { buildMessages } from "../src/ai/prompt";

const answer =
  (text: string): ChatFn =>
  async () => ({ text, tokensIn: 900, tokensOut: 20, latencyMs: 500 });

/** Answers each scenario with its `want`, like a perfect model would. */
const ideal: ChatFn = async (messages) => {
  const s = EVAL_SCENARIOS.find((x) => buildMessages(x.ctx)[1]!.content === messages[1]!.content)!;
  const d = { action: s.want, reasonKey: AI_REASONS[s.want][0], ...(s.want === "ease" ? { easePercent: 80 } : {}) };
  return { text: JSON.stringify(d), tokensIn: 1000, tokensOut: 25, latencyMs: 400 };
};

describe("AI eval scenarios", () => {
  it("are distinct, tune a normal rule quest and keep want inside ok", () => {
    expect(new Set(EVAL_SCENARIOS.map((s) => s.id)).size).toBe(EVAL_SCENARIOS.length);
    const prompts = new Set(EVAL_SCENARIOS.map((s) => buildMessages(s.ctx)[1]!.content));
    expect(prompts.size).toBe(EVAL_SCENARIOS.length);
    for (const s of EVAL_SCENARIOS) {
      expect(s.ctx.quest.kind, s.id).toBe("normal");
      expect(s.ok, s.id).toContain(s.want);
    }
  });

  it("a perfect model scores 100% and is stable", async () => {
    const answers = await runEval(ideal, 2);
    const s = summarize(answers);
    expect(s.answers).toBe(EVAL_SCENARIOS.length * 2);
    expect([s.validPct, s.wantedPct, s.acceptablePct]).toEqual([100, 100, 100]);
    expect(s.unstable).toEqual([]);
    expect(s.latencyP50Ms).toBe(400);
    expect(s.avgTokensOut).toBe(25);
  });

  it("grades answers with the production checks", () => {
    const fresh = EVAL_SCENARIOS.find((s) => s.id === "fresh")!;
    expect(gradeAnswer(fresh, '{"action":"keep","reasonKey":"ai_reason_steady"}')).toMatchObject({
      valid: true,
      wanted: true,
      acceptable: true,
    });
    expect(gradeAnswer(fresh, '{"action":"ease","easePercent":90,"reasonKey":"ai_reason_low_energy"}')).toMatchObject({
      valid: true,
      wanted: false,
      acceptable: false,
    });
    expect(gradeAnswer(fresh, '{"action":"add","reasonKey":"hacked"}')).toMatchObject({
      valid: false,
      invalidReason: "schema",
    });
    expect(gradeAnswer(fresh, "Sure! Keep it.")).toMatchObject({ valid: false, invalidReason: "not_json" });
  });

  it("counts provider failures as invalid and reports instability", async () => {
    const failing: ChatFn = async () => {
      throw new AiCallError("timeout", "TimeoutError");
    };
    const s = summarize(await runEval(failing, 1));
    expect(s.validPct).toBe(0);
    expect(s.invalidReasons).toEqual({ call_timeout: EVAL_SCENARIOS.length });
    expect(s.latencyP50Ms).toBeNull();

    let n = 0;
    const flaky: ChatFn = async () =>
      answer(n++ % 2 === 0 ? '{"action":"keep","reasonKey":"ai_reason_steady"}' : "nope")([]);
    expect(
      summarize(await runEval(flaky, 1, EVAL_SCENARIOS.slice(0, 1).concat(EVAL_SCENARIOS.slice(0, 1)))).unstable,
    ).toEqual(["fresh"]);
  });
});
