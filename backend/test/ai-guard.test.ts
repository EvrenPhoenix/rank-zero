import { OpenAPIHono } from "@hono/zod-openapi";
import { env } from "cloudflare:workers";
import { describe, expect, it } from "vitest";
import wranglerRaw from "../wrangler.jsonc?raw";
import { isAiEnabled, requireAi } from "../src/ai/guard";
import type { AppBindings } from "../src/lib/types";

/** A throwaway app with one AI route, to exercise the guard exactly as real routes will use it. */
function appWith(opts: { aiEnabled: string; key?: string; userId?: string }) {
  const app = new OpenAPIHono<AppBindings>();
  app.use("*", async (c, next) => {
    c.set("requestId", "test");
    if (opts.userId) (c as unknown as { set(k: string, v: string): void }).set("userId", opts.userId);
    await next();
  });
  app.get("/ai/quest", requireAi, (c) => c.json({ called: true }));
  const testEnv = { ...env, AI_ENABLED: opts.aiEnabled, NVIDIA_API_KEY: opts.key ?? "" };
  return (path: string) => app.request(path, {}, testEnv);
}

describe("AI guard", () => {
  it("is off unless switched on AND a key is present", () => {
    expect(isAiEnabled({ AI_ENABLED: "false", NVIDIA_API_KEY: "k" })).toBe(false);
    expect(isAiEnabled({ AI_ENABLED: "true", NVIDIA_API_KEY: "" })).toBe(false);
    expect(isAiEnabled({ AI_ENABLED: "true", NVIDIA_API_KEY: "k" })).toBe(true);
  });

  it("blocks AI routes when AI is off", async () => {
    const res = await appWith({ aiEnabled: "false", key: "k", userId: "u1" })("/ai/quest");
    expect(res.status).toBe(503);
  });

  it("blocks anonymous callers even when AI is on", async () => {
    const res = await appWith({ aiEnabled: "true", key: "k" })("/ai/quest");
    expect(res.status).toBe(401);
  });

  it("lets a signed-in user through, then rate-limits them (10/min)", async () => {
    const call = appWith({ aiEnabled: "true", key: "k", userId: `u-${crypto.randomUUID()}` });
    // Fixed 60 s windows: a rollover mid-test resets the count, so allow up to two windows.
    const statuses: number[] = [];
    for (let i = 0; i < 2 * 10 + 1 && !statuses.includes(429); i++) statuses.push((await call("/ai/quest")).status);
    const firstBlocked = statuses.indexOf(429);
    expect(firstBlocked).toBeGreaterThanOrEqual(10);
    expect(statuses.slice(0, firstBlocked).every((s) => s === 200)).toBe(true);
  });
});

describe("deployed config keeps AI off", () => {
  // Strip full-line // comments and trailing commas so JSON.parse can read the JSONC.
  const json = wranglerRaw
    .split("\n")
    .filter((l) => !l.trim().startsWith("//"))
    .join("\n")
    .replace(/,(\s*[}\]])/g, "$1");
  const config = JSON.parse(json) as {
    vars: Record<string, string>;
    env: Record<
      string,
      {
        vars: Record<string, string>;
        ratelimits?: unknown[];
        queues?: { producers?: { binding: string; queue: string }[] };
        durable_objects?: { bindings: { name: string; class_name: string }[] };
      }
    >;
  };

  it.each(["staging", "production"])("%s has rate limits", (name) => {
    expect(config.env[name]!.ratelimits?.length).toBeGreaterThanOrEqual(2);
  });

  it.each(["staging", "production"])(
    "%s binds the party chat room (Durable Object bindings aren't inherited)",
    (name) => {
      expect(config.env[name]!.durable_objects?.bindings).toContainEqual({
        name: "PARTY_ROOM",
        class_name: "PartyRoom",
      });
    },
  );

  it("production keeps magic-link sign-in off (its tokens go to the logs) and never hands tokens back", () => {
    expect(config.env.production!.vars.MAGIC_LINKS_ENABLED).toBe("false");
    expect(config.env.staging!.vars.MAGIC_LINKS_ENABLED).toBe("false");
    expect(config.env.production!.vars.APP_ENV).toBe("production");
    expect(config.env.staging!.vars.APP_ENV).not.toBe("dev");
  });

  it("enables temporary password auth and keeps Google Sign-In paused across environments", () => {
    for (const vars of [config.vars, config.env.staging!.vars, config.env.production!.vars]) {
      expect(vars.GOOGLE_AUTH_ENABLED).toBe("false");
      expect(vars.PASSWORD_AUTH_ENABLED).toBe("true");
    }
  });

  it("production keeps AI off", () => {
    expect(config.env.production!.vars.AI_ENABLED).toBe("false");
    expect(config.env.production!.queues).toBeUndefined();
  });

  it("staging binds its own AI queue, so tuning jobs can run once the key secret exists", () => {
    expect(config.env.staging!.queues?.producers).toEqual([{ binding: "AI_QUEUE", queue: "rank-zero-ai-staging" }]);
  });

  it("staging AI (owner decision 2026-12-11) is the chosen model, low-capped, with a fallback", () => {
    const v = config.env.staging!.vars;
    expect(v.AI_ENABLED).toBe("true");
    expect(v.AI_MODEL).toBe("poolside/laguna-xs-2.1");
    expect(v.AI_FALLBACK_MODEL).toBe("nvidia/nemotron-3.5-super-vl-120b-a12b");
    expect(v.AI_REASONING_EFFORT).toBe("none");
    expect(Number(v.AI_DAILY_CAP)).toBeLessThanOrEqual(50);
  });

  it("no NVIDIA key or other secret is in the config", () => {
    expect(wranglerRaw).not.toMatch(/nvapi-/);
    expect(JSON.stringify(config.vars)).not.toMatch(/KEY|TOKEN|SECRET/i);
  });
});
