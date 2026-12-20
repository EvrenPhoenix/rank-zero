import { exportJWK, generateKeyPair, SignJWT } from "jose";
import { afterAll, beforeAll, describe, expect, it, vi } from "vitest";
import { GOOGLE_JWKS_URL } from "../src/lib/auth/google";
import { sha256Hex } from "../src/lib/auth/crypto";
import { REPLACED_GRACE_MS } from "../src/lib/auth/session";
import { deletedMessage } from "../src/routes/auth";
import { call, env, signIn } from "./helpers";

let privateKey: CryptoKey;
const realFetch = globalThis.fetch;

beforeAll(async () => {
  const kp = await generateKeyPair("RS256");
  privateKey = kp.privateKey as CryptoKey;
  const jwk = { ...(await exportJWK(kp.publicKey)), kid: "test-key", alg: "RS256", use: "sig" };
  vi.spyOn(globalThis, "fetch").mockImplementation(async (input, init) => {
    const url = typeof input === "string" ? input : input instanceof URL ? input.href : input.url;
    if (url === GOOGLE_JWKS_URL)
      return new Response(JSON.stringify({ keys: [jwk] }), { headers: { "content-type": "application/json" } });
    return realFetch(input, init);
  });
});
afterAll(() => vi.restoreAllMocks());

const refresh = (refreshToken: string) => call("/v1/auth/refresh", { body: { refreshToken } });

async function googleToken(claims: Record<string, unknown> = {}, audience: string = env.GOOGLE_WEB_CLIENT_ID) {
  return new SignJWT({ email: "challenger@example.com", email_verified: true, ...claims })
    .setProtectedHeader({ alg: "RS256", kid: "test-key" })
    .setIssuer("https://accounts.google.com")
    .setAudience(audience)
    .setSubject("google-sub-123")
    .setIssuedAt()
    .setExpirationTime("10m")
    .sign(privateKey);
}

describe("Google Sign-In (temporarily disabled, reversible via flag)", () => {
  const postGoogle = async (idToken: string, enabled: string) => {
    const { app } = await import("../src/app");
    const res = await app.request(
      "/v1/auth/google",
      {
        method: "POST",
        body: JSON.stringify({ idToken }),
        headers: { "content-type": "application/json", "cf-connecting-ip": "10.99.0.1" },
      },
      { ...env, GOOGLE_AUTH_ENABLED: enabled },
    );
    return { status: res.status, body: (await res.json()) as Record<string, unknown> };
  };

  it("is disabled by default while temporary username auth is active", async () => {
    const res = await call("/v1/auth/google", { body: { idToken: await googleToken() } });
    expect(res.status).toBe(404);
    expect(JSON.stringify(res.body)).toContain("disabled");
  });

  it("creates the account on first sign-in, then signs the same account in when re-enabled", async () => {
    const first = await postGoogle(await googleToken(), "true");
    expect(first.status).toBe(200);
    expect(first.body).toMatchObject({ isNewUser: true, expiresIn: 900 });
    const again = await postGoogle(await googleToken(), "true");
    expect(again.body.isNewUser).toBe(false);
    const me = await call("/v1/me", { token: again.body.accessToken as string });
    expect(me.body).toMatchObject({
      email: "challenger@example.com",
      authMethod: "google",
      awakened: false,
      profile: null,
    });
  });

  it("rejects tokens for another app, unverified emails and forgeries when re-enabled", async () => {
    expect((await postGoogle(await googleToken({}, "someone-else.apps.googleusercontent.com"), "true")).status).toBe(
      401,
    );
    expect((await postGoogle(await googleToken({ email_verified: false }), "true")).status).toBe(401);
    const forged = (await googleToken()).slice(0, -4) + "AAAA";
    expect((await postGoogle(forged, "true")).status).toBe(401);
  });
});

describe("sessions", () => {
  it("protected routes need a valid access token", async () => {
    expect((await call("/v1/me")).status).toBe(401);
    expect((await call("/v1/me", { token: "not-a-jwt" })).status).toBe(401);
  });

  it("refresh tokens rotate; reusing one whose replacement was used ends the whole session", async () => {
    const t = await signIn();
    const r1 = await refresh(t.refreshToken);
    expect(r1.status).toBe(200);
    expect(r1.body!.refreshToken).not.toBe(t.refreshToken);
    const r2 = await refresh(r1.body!.refreshToken);
    expect(r2.status).toBe(200);
    // the first token again, after its replacement was used = theft signal -> family revoked
    expect((await refresh(t.refreshToken)).status).toBe(401);
    expect((await refresh(r2.body!.refreshToken)).status).toBe(401);
  });

  it("a refresh reply the phone never got doesn't sign it out", async () => {
    const t = await signIn();
    const lost = await refresh(t.refreshToken);
    expect(lost.status).toBe(200);
    // the phone still holds the first token and sends it again, even twice
    expect((await refresh(t.refreshToken)).status).toBe(200);
    const again = await refresh(t.refreshToken);
    expect(again.status).toBe(200);
    expect(again.body!.refreshToken).not.toBe(lost.body!.refreshToken);
    const next = await refresh(again.body!.refreshToken);
    expect(next.status).toBe(200);
    expect((await call("/v1/me", { token: next.body!.accessToken })).status).toBe(200);
    // once its replacement was used, the first token is a theft signal again
    expect((await refresh(t.refreshToken)).status).toBe(401);
    expect((await refresh(next.body!.refreshToken)).status).toBe(401);
  });

  it("a reply that never arrived can't be used later: whoever holds it ends the session", async () => {
    const t = await signIn();
    const lost = await refresh(t.refreshToken);
    const again = await refresh(t.refreshToken);
    expect(again.status).toBe(200);
    expect((await refresh(lost.body!.refreshToken)).status).toBe(401);
    expect((await refresh(again.body!.refreshToken)).status).toBe(401);
  });

  it("a token replaced more than a day ago can't be sent again", async () => {
    const t = await signIn();
    const r1 = await refresh(t.refreshToken);
    expect(r1.status).toBe(200);
    await env.DB.prepare("UPDATE refresh_tokens SET revoked_at = revoked_at - ? WHERE token_hash = ?")
      .bind(REPLACED_GRACE_MS, await sha256Hex(t.refreshToken))
      .run();
    expect((await refresh(t.refreshToken)).status).toBe(401);
    expect((await refresh(r1.body!.refreshToken)).status).toBe(401);
  });

  it("logout revokes the session, also for a token whose reply was lost", async () => {
    const t = await signIn();
    const r1 = await refresh(t.refreshToken);
    expect((await call("/v1/auth/logout", { body: { refreshToken: r1.body!.refreshToken } })).status).toBe(204);
    expect((await refresh(r1.body!.refreshToken)).status).toBe(401);
    expect((await refresh(t.refreshToken)).status).toBe(401);
  });

  it("a deleted account says when it can start again", async () => {
    const email = `gone${crypto.randomUUID().slice(0, 8)}@example.com`;
    const t = await signIn(email);
    expect((await call("/v1/me", { method: "DELETE", token: t.accessToken })).status).toBe(204);
    const start = await call("/v1/auth/magic-link", { body: { email } });
    const again = await call("/v1/auth/magic-link/verify", { body: { token: start.body!.devToken } });
    expect(again.status).toBe(403);
    expect(JSON.stringify(again.body)).toContain("erased within 31 days");
    const day = 24 * 3600 * 1000;
    expect(deletedMessage(0, 29.5 * day)).toContain("within 2 days");
    expect(deletedMessage(0, 31 * day)).toContain("within 1 day;");
  });

  it("deleting the account ends a session whose reply was lost", async () => {
    const t = await signIn();
    const r1 = await refresh(t.refreshToken);
    expect((await call("/v1/me", { method: "DELETE", token: r1.body!.accessToken })).status).toBe(204);
    expect((await refresh(t.refreshToken)).status).toBe(401);
  });
});

describe("magic links (dev/staging only)", () => {
  it("are single use", async () => {
    const start = await call("/v1/auth/magic-link", { body: { email: "once@example.com" } });
    const token = start.body!.devToken as string;
    expect((await call("/v1/auth/magic-link/verify", { body: { token } })).status).toBe(200);
    expect((await call("/v1/auth/magic-link/verify", { body: { token } })).status).toBe(401);
  });

  it("are limited to 3 per email per 15 minutes", async () => {
    const email = "limit@example.com";
    for (let i = 0; i < 3; i++) expect((await call("/v1/auth/magic-link", { body: { email } })).status).toBe(202);
    expect((await call("/v1/auth/magic-link", { body: { email } })).status).toBe(429);
  });

  it("don't exist when switched off (production)", async () => {
    const { app } = await import("../src/app");
    const res = await app.request(
      "/v1/auth/magic-link",
      {
        method: "POST",
        body: JSON.stringify({ email: "x@example.com" }),
        headers: { "content-type": "application/json" },
      },
      {
        ...env,
        MAGIC_LINKS_ENABLED: "false",
      },
    );
    expect(res.status).toBe(404);
  });

  it("never return the token outside local dev", async () => {
    const { app } = await import("../src/app");
    const res = await app.request(
      "/v1/auth/magic-link",
      {
        method: "POST",
        body: JSON.stringify({ email: "stg@example.com" }),
        headers: { "content-type": "application/json" },
      },
      {
        ...env,
        APP_ENV: "staging",
      },
    );
    expect(res.status).toBe(202);
    expect(await res.json()).toEqual({ sent: true });
  });
});
