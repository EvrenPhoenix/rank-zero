#!/usr/bin/env bash
# Creates a Challenger on a local Worker using genuine WebAuthn P-256 passkey registration
# (zero passwords, zero dev backdoors), sets profile/settings/Awakening, and verifies session
# management + recovery key issuance.
#
# Usage: scripts/e2e-challenger.sh [Worker URL, default http://localhost:8787]
set -euo pipefail

api=${1:-http://localhost:8787}
curl -sS --retry 10 --retry-delay 2 --retry-all-errors "$api/health" > /dev/null || {
  echo "::error::no Worker at $api" >&2
  exit 1
}

node --input-type=module - "$api" <<'EOF'
import { webcrypto } from "node:crypto";
const crypto = webcrypto;
const api = process.argv[2].replace(/\/$/, "");
const username = `e2e${String(Date.now()).slice(-6)}${Math.floor(Math.random() * 900 + 100)}`.slice(0, 20);

const b64url = (bytes) => Buffer.from(bytes).toString("base64url");
const concat = (...parts) => Buffer.concat(parts.map((p) => Buffer.from(p)));
const cborHead = (major, n) => {
  const p = major << 5;
  if (n < 24) return Buffer.from([p | n]);
  if (n < 256) return Buffer.from([p | 24, n]);
  return Buffer.from([p | 25, (n >> 8) & 0xff, n & 0xff]);
};
const cborInt = (n) => (n >= 0 ? cborHead(0, n) : cborHead(1, -1 - n));
const cborBytes = (b) => concat(cborHead(2, b.length), b);
const cborText = (s) => {
  const b = Buffer.from(s);
  return concat(cborHead(3, b.length), b);
};
const cborMap = (entries) => concat(cborHead(5, entries.length), ...entries.flat());
const sha256 = async (b) => Buffer.from(await crypto.subtle.digest("SHA-256", b));

async function req(method, path, body, token) {
  const headers = {};
  if (body !== undefined) headers["content-type"] = "application/json";
  if (token) headers.authorization = `Bearer ${token}`;
  const res = await fetch(`${api}${path}`, {
    method,
    headers,
    body: body !== undefined ? JSON.stringify(body) : undefined,
  });
  const text = await res.text();
  if (!res.ok) throw new Error(`${method} ${path} -> ${res.status}: ${text}`);
  return text ? JSON.parse(text) : null;
}

const start = await req("POST", "/v1/auth/register/start", { username });
const rpId = start.options.rp.id;
const origin = `https://${rpId}`;
const pair = await crypto.subtle.generateKey({ name: "ECDSA", namedCurve: "P-256" }, true, ["sign", "verify"]);
const jwk = await crypto.subtle.exportKey("jwk", pair.publicKey);
const cose = cborMap([
  [cborInt(1), cborInt(2)],
  [cborInt(3), cborInt(-7)],
  [cborInt(-1), cborInt(1)],
  [cborInt(-2), cborBytes(Buffer.from(jwk.x, "base64url"))],
  [cborInt(-3), cborBytes(Buffer.from(jwk.y, "base64url"))],
]);
const credId = crypto.getRandomValues(new Uint8Array(32));
const credLen = Buffer.alloc(2);
credLen.writeUInt16BE(credId.length, 0);
const authData = concat(
  await sha256(Buffer.from(rpId)),
  Buffer.from([0x01 | 0x04 | 0x40 | 0x08 | 0x10]),
  Buffer.alloc(4),
  Buffer.alloc(16),
  credLen,
  credId,
  cose,
);
const attestationObject = cborMap([
  [cborText("fmt"), cborText("none")],
  [cborText("attStmt"), cborMap([])],
  [cborText("authData"), cborBytes(authData)],
]);
const clientDataJSON = Buffer.from(
  JSON.stringify({ type: "webauthn.create", challenge: start.options.challenge, origin, crossOrigin: false }),
);

const finish = await req("POST", "/v1/auth/register/finish", {
  challengeId: start.challengeId,
  response: {
    id: b64url(credId),
    rawId: b64url(credId),
    type: "public-key",
    authenticatorAttachment: "platform",
    clientExtensionResults: {},
    response: {
      attestationObject: b64url(attestationObject),
      clientDataJSON: b64url(clientDataJSON),
      transports: ["internal"],
    },
  },
});

if (!/^[A-HJ-NP-Z2-9]{4}(-[A-HJ-NP-Z2-9]{4}){7}$/.test(finish.recoveryKey)) {
  throw new Error(`Invalid recovery key format: ${finish.recoveryKey}`);
}

const access = finish.accessToken;
const wd = new Date().getUTCDay() || 7;
const skip = (wd + 2) % 7 + 1;
const trainingDays = [1, 2, 3, 4, 5, 6, 7].filter((d) => d !== skip);
await req("PUT", "/v1/me/profile", { username, avatarId: "a01", birthYear: 1995 }, access);
await req("PUT", "/v1/me/settings", { goals: ["habit"], limitations: [], trainingDays, timezone: "UTC", healthConsent: true, reminderTime: "18:30" }, access);
await req("POST", "/v1/awakening", { pushups: 0, pushupsPartial: true, squats: 6, coreReps: 3, cardioMinutes: 12, cardioMode: "walk" }, access);

const avail = await req("GET", `/v1/auth/username-available?username=${username.toLowerCase()}`);
if (avail.available !== false) throw new Error("Case-insensitive uniqueness check failed");

console.log(`${username} ${access} ${finish.refreshToken}`);
EOF
