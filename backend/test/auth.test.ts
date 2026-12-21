import { env, exports } from "cloudflare:workers";
import { describe, expect, it } from "vitest";
import {
  formatRecoveryKey,
  generateRecoveryKey,
  isValidRecoveryKeyFormat,
  normaliseRecoveryKeyInput,
  RECOVERY_KEY_ALPHABET,
  RECOVERY_KEY_LENGTH,
} from "../src/lib/auth/recovery-key";
import { buildAssetLinks, sha256HexColonToAndroidOrigin } from "../src/lib/auth/webauthn";
import { BASE, call, createRegistrationAttestation, createVirtualPasskey, reauthWithPasskey, signIn } from "./helpers";

describe("32-character recovery key cryptography & formatting", () => {
  it("generates exact 32-char keys from unambiguous alphabet excluding O, 0, I, 1 and symbols", () => {
    expect(RECOVERY_KEY_LENGTH).toBe(32);
    expect(RECOVERY_KEY_ALPHABET.length).toBe(32);
    expect(RECOVERY_KEY_ALPHABET).not.toMatch(/[O0I1]/);
    expect(RECOVERY_KEY_ALPHABET).toMatch(/^[A-Z2-9]{32}$/);

    const seen = new Set<string>();
    for (let i = 0; i < 64; i++) {
      const k = generateRecoveryKey();
      expect(k.length).toBe(32);
      expect(isValidRecoveryKeyFormat(k)).toBe(true);
      expect(k).not.toMatch(/[O0I1]/);
      const formatted = formatRecoveryKey(k);
      expect(formatted).toMatch(/^[A-HJ-NP-Z2-9]{4}(-[A-HJ-NP-Z2-9]{4}){7}$/);
      expect(normaliseRecoveryKeyInput(formatted.toLowerCase().replace(/-/g, "  "))).toBe(k);
      seen.add(k);
    }
    expect(seen.size).toBe(64);
  });

  it("rejects wrong length, ambiguous characters, and symbols", () => {
    expect(isValidRecoveryKeyFormat("A".repeat(31))).toBe(false);
    expect(isValidRecoveryKeyFormat("A".repeat(33))).toBe(false);
    expect(isValidRecoveryKeyFormat("O" + "A".repeat(31))).toBe(false);
    expect(isValidRecoveryKeyFormat("0" + "A".repeat(31))).toBe(false);
    expect(isValidRecoveryKeyFormat("I" + "A".repeat(31))).toBe(false);
    expect(isValidRecoveryKeyFormat("1" + "A".repeat(31))).toBe(false);
    expect(isValidRecoveryKeyFormat("!" + "A".repeat(31))).toBe(false);
  });
});

describe("Digital Asset Links & legacy route removal", () => {
  it("builds valid Digital Asset Links JSON and Android APK origin hashes", () => {
    const fp = Array(32).fill("AB").join(":");
    const links = buildAssetLinks({
      ...env,
      ASSETLINKS_PACKAGE_NAME: "app.rankzero.android",
      ASSETLINKS_SHA256_FINGERPRINTS: fp,
    });
    expect(links).toHaveLength(1);
    expect(links[0]!.relation).toContain("delegate_permission/common.get_login_creds");
    expect(links[0]!.target.sha256_cert_fingerprints).toEqual([fp]);
    expect(sha256HexColonToAndroidOrigin(fp)).toMatch(/^android:apk-key-hash:[A-Za-z0-9_-]{43}$/);
    expect(sha256HexColonToAndroidOrigin("invalid")).toBeNull();
  });

  it("serves /.well-known/assetlinks.json with JSON content type", async () => {
    const res = await exports.default.fetch(`${BASE}/.well-known/assetlinks.json`);
    expect(res.status).toBe(200);
    expect(res.headers.get("content-type")).toContain("application/json");
    expect(Array.isArray(await res.json())).toBe(true);
  });

  it("returns 404 for every obsolete Google, magic-link, password and dual-password endpoint", async () => {
    const user = await signIn();
    for (const [method, path, authed] of [
      ["POST", "/v1/auth/google", false],
      ["POST", "/v1/auth/magic-link", false],
      ["POST", "/v1/auth/magic-link/verify", false],
      ["POST", "/v1/auth/register", false],
      ["POST", "/v1/auth/login", false],
      ["POST", "/v1/auth/reset-password", false],
      ["POST", "/v1/me/password", true],
      ["POST", "/v1/me/ownership-password", true],
      ["POST", "/v1/me/delete", true],
    ] as const) {
      const r = await call(path, { method, body: {}, ...(authed ? { token: user.accessToken } : {}) });
      expect(r.status, `${method} ${path}`).toBe(404);
    }
  });
});

describe("Username availability and validation", () => {
  it("enforces rules, reserved names, case-insensitive uniqueness, and no-store cache headers", async () => {
    const badShort = await call("/v1/auth/username-available?username=ab");
    expect(badShort.status).toBe(200);
    expect(badShort.headers.get("cache-control")).toBe("no-store");
    expect(badShort.body).toMatchObject({ valid: false, available: false, message: "Username too short" });

    const badLong = await call(`/v1/auth/username-available?username=${"a".repeat(21)}`);
    expect(badLong.body).toMatchObject({ valid: false, available: false, message: "Username too long" });

    const badChars = await call("/v1/auth/username-available?username=bad_name");
    expect(badChars.body).toMatchObject({ valid: false, available: false, message: "Invalid characters" });

    const reserved = await call("/v1/auth/username-available?username=Admin");
    expect(reserved.body).toMatchObject({
      valid: false,
      available: false,
      code: "reserved",
      message: "Username unavailable",
    });

    const reservedPrefix = await call("/v1/auth/username-available?username=RankZeroBoss");
    expect(reservedPrefix.body).toMatchObject({
      valid: false,
      available: false,
      code: "reserved",
      message: "Username unavailable",
    });

    // Founder name and ordinary words containing reserved/IP substrings must NOT be blocked.
    for (const okName of ["Evren", "Evren99", "Groot", "Navigate", "Submit", "Player1", "Hunter99"]) {
      const res = await call(`/v1/auth/username-available?username=${okName}`);
      expect(res.body, okName).toMatchObject({
        valid: true,
        available: true,
        code: "ok",
        message: "Username available",
      });
    }

    // Cancelled / abandoned register/start must never reserve the username.
    const retryName = `Retry${crypto.randomUUID().replace(/-/g, "").slice(0, 6)}`;
    const regStart = await call("/v1/auth/register/start", { method: "POST", body: { username: retryName } });
    expect(regStart.status).toBe(200);
    const stillAvail = await call(`/v1/auth/username-available?username=${retryName}`);
    expect(stillAvail.body).toMatchObject({ valid: true, available: true, code: "ok", message: "Username available" });

    const unique = `Knox${crypto.randomUUID().replace(/-/g, "").slice(0, 6)}`;
    const avail = await call(`/v1/auth/username-available?username=${unique}`);
    expect(avail.body).toMatchObject({ valid: true, available: true, code: "ok", message: "Username available" });

    await signIn(unique);
    const takenLower = await call(`/v1/auth/username-available?username=${unique.toLowerCase()}`);
    expect(takenLower.body).toMatchObject({
      valid: true,
      available: false,
      code: "taken",
      message: "Username already taken",
    });
    const takenUpper = await call(`/v1/auth/username-available?username=${unique.toUpperCase()}`);
    expect(takenUpper.body).toMatchObject({
      valid: true,
      available: false,
      code: "taken",
      message: "Username already taken",
    });
  });
});

describe("Passkey registration, sign-in, and challenge security", () => {
  it("registers a user with preserved capitalisation, returns a 32-char recovery key once, and stores only its hash", async () => {
    const name = `Blade${crypto.randomUUID().replace(/-/g, "").slice(0, 6)}`;
    const user = await signIn(name);
    expect(user.isNewUser).toBe(true);
    expect(user.username).toBe(name);
    expect(user.recoveryKey).toMatch(/^[A-HJ-NP-Z2-9]{4}(-[A-HJ-NP-Z2-9]{4}){7}$/);

    const rkRow = await env.DB.prepare(
      "SELECT key_hash, status FROM recovery_keys WHERE user_id = (SELECT user_id FROM accounts WHERE username = ?)",
    )
      .bind(name)
      .first<{ key_hash: string; status: string }>();
    expect(rkRow!.status).toBe("active");
    expect(rkRow!.key_hash).toMatch(/^rk_v2\$100000\$/);
    expect(rkRow!.key_hash).not.toContain(normaliseRecoveryKeyInput(user.recoveryKey));

    const me = await call("/v1/me", { token: user.accessToken });
    expect(me.status).toBe(200);
    expect(me.body).toMatchObject({
      username: name,
      passkeyCount: 1,
      recoveryKeyConfirmed: false,
    });
    expect(JSON.stringify(me.body)).not.toContain(user.recoveryKey);

    const confirm = await call("/v1/me/recovery-key/confirm", { method: "POST", token: user.accessToken });
    expect(confirm.status).toBe(200);
    const me2 = await call("/v1/me", { token: user.accessToken });
    expect(me2.body!.recoveryKeyConfirmed).toBe(true);
  });

  it("does not reserve a username if registration is cancelled or fails verification", async () => {
    const name = `Cancel${crypto.randomUUID().replace(/-/g, "").slice(0, 6)}`;
    const start = await call("/v1/auth/register/start", { body: { username: name } });
    expect(start.status).toBe(200);
    // Wrong origin rejected
    const badAtt = await createRegistrationAttestation(
      start.body!.options.challenge as string,
      start.body!.options.rp.id as string,
      { origin: "https://evil.example" },
    );
    const badFinish = await call("/v1/auth/register/finish", {
      body: { challengeId: start.body!.challengeId, response: badAtt.response },
    });
    expect(badFinish.status).toBe(401);

    // Reusing the consumed challenge also fails
    const replay = await call("/v1/auth/register/finish", {
      body: { challengeId: start.body!.challengeId, response: badAtt.response },
    });
    expect(replay.status).toBe(401);

    // Username is still available!
    const avail = await call(`/v1/auth/username-available?username=${name}`);
    expect(avail.body!.available).toBe(true);
  });

  it("supports discoverable (usernameless) sign-in and rejects counter rollback replays", async () => {
    const user = await signIn();
    // Sign in WITHOUT providing username
    const start = await call("/v1/auth/login/start", { body: {} });
    expect(start.status).toBe(200);
    expect(start.body!.options.allowCredentials).toBeUndefined();

    const assertion = await user.passkeyDevice.createAssertion(start.body!.options.challenge as string, {
      counter: 10,
    });
    const finish = await call("/v1/auth/login/finish", {
      body: { challengeId: start.body!.challengeId, response: assertion },
      headers: { "x-device-name": "Tablet" },
    });
    expect(finish.status).toBe(200);
    expect(finish.body!.sessionId).not.toBe(user.sessionId);

    // Replayed/regressed counter (<= 10) must be rejected as clone signal
    const start2 = await call("/v1/auth/login/start", { body: {} });
    const replayed = await user.passkeyDevice.createAssertion(start2.body!.options.challenge as string, {
      counter: 5,
    });
    const finish2 = await call("/v1/auth/login/finish", {
      body: { challengeId: start2.body!.challengeId, response: replayed },
    });
    expect(finish2.status).toBe(401);
  });
});

describe("Account recovery with 32-char single-use recovery key", () => {
  it("recovers account, revokes old passkeys/sessions/key, handles formatting, and blocks reuse", async () => {
    const user = await signIn();
    const oldKeyFormatted = user.recoveryKey;
    const messyKey = oldKeyFormatted.toLowerCase().replace(/-/g, "  ");

    // Wrong key returns generic 401
    const bad = await call("/v1/auth/recover/start", {
      body: { username: user.username, recoveryKey: formatRecoveryKey(generateRecoveryKey()) },
    });
    expect(bad.status).toBe(401);

    // Interrupted recovery (aborted before finish) leaves old passkey & session intact
    const aborted = await call("/v1/auth/recover/start", {
      body: { username: user.username.toLowerCase(), recoveryKey: messyKey },
    });
    expect(aborted.status).toBe(200);
    expect((await call("/v1/me", { token: user.accessToken })).status).toBe(200);

    // Full recovery using messy lower-case spaced key
    const rStart = await call("/v1/auth/recover/start", {
      body: { username: user.username.toUpperCase(), recoveryKey: messyKey },
    });
    expect(rStart.status).toBe(200);
    const newAtt = await createRegistrationAttestation(
      rStart.body!.options.challenge as string,
      rStart.body!.options.rp.id as string,
    );
    const rFinish = await call("/v1/auth/recover/finish", {
      body: { challengeId: rStart.body!.challengeId, response: newAtt.response, label: "Replacement Phone" },
    });
    expect(rFinish.status).toBe(200);
    expect(rFinish.body!.recoveryKey).not.toBe(oldKeyFormatted);
    expect(rFinish.body!.recoveryKey).toMatch(/^[A-HJ-NP-Z2-9]{4}(-[A-HJ-NP-Z2-9]{4}){7}$/);

    // Old session is immediately revoked!
    expect((await call("/v1/me", { token: user.accessToken })).status).toBe(401);
    // New session works!
    expect((await call("/v1/me", { token: rFinish.body!.accessToken })).status).toBe(200);

    // Old passkey no longer works!
    const oldLoginStart = await call("/v1/auth/login/start", { body: {} });
    const oldAssertion = await user.passkeyDevice.createAssertion(oldLoginStart.body!.options.challenge as string);
    expect(
      (
        await call("/v1/auth/login/finish", {
          body: { challengeId: oldLoginStart.body!.challengeId, response: oldAssertion },
        })
      ).status,
    ).toBe(401);

    // Old recovery key can never be reused!
    const reuse = await call("/v1/auth/recover/start", {
      body: { username: user.username, recoveryKey: oldKeyFormatted },
    });
    expect(reuse.status).toBe(401);

    // Simultaneous recovery finish with the same already-consumed old key fails cleanly
    const simFinish = await call("/v1/auth/recover/finish", {
      body: { challengeId: aborted.body!.challengeId, response: newAtt.response },
    });
    expect(simFinish.status).toBe(401);
  });

  it("locks recovery after 5 failed attempts", async () => {
    const user = await signIn();
    for (let i = 0; i < 4; i++) {
      const r = await call("/v1/auth/recover/start", {
        body: { username: user.username, recoveryKey: formatRecoveryKey(generateRecoveryKey()) },
      });
      expect(r.status).toBe(401);
    }
    const fifth = await call("/v1/auth/recover/start", {
      body: { username: user.username, recoveryKey: formatRecoveryKey(generateRecoveryKey()) },
    });
    expect(fifth.status).toBe(429);
    // Even the real key is temporarily blocked during lockout
    const duringLock = await call("/v1/auth/recover/start", {
      body: { username: user.username, recoveryKey: user.recoveryKey },
    });
    expect(duringLock.status).toBe(429);
  });
});

describe("Account & Security settings, sessions, reauth, export, and delete", () => {
  it("lists/adds/removes passkeys, enforces last-passkey guard, and changes username preserving userId", async () => {
    const user = await signIn();
    const initialMe = (await call("/v1/me", { token: user.accessToken })).body!;
    const userId = initialMe.userId;

    // Cannot remove the only passkey
    const rmGrant = await reauthWithPasskey(user.accessToken, user.passkeyDevice, "remove_passkey");
    const rmOnly = await call(`/v1/me/passkeys/${user.passkey.id}`, {
      method: "DELETE",
      token: user.accessToken,
      headers: { "x-reauth-token": rmGrant },
    });
    expect(rmOnly.status).toBe(409);

    // Add second passkey
    const addGrant = await reauthWithPasskey(user.accessToken, user.passkeyDevice, "add_passkey");
    const addStart = await call("/v1/me/passkeys/start", {
      method: "POST",
      token: user.accessToken,
      body: { reauthToken: addGrant },
    });
    expect(addStart.status).toBe(200);
    const secondDevice = await createVirtualPasskey(addStart.body!.options.rp.id as string);
    const secondAtt = await createRegistrationAttestation(
      addStart.body!.options.challenge as string,
      addStart.body!.options.rp.id as string,
      { passkey: secondDevice },
    );
    const addFinish = await call("/v1/me/passkeys/finish", {
      method: "POST",
      token: user.accessToken,
      body: { challengeId: addStart.body!.challengeId, response: secondAtt.response, label: "Backup Key" },
    });
    expect(addFinish.status).toBe(201);
    expect((await call("/v1/me/passkeys", { token: user.accessToken })).body).toHaveLength(2);

    // Remove first passkey now that a second exists
    const rmGrant2 = await reauthWithPasskey(user.accessToken, secondDevice, "remove_passkey");
    const rmOk = await call(`/v1/me/passkeys/${user.passkey.id}`, {
      method: "DELETE",
      token: user.accessToken,
      headers: { "x-reauth-token": rmGrant2 },
    });
    expect(rmOk.status).toBe(204);

    // Change username preserving userId
    const newName = `Renamed${crypto.randomUUID().replace(/-/g, "").slice(0, 6)}`;
    const nameGrant = await reauthWithPasskey(user.accessToken, secondDevice, "change_username");
    const changed = await call("/v1/me/username", {
      method: "PUT",
      token: user.accessToken,
      body: { username: newName, reauthToken: nameGrant },
    });
    expect(changed.status).toBe(200);
    expect(changed.body!.username).toBe(newName);
    const afterMe = (await call("/v1/me", { token: user.accessToken })).body!;
    expect(afterMe.userId).toBe(userId);
    expect(afterMe.username).toBe(newName);

    // Regenerate recovery key invalidates previous one
    const regenGrant = await reauthWithPasskey(user.accessToken, secondDevice, "regenerate_recovery_key");
    const regen = await call("/v1/me/recovery-key/regenerate", {
      method: "POST",
      token: user.accessToken,
      body: { reauthToken: regenGrant },
    });
    expect(regen.status).toBe(200);
    expect(regen.body!.recoveryKey).not.toBe(user.recoveryKey);
    expect(
      (await call("/v1/auth/recover/start", { body: { username: newName, recoveryKey: user.recoveryKey } })).status,
    ).toBe(401);

    // GDPR export includes accounts and excludes all secret tables
    const exp = await call("/v1/me/export", { token: user.accessToken });
    expect(exp.status).toBe(200);
    expect(exp.body!.accounts).toHaveLength(1);
    expect(exp.body!.passkeys).toBeUndefined();
    expect(exp.body!.recovery_keys).toBeUndefined();
    expect(exp.body!.refresh_tokens).toBeUndefined();

    // Delete requires fresh reauth
    const noGrant = await call("/v1/me", { method: "DELETE", token: user.accessToken });
    expect(noGrant.status).toBe(400);
    const delGrant = await reauthWithPasskey(user.accessToken, secondDevice, "delete_account");
    const delOk = await call("/v1/me", {
      method: "DELETE",
      token: user.accessToken,
      headers: { "x-reauth-token": delGrant },
    });
    expect(delOk.status).toBe(204);
    expect((await call("/v1/me", { token: user.accessToken })).status).toBe(401);
  });

  it("manages multiple sessions, revokes single or other sessions instantly, and rotates refresh tokens", async () => {
    const user = await signIn();
    // Create a second session
    const lStart = await call("/v1/auth/login/start", { body: {} });
    const lAssert = await user.passkeyDevice.createAssertion(lStart.body!.options.challenge as string);
    const session2 = (
      await call("/v1/auth/login/finish", {
        body: { challengeId: lStart.body!.challengeId, response: lAssert },
        headers: { "x-device-name": "Backup Tablet" },
      })
    ).body!;

    const sessions = (await call("/v1/me/sessions", { token: user.accessToken })).body! as unknown as {
      sessionId: string;
      deviceName: string;
      current: boolean;
    }[];
    expect(sessions.length).toBe(2);
    expect(sessions.find((s) => s.current)?.sessionId).toBe(user.sessionId);

    // Revoke other sessions
    const revoked = await call("/v1/me/sessions/revoke-others", { method: "POST", token: user.accessToken });
    expect(revoked.status).toBe(200);
    expect(revoked.body!.revokedCount).toBe(1);
    expect((await call("/v1/me", { token: session2.accessToken })).status).toBe(401);
    expect((await call("/v1/me", { token: user.accessToken })).status).toBe(200);

    // Rotate refresh token
    const r1 = await call("/v1/auth/refresh", { body: { refreshToken: user.refreshToken } });
    expect(r1.status).toBe(200);
    const r2 = await call("/v1/auth/refresh", { body: { refreshToken: r1.body!.refreshToken } });
    expect(r2.status).toBe(200);

    // Reuse detection revokes the family
    expect((await call("/v1/auth/refresh", { body: { refreshToken: user.refreshToken } })).status).toBe(401);
    expect((await call("/v1/me", { token: r2.body!.accessToken })).status).toBe(401);
  });
});
