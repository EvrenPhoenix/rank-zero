import { env, exports } from "cloudflare:workers";
import { describe, expect, it } from "vitest";
import { bundledProgression, PROGRESSION_KV_KEY } from "../src/config/game-config";

const URL_ = "https://api.rankzero.test/v1/config";

describe("GET /v1/config", () => {
  it("serves bundled progression config and game strings", async () => {
    const res = await exports.default.fetch(URL_);
    expect(res.status).toBe(200);
    const body = await res.json<{ progression: unknown; strings: { terms: Record<string, string> } }>();
    expect(body.progression).toEqual(bundledProgression);
    expect(body.strings.terms.player).toBe("Challenger");
    expect(body.strings.terms.rift).toBe("Rift");
  });

  it("supports ETag revalidation", async () => {
    const first = await exports.default.fetch(URL_);
    const tag = first.headers.get("etag");
    expect(tag).toBeTruthy();
    const second = await exports.default.fetch(URL_, { headers: { "If-None-Match": tag! } });
    expect(second.status).toBe(304);
  });

  it("uses a valid KV override", async () => {
    const override = { ...bundledProgression, streak: { minQuestCompletion: 0.5 } };
    await env.CONFIG_KV.put(PROGRESSION_KV_KEY, JSON.stringify(override));
    const body = await (await exports.default.fetch(URL_)).json<{ progression: typeof override }>();
    expect(body.progression.streak.minQuestCompletion).toBe(0.5);
  });

  it("ignores an invalid KV override", async () => {
    await env.CONFIG_KV.put(PROGRESSION_KV_KEY, JSON.stringify({ version: "nope" }));
    const body = await (await exports.default.fetch(URL_)).json<{ progression: unknown }>();
    expect(body.progression).toEqual(bundledProgression);
  });
});
