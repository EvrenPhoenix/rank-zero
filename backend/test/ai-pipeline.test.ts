import { describe, expect, it, vi } from "vitest";
import { AiCallError, openAiCompatibleChat, type ChatFn } from "../src/ai/client";
import { MAX_AI_PER_USER_DAY, tuneQuest, type TuneJob } from "../src/ai/tune";
import { enqueueDailyTuning, handleTuningBatch } from "../src/jobs/ai";
import { awakenedUser, call, env, signIn, todayUtc } from "./helpers";

type Quest = {
  date: string;
  kind: string;
  source: string;
  messageKey: string;
  exercises: { position: number; track: string; amounts: number[]; adapted: boolean }[];
};

const aiEnv = (over: Partial<Env> = {}): Env => ({
  ...env,
  AI_ENABLED: "true",
  AI_MODEL: "test-model",
  AI_DAILY_CAP: "200",
  ...over,
});
const reply =
  (text: string): ChatFn =>
  async () => ({ text, tokensIn: 300, tokensOut: 20, latencyMs: 5 });
const EASE_80 = '{"action":"ease","easePercent":80,"reasonKey":"ai_reason_low_energy"}';

/** An awakened Challenger who switched System tuning on (pass false to leave it off, the default for real players). */
async function player(optIn = true) {
  const u = await awakenedUser();
  if (optIn) {
    const r = await call("/v1/me/ai-tuning", { method: "PUT", token: u.accessToken, body: { enabled: true } });
    expect(r.status).toBe(200);
  }
  const me = await call("/v1/me", { token: u.accessToken });
  const quests = await call("/v1/quests", { token: u.accessToken });
  const today = (quests.body!.quests as Quest[]).find((q) => q.date === todayUtc())!;
  return { ...u, userId: me.body!.userId as string, today };
}
const job = (userId: string, trigger: TuneJob["trigger"] = "cron"): TuneJob => ({ userId, date: todayUtc(), trigger });
const todayQuest = async (token: string) =>
  ((await call("/v1/quests", { token })).body!.quests as Quest[]).find((q) => q.date === todayUtc())!;
const rows = (userId: string) =>
  env.DB.prepare(
    "SELECT status, action, reason, model, tokens_in FROM ai_generations WHERE user_id = ? ORDER BY created_at",
  )
    .bind(userId)
    .all<{ status: string; action: string | null; reason: string | null; model: string; tokens_in: number | null }>()
    .then((r) => r.results);

describe("tuneQuest", () => {
  it("does nothing while AI is off", async () => {
    const p = await player();
    const chat = vi.fn(reply(EASE_80));
    expect(await tuneQuest(env, job(p.userId), chat)).toEqual({ status: "skipped", reason: "ai_off" });
    expect(chat).not.toHaveBeenCalled();
    expect(await rows(p.userId)).toEqual([]);
  });

  it("never tunes (or sends anything about) a Challenger who hasn't opted in", async () => {
    const p = await player(false);
    const chat = vi.fn(reply(EASE_80));
    expect(await tuneQuest(aiEnv(), job(p.userId), chat)).toEqual({ status: "skipped", reason: "not_opted_in" });
    expect(chat).not.toHaveBeenCalled();
    expect(await rows(p.userId)).toEqual([]);
    expect((await todayQuest(p.accessToken)).source).toBe("rules");
  });

  it("applies an eased quest: source ai, adapted exercises, never more than the rules, logged", async () => {
    const p = await player();
    expect(p.today.kind).toBe("normal");
    const out = await tuneQuest(aiEnv(), job(p.userId), reply(EASE_80));
    expect(out).toEqual({ status: "applied", action: "ease", reason: "ai_reason_low_energy" });
    const q = await todayQuest(p.accessToken);
    expect(q.source).toBe("ai");
    expect(q.messageKey).toBe("ai_reason_low_energy");
    q.exercises.forEach((e, i) => {
      expect(e.adapted).toBe(true);
      e.amounts.forEach((a, j) => expect(a).toBeLessThanOrEqual(p.today.exercises[i]!.amounts[j]!));
    });
    expect(await rows(p.userId)).toEqual([
      { status: "applied", action: "ease", reason: "ai_reason_low_energy", model: "test-model", tokens_in: 300 },
    ]);
    // Once tuned, it isn't tuned again.
    expect(await tuneQuest(aiEnv(), job(p.userId, "checkin"), reply(EASE_80))).toEqual({
      status: "skipped",
      reason: "already_tuned",
    });
  });

  it("keeps the rule quest when the answer is invalid or the provider fails", async () => {
    const p = await player();
    expect(await tuneQuest(aiEnv(), job(p.userId), reply('{"action":"double"}'))).toEqual({
      status: "rejected",
      reason: "schema",
    });
    const failing: ChatFn = async () => {
      throw new AiCallError("timeout", "slow");
    };
    expect(await tuneQuest(aiEnv(), job(p.userId, "checkin"), failing)).toEqual({ status: "error", reason: "timeout" });
    const q = await todayQuest(p.accessToken);
    expect(q.source).toBe("rules");
    expect(q.exercises).toEqual(p.today.exercises);
    expect((await rows(p.userId)).map((r) => r.status)).toEqual(["rejected", "error"]);
    // per-user cap: no third attempt today
    expect(MAX_AI_PER_USER_DAY).toBe(2);
    expect(await tuneQuest(aiEnv(), job(p.userId), reply(EASE_80))).toEqual({ status: "skipped", reason: "user_cap" });
  });

  it("logs the model that actually answered (the fallback when the primary failed)", async () => {
    const p = await player();
    const viaFallback: ChatFn = async () => ({
      text: EASE_80,
      tokensIn: 1,
      tokensOut: 1,
      latencyMs: 5,
      model: "backup",
    });
    await tuneQuest(aiEnv(), job(p.userId), viaFallback);
    expect((await rows(p.userId)).map((r) => r.model)).toEqual(["backup"]);
  });

  it("never replaces a quest the Challenger already started", async () => {
    const p = await player();
    const e = p.today.exercises[0]!;
    const opId = `op-${crypto.randomUUID()}`;
    const setDone = {
      opId,
      type: "set_done",
      date: todayUtc(),
      position: e.position,
      setIndex: 0,
      amount: e.amounts[0],
    };
    expect((await call("/v1/sync", { token: p.accessToken, body: { ops: [setDone] } })).status).toBe(200);
    expect(await tuneQuest(aiEnv(), job(p.userId), reply(EASE_80))).toEqual({ status: "skipped", reason: "touched" });
  });

  it("keeps the rule quest if it was started while the model was thinking", async () => {
    const p = await player();
    const e = p.today.exercises[0]!;
    const slow: ChatFn = async () => {
      const op = {
        opId: `op-${crypto.randomUUID()}`,
        type: "set_done",
        date: todayUtc(),
        position: e.position,
        setIndex: 0,
        amount: 1,
      };
      await call("/v1/sync", { token: p.accessToken, body: { ops: [op] } });
      return { text: EASE_80, tokensIn: null, tokensOut: null, latencyMs: 1 };
    };
    expect(await tuneQuest(aiEnv(), job(p.userId), slow)).toEqual({
      status: "kept_rules",
      action: "ease",
      reason: "changed_meanwhile",
    });
    const q = await todayQuest(p.accessToken);
    expect(q.source).toBe("rules");
    expect(q.exercises[0]!.amounts).toEqual(e.amounts);
  });

  it("respects the global daily cap", async () => {
    const p = await player();
    expect(await tuneQuest(aiEnv({ AI_DAILY_CAP: "0" }), job(p.userId), reply(EASE_80))).toEqual({
      status: "skipped",
      reason: "global_cap",
    });
  });

  it("only tunes the player's current day", async () => {
    const p = await player();
    expect(await tuneQuest(aiEnv(), { ...job(p.userId), date: "2000-01-01" }, reply(EASE_80))).toEqual({
      status: "skipped",
      reason: "not_today",
    });
  });

  it("finishing an adapted exercise doesn't change progression", async () => {
    const p = await player();
    await tuneQuest(aiEnv(), job(p.userId), reply(EASE_80));
    const tracks = () =>
      env.DB.prepare(
        "SELECT track, stage, amounts_json, hits, hard_streak FROM track_progress WHERE user_id = ? ORDER BY track",
      )
        .bind(p.userId)
        .all()
        .then((r) => r.results);
    const before = await tracks();
    const q = await todayQuest(p.accessToken);
    const ops = q.exercises.flatMap((e) => [
      ...e.amounts.map((a, i) => ({
        opId: `op-${crypto.randomUUID()}`,
        type: "set_done",
        date: q.date,
        position: e.position,
        setIndex: i,
        amount: a,
      })),
      { opId: `op-${crypto.randomUUID()}`, type: "exercise_rated", date: q.date, position: e.position, rating: "easy" },
    ]);
    const r = await call("/v1/sync", { token: p.accessToken, body: { ops } });
    expect(r.status).toBe(200);
    expect((r.body!.events as { type: string }[]).some((ev) => ev.type === "quest_completed")).toBe(true);
    expect((r.body!.events as { type: string }[]).some((ev) => ev.type === "stage_up")).toBe(false);
    expect(await tracks()).toEqual(before);
  });
});

describe("jobs", () => {
  it("cron enqueues today's tuning for active, opted-in players at their local midnight hour only", async () => {
    const p = await player();
    const notOptedIn = await player(false);
    const sendBatch = vi.fn(async (_m: { body: TuneJob }[]) => {});
    const queueEnv = aiEnv({ AI_QUEUE: { sendBatch, send: vi.fn() } as unknown as Queue });
    const [y, m, d] = todayUtc().split("-").map(Number) as [number, number, number];
    await enqueueDailyTuning(queueEnv, Date.UTC(y, m - 1, d, 0, 7));
    const sent = sendBatch.mock.calls.flatMap((c) => c[0].map((x) => x.body));
    expect(sent).toContainEqual({ userId: p.userId, date: todayUtc(), trigger: "cron" });
    expect(sent.some((j) => j.userId === notOptedIn.userId)).toBe(false);
    sendBatch.mockClear();
    await enqueueDailyTuning(queueEnv, Date.UTC(y, m - 1, d, 13, 7));
    expect(sendBatch.mock.calls.flatMap((c) => c[0]).some((x) => x.body.userId === p.userId)).toBe(false);
    sendBatch.mockClear();
    await enqueueDailyTuning(env, Date.UTC(y, m - 1, d, 0, 7)); // AI off
    // AI on but no queue bound (staging/production until AI is switched on there)
    expect(await enqueueDailyTuning(aiEnv({ AI_QUEUE: undefined }), Date.UTC(y, m - 1, d, 0, 7))).toEqual({
      enqueued: 0,
    });
    expect(sendBatch).not.toHaveBeenCalled();
  });

  it("consumer tunes valid jobs and drops malformed ones", async () => {
    const p = await player();
    const msg = (body: unknown) => ({ body, ack: vi.fn(), retry: vi.fn() });
    const good = msg(job(p.userId));
    const bad = msg({ nope: true });
    await handleTuningBatch({ messages: [good, bad] } as unknown as MessageBatch<unknown>, aiEnv(), reply(EASE_80));
    expect(good.ack).toHaveBeenCalled();
    expect(bad.ack).toHaveBeenCalled();
    expect((await todayQuest(p.accessToken)).source).toBe("ai");
  });
});

describe("what the model sees", () => {
  const sent = async (userId: string) => {
    let data: Record<string, unknown> = {};
    const capture: ChatFn = async (messages) => {
      data = JSON.parse(messages[1]!.content) as Record<string, unknown>;
      return { text: EASE_80, tokensIn: 300, tokensOut: 20, latencyMs: 5 };
    };
    await tuneQuest(aiEnv(), job(userId), capture);
    return data;
  };

  it("without Personalisation: workouts and check-ins, no goals, limitations or note", async () => {
    const p = await player();
    const data = await sent(p.userId);
    expect(data).toMatchObject({ goals: [], limitations: [], note: "" });
    expect(data.today).toBeDefined();
  });

  it("with Personalisation: goals, limitations and note too", async () => {
    const p = await player();
    const r = await call("/v1/me/ai-personal", { method: "PUT", token: p.accessToken, body: { enabled: true } });
    expect(r.status).toBe(200);
    expect((await sent(p.userId)).goals).toEqual(["habit"]);
  });
});

describe("System tuning opt-in", () => {
  it("is off by default, can be switched on and off, and shows in /v1/me", async () => {
    const u = await awakenedUser();
    const me = async () => (await call("/v1/me", { token: u.accessToken })).body!;
    expect((await me()).settings.aiTuning).toBe(false);
    expect((await me()).aiAvailable).toBe(false); // AI is off in tests (and on deployed servers until switched on)
    const put = (enabled: boolean) =>
      call("/v1/me/ai-tuning", { method: "PUT", token: u.accessToken, body: { enabled } });
    expect((await put(true)).body).toEqual({ aiTuning: true, aiPersonal: false });
    expect((await me()).settings.aiTuning).toBe(true);
    expect((await put(false)).body).toEqual({ aiTuning: false, aiPersonal: false });
    expect((await me()).settings.aiTuning).toBe(false);
  });

  it("Personalisation is a second opt-in that needs System tuning and goes off with it", async () => {
    const u = await awakenedUser();
    const settings = async () => (await call("/v1/me", { token: u.accessToken })).body!.settings;
    const tuning = (enabled: boolean) =>
      call("/v1/me/ai-tuning", { method: "PUT", token: u.accessToken, body: { enabled } });
    const personal = (enabled: boolean) =>
      call("/v1/me/ai-personal", { method: "PUT", token: u.accessToken, body: { enabled } });
    expect((await settings()).aiPersonal).toBe(false);
    expect((await personal(true)).status).toBe(409); // System tuning is off
    expect((await personal(false)).status).toBe(200); // switching off is always fine
    await tuning(true);
    expect((await personal(true)).body).toEqual({ aiPersonal: true });
    expect(await settings()).toMatchObject({ aiTuning: true, aiPersonal: true });
    expect((await tuning(true)).body).toEqual({ aiTuning: true, aiPersonal: true }); // stays on
    expect((await tuning(false)).body).toEqual({ aiTuning: false, aiPersonal: false });
    expect(await settings()).toMatchObject({ aiTuning: false, aiPersonal: false });
    await tuning(true);
    expect((await settings()).aiPersonal).toBe(false); // not switched back on by itself
  });

  it("needs settings first and a signed-in user", async () => {
    expect((await call("/v1/me/ai-tuning", { method: "PUT", body: { enabled: true } })).status).toBe(401);
    const fresh = await signIn();
    const r = await call("/v1/me/ai-tuning", { method: "PUT", token: fresh.accessToken, body: { enabled: true } });
    expect(r.status).toBe(409);
  });
});

describe("openAiCompatibleChat", () => {
  const cfg = { AI_BASE_URL: "https://ai.example/v1/", AI_MODEL: "m", NVIDIA_API_KEY: "k" };
  const ok = () =>
    new Response(
      JSON.stringify({
        choices: [{ message: { content: EASE_80 } }],
        usage: { prompt_tokens: 10, completion_tokens: 3 },
      }),
    );

  it("posts an OpenAI-style request and reads the answer and token usage", async () => {
    const fetcher = vi.fn(async (_u: RequestInfo | URL, _i?: RequestInit) => ok());
    const r = await openAiCompatibleChat(cfg, fetcher as typeof fetch)([{ role: "user", content: "hi" }]);
    expect(r).toMatchObject({ text: EASE_80, tokensIn: 10, tokensOut: 3 });
    const [url, init] = fetcher.mock.calls[0]!;
    expect(url).toBe("https://ai.example/v1/chat/completions");
    expect((init!.headers as Record<string, string>).Authorization).toBe("Bearer k");
    const body = JSON.parse(String(init!.body));
    expect(body).toMatchObject({ model: "m", stream: false });
    expect(body).not.toHaveProperty("reasoning_effort");
  });

  it("sends reasoning_effort only when configured", async () => {
    const fetcher = vi.fn(async (_u: RequestInfo | URL, _i?: RequestInit) => ok());
    await openAiCompatibleChat({ ...cfg, AI_REASONING_EFFORT: "none" }, fetcher as typeof fetch)([]);
    expect(JSON.parse(String(fetcher.mock.calls[0]![1]!.body))).toMatchObject({ reasoning_effort: "none" });
  });

  it("tries the fallback model once when the primary fails, and says which model answered", async () => {
    const models: string[] = [];
    const fetcher = vi.fn(async (_u: RequestInfo | URL, i?: RequestInit) => {
      const model = JSON.parse(String(i!.body)).model as string;
      models.push(model);
      return model === "m" ? new Response("gone", { status: 404 }) : ok();
    });
    const r = await openAiCompatibleChat({ ...cfg, AI_FALLBACK_MODEL: "backup" }, fetcher as typeof fetch)([]);
    expect(models).toEqual(["m", "backup"]);
    expect(r.model).toBe("backup");
    // No fallback configured (or the same model): the primary's error stands.
    for (const fb of [undefined, "m"]) {
      const f = vi.fn(async () => new Response("gone", { status: 404 }));
      await expect(openAiCompatibleChat({ ...cfg, AI_FALLBACK_MODEL: fb }, f as typeof fetch)([])).rejects.toThrow(
        AiCallError,
      );
      expect(f).toHaveBeenCalledTimes(1);
    }
  });

  it("goes through AI Gateway when configured", async () => {
    const fetcher = vi.fn(async (_u: RequestInfo | URL, _i?: RequestInit) => ok());
    await openAiCompatibleChat(
      { ...cfg, AI_GATEWAY_URL: "https://gateway.example/v1/acc/gw/custom-nvidia/v1" },
      fetcher as typeof fetch,
    )([]);
    expect(fetcher.mock.calls[0]![0]).toBe("https://gateway.example/v1/acc/gw/custom-nvidia/v1/chat/completions");
  });

  it("retries once on 5xx/429, never on other errors", async () => {
    const flaky = vi
      .fn()
      .mockResolvedValueOnce(new Response("busy", { status: 503 }))
      .mockResolvedValueOnce(ok());
    expect((await openAiCompatibleChat(cfg, flaky)([])).text).toBe(EASE_80);
    expect(flaky).toHaveBeenCalledTimes(2);

    const bad = vi.fn(async () => new Response("no", { status: 400 }));
    await expect(openAiCompatibleChat(cfg, bad as typeof fetch)([])).rejects.toMatchObject({ code: "http" });
    expect(bad).toHaveBeenCalledTimes(1);

    const down = vi.fn(async () => {
      throw new TypeError("connection refused");
    });
    await expect(openAiCompatibleChat(cfg, down as typeof fetch)([])).rejects.toMatchObject({ code: "network" });
    expect(down).toHaveBeenCalledTimes(2);
  });
});
