/**
 * Compare candidate models for AI-tuned quests (ADR-0013).
 *
 *   NVIDIA_API_KEY=… npm run ai:eval -- --models a,b [--runs 3] [--reasoning none] [--out report.json]
 *
 * Calls the provider (AI_BASE_URL, default NVIDIA) with the production prompt
 * and grades each answer with the production checks. Prints a Markdown table.
 * Never prints the key; never sends user data (scenarios are synthetic).
 * In a Claude cloud session the key is a network secret the proxy injects, so
 * a placeholder value is enough; Node needs NODE_USE_ENV_PROXY=1 there.
 */
import { writeFileSync } from "node:fs";
import { openAiCompatibleChat } from "../src/ai/client";
import { runEval, summarize, type EvalAnswer } from "../src/ai/eval";
import { PROMPT_VERSION } from "../src/ai/prompt";

function arg(name: string): string | undefined {
  const i = process.argv.indexOf(`--${name}`);
  return i >= 0 ? process.argv[i + 1] : undefined;
}

const models = (arg("models") ?? "")
  .split(",")
  .map((m) => m.trim())
  .filter(Boolean);
const runs = Number(arg("runs") ?? "3");
const out = arg("out");
const reasoning = arg("reasoning") ?? ""; // e.g. "none" for reasoning models
const baseUrl = process.env.AI_BASE_URL ?? "https://integrate.api.nvidia.com/v1";
const key = process.env.NVIDIA_API_KEY;

if (models.length === 0 || !Number.isInteger(runs) || runs < 1 || !key) {
  console.error(
    "usage: NVIDIA_API_KEY=… npm run ai:eval -- --models a,b [--runs 3] [--reasoning none] [--out report.json]",
  );
  process.exit(2);
}

const report: Record<string, { summary: ReturnType<typeof summarize>; answers: EvalAnswer[] }> = {};
for (const model of models) {
  process.stderr.write(`${model}: `);
  const chat = openAiCompatibleChat({
    AI_BASE_URL: baseUrl,
    AI_MODEL: model,
    NVIDIA_API_KEY: key,
    AI_REASONING_EFFORT: reasoning,
  });
  const answers = await runEval(chat, runs, undefined, (a) =>
    process.stderr.write(a.valid ? (a.acceptable ? "." : "?") : "x"),
  );
  process.stderr.write("\n");
  report[model] = { summary: summarize(answers), answers };
}

const fmt = (n: number | null) => (n === null ? "–" : String(n));
console.info(`Prompt ${PROMPT_VERSION}, ${runs} run(s) per scenario, reasoning_effort ${reasoning || "not sent"}\n`);
console.info("| Model | Valid % | Wanted % | Acceptable % | p50 ms | p95 ms | Tokens in/out | Unstable | Invalid |");
console.info("|---|---|---|---|---|---|---|---|---|");
for (const [model, { summary: s }] of Object.entries(report)) {
  const invalid =
    Object.entries(s.invalidReasons)
      .map(([k, v]) => `${k}×${v}`)
      .join(", ") || "–";
  console.info(
    `| ${model} | ${s.validPct} | ${s.wantedPct} | ${s.acceptablePct} | ${fmt(s.latencyP50Ms)} | ${fmt(s.latencyP95Ms)} | ${fmt(s.avgTokensIn)}/${fmt(s.avgTokensOut)} | ${s.unstable.join(", ") || "–"} | ${invalid} |`,
  );
}
if (out) writeFileSync(out, JSON.stringify({ promptVersion: PROMPT_VERSION, runs, report }, null, 2));
