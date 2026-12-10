import { exports } from "cloudflare:workers";
import { describe, expect, it } from "vitest";

const hit = (ip: string) =>
  exports.default.fetch("https://api.rankzero.test/health", { headers: { "cf-connecting-ip": ip } });

describe("public rate limit", () => {
  // The limiter counts in fixed 60 s windows. If a window rolls over mid-test the
  // count resets, so don't pin *which* request is blocked: at least 120 must
  // pass first, and one must be blocked within two windows' worth of requests.
  it("allows 120 requests/min per IP, then returns 429 with Retry-After", async () => {
    const ip = `198.51.100.${Math.floor(Math.random() * 200) + 1}`;
    let blocked: Response | undefined;
    let passed = 0;
    for (let i = 0; i < 2 * 120 + 1 && !blocked; i++) {
      const res = await hit(ip);
      if (res.status === 429) blocked = res;
      else {
        expect(res.status).toBe(200);
        passed++;
      }
    }
    expect(passed).toBeGreaterThanOrEqual(120);
    if (!blocked) throw new Error("never rate-limited");
    expect(blocked.headers.get("retry-after")).toBe("60");
    const body = await blocked.json<{ error: { code: string } }>();
    expect(body.error.code).toBe("rate_limited");
  });

  it("counts each IP separately", async () => {
    expect((await hit("203.0.113.77")).status).toBe(200);
  });
});
