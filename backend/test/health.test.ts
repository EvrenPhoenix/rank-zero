import { exports } from "cloudflare:workers";
import { describe, expect, it } from "vitest";

const BASE = "https://api.rankzero.test";

describe("GET /health", () => {
  it("reports ok with a working database", async () => {
    const res = await exports.default.fetch(`${BASE}/health`);
    expect(res.status).toBe(200);
    const body = await res.json<Record<string, unknown>>();
    expect(body).toMatchObject({
      status: "ok",
      service: "rank-zero-api",
      env: "dev",
      db: "ok",
      features: { ai: false, passkeys: true, assetLinksConfigured: false },
    });
    expect(typeof body.time).toBe("string");
  });

  it("sets a request id and security headers", async () => {
    const res = await exports.default.fetch(`${BASE}/health`);
    expect(res.headers.get("x-request-id")).toBeTruthy();
    expect(res.headers.get("x-content-type-options")).toBe("nosniff");
  });
});

describe("unknown routes", () => {
  it("return the standard error shape", async () => {
    const res = await exports.default.fetch(`${BASE}/nope`);
    expect(res.status).toBe(404);
    const body = await res.json<{ error: { code: string; requestId: string } }>();
    expect(body.error.code).toBe("not_found");
    expect(body.error.requestId).toBe(res.headers.get("x-request-id"));
  });
});
