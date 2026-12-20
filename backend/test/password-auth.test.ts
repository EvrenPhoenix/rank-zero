import { describe, expect, it } from "vitest";
import { LOCKOUT_MS, MAX_FAILED_ATTEMPTS } from "../src/services/password-auth";
import { call, env, signIn } from "./helpers";

function uniqueName(prefix = "User") {
  const rand = crypto.randomUUID().replace(/-/g, "").slice(0, 8);
  return `${prefix}${rand}`;
}

const ACCT_PW = "AlphaPass99";
const NEW_ACCT_PW = "BetaPass2026";
const OWNER_PW = "OwnerVaultKey77";
const NEW_OWNER_PW = "VaultShield889";

describe("username + dual-password authentication", () => {
  it("checks username availability in real time with case-insensitive uniqueness and strict alphanumeric rules", async () => {
    const name = uniqueName("IronWolf");
    const avail = await call(`/v1/auth/username-available?username=${encodeURIComponent(name)}`);
    expect(avail.status).toBe(200);
    expect(avail.body).toEqual({
      username: name,
      available: true,
      valid: true,
      message: "Username available",
    });

    // Invalid formats
    for (const bad of ["ab", "waytoolongusername12345", "has_under", "has space", "bad!name", "SystemAdmin"]) {
      const res = await call(`/v1/auth/username-available?username=${encodeURIComponent(bad)}`);
      expect(res.status).toBe(200);
      expect(res.body).toMatchObject({ available: false, valid: false });
    }

    // Register with mixed capitalization
    const reg = await call("/v1/auth/register", {
      body: { username: name, accountPassword: ACCT_PW, ownershipPassword: OWNER_PW },
    });
    expect(reg.status).toBe(201);

    // Same name with different casing must report taken
    const taken = await call(`/v1/auth/username-available?username=${encodeURIComponent(name.toLowerCase())}`);
    expect(taken.status).toBe(200);
    expect(taken.body).toEqual({
      username: name.toLowerCase(),
      available: false,
      valid: true,
      message: "Username already taken",
    });
  });

  it("enforces dual-password validation rules and stores independent salted PBKDF2 hashes", async () => {
    const name = uniqueName("Forge");

    // Weak account password
    expect(
      (
        await call("/v1/auth/register", {
          body: { username: name, accountPassword: "short1", ownershipPassword: OWNER_PW },
        })
      ).status,
    ).toBe(400);
    expect(
      (
        await call("/v1/auth/register", {
          body: { username: name, accountPassword: "onlyletters", ownershipPassword: OWNER_PW },
        })
      ).status,
    ).toBe(400);

    // Weak ownership password (<10 chars)
    expect(
      (
        await call("/v1/auth/register", {
          body: { username: name, accountPassword: ACCT_PW, ownershipPassword: "Short123" },
        })
      ).status,
    ).toBe(400);

    // Same password (exact and case-insensitive) rejected
    expect(
      (
        await call("/v1/auth/register", {
          body: { username: name, accountPassword: "SamePassword12", ownershipPassword: "SamePassword12" },
        })
      ).status,
    ).toBe(400);
    expect(
      (
        await call("/v1/auth/register", {
          body: { username: name, accountPassword: "SamePassword12", ownershipPassword: "samepassword12" },
        })
      ).status,
    ).toBe(400);

    // Password matching username rejected
    expect(
      (
        await call("/v1/auth/register", {
          body: { username: "Storm1234", accountPassword: "storm1234", ownershipPassword: OWNER_PW },
        })
      ).status,
    ).toBe(400);

    // Valid registration
    const ok = await call("/v1/auth/register", {
      body: { username: name, accountPassword: ACCT_PW, ownershipPassword: OWNER_PW },
    });
    expect(ok.status).toBe(201);
    expect(ok.body).toMatchObject({ isNewUser: true, expiresIn: 900 });

    // Stored hashes must be versioned PBKDF2, distinct, and never plaintext
    const row = await env.DB.prepare(
      "SELECT username, username_lower, account_pw_hash, ownership_pw_hash FROM password_credentials WHERE username_lower = ?",
    )
      .bind(name.toLowerCase())
      .first<{
        username: string;
        username_lower: string;
        account_pw_hash: string;
        ownership_pw_hash: string;
      }>();
    expect(row).not.toBeNull();
    expect(row!.username).toBe(name);
    expect(row!.username_lower).toBe(name.toLowerCase());
    expect(row!.account_pw_hash).toMatch(/^pbkdf2_sha256\$100000\$[A-Za-z0-9_-]+\$[A-Za-z0-9_-]+$/);
    expect(row!.ownership_pw_hash).toMatch(/^pbkdf2_sha256\$100000\$[A-Za-z0-9_-]+\$[A-Za-z0-9_-]+$/);
    expect(row!.account_pw_hash).not.toContain(ACCT_PW);
    expect(row!.ownership_pw_hash).not.toContain(OWNER_PW);
    expect(row!.account_pw_hash).not.toBe(row!.ownership_pw_hash);

    // Duplicate registration with different case fails
    const dup = await call("/v1/auth/register", {
      body: { username: name.toUpperCase(), accountPassword: NEW_ACCT_PW, ownershipPassword: NEW_OWNER_PW },
    });
    expect(dup.status).toBe(409);
    expect(JSON.stringify(dup.body)).toContain("Username already taken");
  });

  it("preserves original capitalization, exposes authMethod in /v1/me, locks profile username, and isolates users", async () => {
    const name = uniqueName("Cobalt");
    const reg = await call("/v1/auth/register", {
      body: { username: name, accountPassword: ACCT_PW, ownershipPassword: OWNER_PW },
    });
    expect(reg.status).toBe(201);

    const me = await call("/v1/me", { token: reg.body!.accessToken });
    expect(me.status).toBe(200);
    expect(me.body).toMatchObject({
      accountUsername: name,
      authMethod: "password",
      profile: null,
      awakened: false,
    });

    // Reject changing username away from registered credentials during onboarding
    const badProf = await call("/v1/me/profile", {
      method: "PUT",
      token: reg.body!.accessToken,
      body: { username: uniqueName("Other"), avatarId: "a01", birthYear: 1995 },
    });
    expect(badProf.status).toBe(400);

    // Accept exact registered username
    const goodProf = await call("/v1/me/profile", {
      method: "PUT",
      token: reg.body!.accessToken,
      body: { username: name, avatarId: "a01", birthYear: 1995 },
    });
    expect(goodProf.status).toBe(200);
    expect(goodProf.body!.username).toBe(name);

    // Legacy / other user cannot steal a password-registered username in profiles
    const other = await signIn();
    const steal = await call("/v1/me/profile", {
      method: "PUT",
      token: other.accessToken,
      body: { username: name.toLowerCase(), avatarId: "a01", birthYear: 1995 },
    });
    expect(steal.status).toBe(409);

    // GDPR export must never leak password_credentials or hashes
    const exp = await call("/v1/me/export", { token: reg.body!.accessToken });
    expect(exp.status).toBe(200);
    expect(exp.body!.password_credentials).toBeUndefined();
    expect(JSON.stringify(exp.body)).not.toContain("pbkdf2_sha256");

    // Case-insensitive login succeeds
    const login = await call("/v1/auth/login", {
      body: { username: name.toUpperCase(), accountPassword: ACCT_PW },
    });
    expect(login.status).toBe(200);
    expect(login.body!.isNewUser).toBe(false);

    // Wrong password and unknown user return generic 401
    const wrong = await call("/v1/auth/login", {
      body: { username: name, accountPassword: "WrongPassword1" },
    });
    expect(wrong.status).toBe(401);
    const missing = await call("/v1/auth/login", {
      body: { username: uniqueName("Ghost"), accountPassword: "WrongPassword1" },
    });
    expect(missing.status).toBe(401);
    expect(wrong.body!.error.message).toBe(missing.body!.error.message);
  });

  it("locks out repeated failed login attempts and clears lockout after expiry", async () => {
    const name = uniqueName("LockTest");
    expect(
      (
        await call("/v1/auth/register", {
          body: { username: name, accountPassword: ACCT_PW, ownershipPassword: OWNER_PW },
        })
      ).status,
    ).toBe(201);

    for (let i = 1; i < MAX_FAILED_ATTEMPTS; i++) {
      const res = await call("/v1/auth/login", { body: { username: name, accountPassword: "BadPassword1" } });
      expect(res.status).toBe(401);
    }
    const lockout = await call("/v1/auth/login", { body: { username: name, accountPassword: "BadPassword1" } });
    expect(lockout.status).toBe(429);

    // Even the correct password is blocked while locked
    const blocked = await call("/v1/auth/login", { body: { username: name, accountPassword: ACCT_PW } });
    expect(blocked.status).toBe(429);

    // Expire lockout and verify login succeeds again and resets counters
    await env.DB.prepare("UPDATE password_credentials SET login_locked_until = ? WHERE username_lower = ?")
      .bind(Date.now() - LOCKOUT_MS, name.toLowerCase())
      .run();
    const ok = await call("/v1/auth/login", { body: { username: name, accountPassword: ACCT_PW } });
    expect(ok.status).toBe(200);
  });

  it("resets account password with ownership password, revokes prior sessions, and locks out ownership brute-force", async () => {
    const name = uniqueName("Recover");
    const reg = await call("/v1/auth/register", {
      body: { username: name, accountPassword: ACCT_PW, ownershipPassword: OWNER_PW },
    });
    expect(reg.status).toBe(201);

    // Cannot reset with wrong ownership password
    const badReset = await call("/v1/auth/reset-password", {
      body: { username: name, ownershipPassword: "WrongOwnerPassword1", newAccountPassword: NEW_ACCT_PW },
    });
    expect(badReset.status).toBe(401);

    // Cannot set new account password equal to ownership password
    const samePw = await call("/v1/auth/reset-password", {
      body: { username: name, ownershipPassword: OWNER_PW, newAccountPassword: OWNER_PW },
    });
    expect(samePw.status).toBe(400);

    // Successful reset revokes old refresh tokens
    const okReset = await call("/v1/auth/reset-password", {
      body: { username: name, ownershipPassword: OWNER_PW, newAccountPassword: NEW_ACCT_PW },
    });
    expect(okReset.status).toBe(200);
    expect(okReset.body).toEqual({ reset: true });

    expect((await call("/v1/auth/refresh", { body: { refreshToken: reg.body!.refreshToken } })).status).toBe(401);
    expect((await call("/v1/auth/login", { body: { username: name, accountPassword: ACCT_PW } })).status).toBe(401);
    expect((await call("/v1/auth/login", { body: { username: name, accountPassword: NEW_ACCT_PW } })).status).toBe(200);

    // Ownership lockout is tracked independently
    for (let i = 1; i < MAX_FAILED_ATTEMPTS; i++) {
      const r = await call("/v1/auth/reset-password", {
        body: { username: name, ownershipPassword: "WrongOwnerPassword1", newAccountPassword: ACCT_PW },
      });
      expect(r.status).toBe(401);
    }
    const locked = await call("/v1/auth/reset-password", {
      body: { username: name, ownershipPassword: "WrongOwnerPassword1", newAccountPassword: ACCT_PW },
    });
    expect(locked.status).toBe(429);
  });

  it("rotates passwords in Settings and enforces ownership password on account deletion", async () => {
    const name = uniqueName("Manage");
    const reg = await call("/v1/auth/register", {
      body: { username: name, accountPassword: ACCT_PW, ownershipPassword: OWNER_PW },
    });
    const oldRefresh = reg.body!.refreshToken as string;

    // Change account password
    const chAcct = await call("/v1/me/password", {
      token: reg.body!.accessToken,
      body: { ownershipPassword: OWNER_PW, newAccountPassword: NEW_ACCT_PW },
    });
    expect(chAcct.status).toBe(200);
    expect((await call("/v1/auth/refresh", { body: { refreshToken: oldRefresh } })).status).toBe(401);

    // Change ownership password requires current ownership password and current account password
    const badOwn = await call("/v1/me/ownership-password", {
      token: chAcct.body!.accessToken,
      body: { currentOwnershipPassword: OWNER_PW, accountPassword: ACCT_PW, newOwnershipPassword: NEW_OWNER_PW },
    });
    expect(badOwn.status).toBe(401);

    const chOwn = await call("/v1/me/ownership-password", {
      token: chAcct.body!.accessToken,
      body: {
        currentOwnershipPassword: OWNER_PW,
        accountPassword: NEW_ACCT_PW,
        newOwnershipPassword: NEW_OWNER_PW,
      },
    });
    expect(chOwn.status).toBe(200);
    expect((await call("/v1/auth/refresh", { body: { refreshToken: chAcct.body!.refreshToken } })).status).toBe(401);

    // Unprotected DELETE /v1/me and missing/wrong ownership password on POST /v1/me/delete must fail
    expect((await call("/v1/me", { method: "DELETE", token: chOwn.body!.accessToken })).status).toBe(403);
    expect((await call("/v1/me/delete", { token: chOwn.body!.accessToken, body: {} })).status).toBe(403);
    expect(
      (
        await call("/v1/me/delete", {
          token: chOwn.body!.accessToken,
          body: { ownershipPassword: OWNER_PW },
        })
      ).status,
    ).toBe(401);

    // Deleting with the new ownership password succeeds
    const del = await call("/v1/me/delete", {
      token: chOwn.body!.accessToken,
      body: { ownershipPassword: NEW_OWNER_PW },
    });
    expect(del.status).toBe(204);
    expect((await call("/v1/auth/refresh", { body: { refreshToken: chOwn.body!.refreshToken } })).status).toBe(401);

    // Deleted account tells user when they can reuse username (after verifying password)
    const loginDeleted = await call("/v1/auth/login", {
      body: { username: name, accountPassword: NEW_ACCT_PW },
    });
    expect(loginDeleted.status).toBe(403);
    expect(JSON.stringify(loginDeleted.body)).toContain("erased within");
    // Wrong password on deleted account still returns generic 401 (no deletion oracle)
    const loginWrong = await call("/v1/auth/login", {
      body: { username: name, accountPassword: "WrongPassword1" },
    });
    expect(loginWrong.status).toBe(401);
  });

  it("can disable password auth via feature flag", async () => {
    const { app } = await import("../src/app");
    const res = await app.request(
      "/v1/auth/username-available?username=TestName1",
      { headers: { "cf-connecting-ip": "10.88.0.1" } },
      { ...env, PASSWORD_AUTH_ENABLED: "false" },
    );
    expect(res.status).toBe(404);
  });
});
