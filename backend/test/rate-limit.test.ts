import { exports } from "cloudflare:workers";
import { describe, expect, it } from "vitest";

describe("public rate limit", () => {
  it("returns 429 with Retry-After after 120 requests/min from one IP", async () => {
    const ip = `198.51.100.${Math.floor(Math.random() * 200) + 1}`;
    const hit = () =>
      exports.default.fetch("https://api.rankzero.test/health", { headers: { "cf-connecting-ip": ip } });
    for (let i = 0; i < 120; i++) expect((await hit()).status).toBe(200);
    const blocked = await hit();
    expect(blocked.status).toBe(429);
    expect(blocked.headers.get("retry-after")).toBe("60");
    const body = await blocked.json<{ error: { code: string } }>();
    expect(body.error.code).toBe("rate_limited");
  });

  it("counts each IP separately", async () => {
    const res = await exports.default.fetch("https://api.rankzero.test/health", {
      headers: { "cf-connecting-ip": "203.0.113.77" },
    });
    expect(res.status).toBe(200);
  });
});
