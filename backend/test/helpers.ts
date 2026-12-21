import { env, exports } from "cloudflare:workers";
import { isoWeekday } from "../src/domain/game";
import { bytesToBase64Url } from "../src/lib/auth/webauthn";
import { localDate } from "../src/lib/time";

export const BASE = "https://api.rankzero.test";
export const TEST_ORIGIN = "https://api.rankzero.test";
let ipCounter = 1;

/** Each helper user gets its own fake IP so per-IP rate limits don't interfere between tests. */
export function newIp() {
  ipCounter++;
  return `10.${(ipCounter >> 16) & 255}.${(ipCounter >> 8) & 255}.${ipCounter & 255}`;
}

export async function call(
  path: string,
  init: { method?: string; token?: string; body?: unknown; ip?: string; headers?: Record<string, string> } = {},
) {
  const headers: Record<string, string> = { "cf-connecting-ip": init.ip ?? newIp(), ...(init.headers ?? {}) };
  if (init.token) headers.authorization = `Bearer ${init.token}`;
  if (init.body !== undefined) headers["content-type"] = "application/json";
  const res = await exports.default.fetch(`${BASE}${path}`, {
    method: init.method ?? (init.body !== undefined ? "POST" : "GET"),
    headers,
    body: init.body !== undefined ? JSON.stringify(init.body) : undefined,
  });
  const text = await res.text();
  return {
    status: res.status,
    headers: res.headers,
    body: text ? (JSON.parse(text) as Record<string, any>) : null, // eslint-disable-line @typescript-eslint/no-explicit-any
  };
}

// ------------------------------------------------------------------ minimal CBOR + WebAuthn virtual authenticator

function concatBytes(...parts: Uint8Array[]): Uint8Array<ArrayBuffer> {
  const total = parts.reduce((s, p) => s + p.length, 0);
  const buf = new ArrayBuffer(total);
  const out = new Uint8Array(buf);
  let offset = 0;
  for (const p of parts) {
    out.set(p, offset);
    offset += p.length;
  }
  return out;
}

function cborHead(major: number, n: number): Uint8Array {
  const prefix = major << 5;
  if (n < 24) return new Uint8Array([prefix | n]);
  if (n < 0x100) return new Uint8Array([prefix | 24, n]);
  if (n < 0x10000) return new Uint8Array([prefix | 25, (n >> 8) & 0xff, n & 0xff]);
  return new Uint8Array([prefix | 26, (n >>> 24) & 0xff, (n >>> 16) & 0xff, (n >>> 8) & 0xff, n & 0xff]);
}

function cborInt(n: number): Uint8Array {
  return n >= 0 ? cborHead(0, n) : cborHead(1, -1 - n);
}

function cborBytes(b: Uint8Array): Uint8Array {
  return concatBytes(cborHead(2, b.length), b);
}

function cborText(s: string): Uint8Array {
  const b = new TextEncoder().encode(s);
  return concatBytes(cborHead(3, b.length), b);
}

function cborMap(entries: [Uint8Array, Uint8Array][]): Uint8Array {
  return concatBytes(cborHead(5, entries.length), ...entries.flat());
}

/** Converts IEEE P1363 raw ECDSA signature (r || s) into ASN.1 DER format expected by WebAuthn. */
function p1363ToDer(sig: Uint8Array): Uint8Array<ArrayBuffer> {
  const derInt = (part: Uint8Array): Uint8Array => {
    let i = 0;
    while (i < part.length - 1 && part[i] === 0) i++;
    const slice = part.slice(i);
    const body = slice[0]! & 0x80 ? concatBytes(new Uint8Array([0]), slice) : slice;
    return concatBytes(new Uint8Array([0x02, body.length]), body);
  };
  const r = derInt(sig.slice(0, 32));
  const s = derInt(sig.slice(32, 64));
  return concatBytes(new Uint8Array([0x30, r.length + s.length]), r, s);
}

async function sha256(bytes: Uint8Array): Promise<Uint8Array<ArrayBuffer>> {
  const copy = new Uint8Array(new ArrayBuffer(bytes.byteLength));
  copy.set(bytes);
  return new Uint8Array(await crypto.subtle.digest("SHA-256", copy));
}

export interface VirtualPasskey {
  credentialId: string;
  rawCredentialId: Uint8Array;
  privateKey: CryptoKey;
  publicKeyCose: Uint8Array;
  rpId: string;
  counter: number;
  userHandle: Uint8Array;
  createAssertion: (
    challenge: string,
    opts?: { origin?: string; rpId?: string; userVerified?: boolean; counter?: number },
  ) => Promise<Record<string, unknown>>;
}

export async function createVirtualPasskey(
  rpId: string,
  userHandle: Uint8Array = crypto.getRandomValues(new Uint8Array(16)),
): Promise<VirtualPasskey> {
  const pair = (await crypto.subtle.generateKey({ name: "ECDSA", namedCurve: "P-256" }, true, [
    "sign",
    "verify",
  ])) as CryptoKeyPair;
  const jwk = (await crypto.subtle.exportKey("jwk", pair.publicKey)) as JsonWebKey;
  const fromB64Url = (s: string) => {
    const padded = s.replace(/-/g, "+").replace(/_/g, "/") + "=".repeat((4 - (s.length % 4)) % 4);
    const bin = atob(padded);
    return Uint8Array.from(bin, (c) => c.charCodeAt(0));
  };
  const x = fromB64Url(jwk.x!);
  const y = fromB64Url(jwk.y!);
  const publicKeyCose = cborMap([
    [cborInt(1), cborInt(2)], // kty: EC2
    [cborInt(3), cborInt(-7)], // alg: ES256
    [cborInt(-1), cborInt(1)], // crv: P-256
    [cborInt(-2), cborBytes(x)],
    [cborInt(-3), cborBytes(y)],
  ]);
  const rawCredentialId = crypto.getRandomValues(new Uint8Array(32));
  const credentialId = bytesToBase64Url(rawCredentialId);
  const passkey: VirtualPasskey = {
    credentialId,
    rawCredentialId,
    privateKey: pair.privateKey,
    publicKeyCose,
    rpId,
    counter: 0,
    userHandle,
    async createAssertion(challenge, opts = {}) {
      const targetRpId = opts.rpId ?? rpId;
      const origin = opts.origin ?? TEST_ORIGIN;
      const uv = opts.userVerified ?? true;
      const nextCounter = opts.counter ?? passkey.counter + 1;
      passkey.counter = nextCounter;
      const clientDataJSON = new TextEncoder().encode(
        JSON.stringify({ type: "webauthn.get", challenge, origin, crossOrigin: false }),
      );
      const rpIdHash = await sha256(new TextEncoder().encode(targetRpId));
      const flags = new Uint8Array([0x01 | (uv ? 0x04 : 0x00) | 0x08 | 0x10]); // UP + UV + BE + BS
      const signCount = new Uint8Array(4);
      new DataView(signCount.buffer).setUint32(0, nextCounter, false);
      const authData = concatBytes(rpIdHash, flags, signCount);
      const clientDataHash = await sha256(clientDataJSON);
      const signedPayload = concatBytes(authData, clientDataHash);
      const rawSig = new Uint8Array(
        await crypto.subtle.sign({ name: "ECDSA", hash: "SHA-256" }, pair.privateKey, signedPayload),
      );
      return {
        id: credentialId,
        rawId: credentialId,
        type: "public-key",
        authenticatorAttachment: "platform",
        clientExtensionResults: {},
        response: {
          authenticatorData: bytesToBase64Url(authData),
          clientDataJSON: bytesToBase64Url(clientDataJSON),
          signature: bytesToBase64Url(p1363ToDer(rawSig)),
          userHandle: bytesToBase64Url(userHandle),
        },
      };
    },
  };
  return passkey;
}

export async function createRegistrationAttestation(
  challenge: string,
  rpId: string,
  opts: { origin?: string; userVerified?: boolean; userHandle?: Uint8Array; passkey?: VirtualPasskey } = {},
) {
  const passkey = opts.passkey ?? (await createVirtualPasskey(rpId, opts.userHandle));
  const origin = opts.origin ?? TEST_ORIGIN;
  const uv = opts.userVerified ?? true;
  const clientDataJSON = new TextEncoder().encode(
    JSON.stringify({ type: "webauthn.create", challenge, origin, crossOrigin: false }),
  );
  const rpIdHash = await sha256(new TextEncoder().encode(rpId));
  const flags = new Uint8Array([0x01 | (uv ? 0x04 : 0x00) | 0x40 | 0x08 | 0x10]); // UP + UV + AT + BE + BS
  const signCount = new Uint8Array(4);
  const aaguid = new Uint8Array(16);
  const credLen = new Uint8Array(2);
  new DataView(credLen.buffer).setUint16(0, passkey.rawCredentialId.length, false);
  const authData = concatBytes(
    rpIdHash,
    flags,
    signCount,
    aaguid,
    credLen,
    passkey.rawCredentialId,
    passkey.publicKeyCose,
  );
  const attestationObject = cborMap([
    [cborText("fmt"), cborText("none")],
    [cborText("attStmt"), cborMap([])],
    [cborText("authData"), cborBytes(authData)],
  ]);
  return {
    passkey,
    response: {
      id: passkey.credentialId,
      rawId: passkey.credentialId,
      type: "public-key" as const,
      authenticatorAttachment: "platform" as const,
      clientExtensionResults: {},
      response: {
        attestationObject: bytesToBase64Url(attestationObject),
        clientDataJSON: bytesToBase64Url(clientDataJSON),
        transports: ["internal", "hybrid"],
      },
    },
  };
}

export async function reauthWithPasskey(
  accessToken: string,
  passkey: VirtualPasskey,
  scope: "change_username" | "add_passkey" | "remove_passkey" | "regenerate_recovery_key" | "delete_account",
): Promise<string> {
  const start = await call("/v1/me/reauth/start", { method: "POST", token: accessToken });
  if (start.status !== 200) throw new Error(`reauth/start ${start.status} ${JSON.stringify(start.body)}`);
  const assertion = await passkey.createAssertion(start.body!.options.challenge as string);
  const finish = await call("/v1/me/reauth/finish", {
    method: "POST",
    token: accessToken,
    body: { challengeId: start.body!.challengeId, scope, response: assertion },
  });
  if (finish.status !== 200) throw new Error(`reauth/finish ${finish.status} ${JSON.stringify(finish.body)}`);
  return finish.body!.reauthToken as string;
}

/** Registers a fresh user using a real WebAuthn P-256 virtual passkey. */
export async function signIn(username = `User${crypto.randomUUID().replace(/-/g, "").slice(0, 10)}`) {
  const start = await call("/v1/auth/register/start", { body: { username } });
  if (start.status !== 200) throw new Error(`register/start ${start.status} ${JSON.stringify(start.body)}`);
  const options = start.body!.options as { challenge: string; rp: { id: string } };
  const att = await createRegistrationAttestation(options.challenge, options.rp.id);
  const finish = await call("/v1/auth/register/finish", {
    body: { challengeId: start.body!.challengeId, response: att.response, label: "Test Phone" },
    headers: { "x-device-name": "Pixel 9 Test" },
  });
  if (finish.status !== 201) throw new Error(`register/finish ${finish.status} ${JSON.stringify(finish.body)}`);
  return {
    ...(finish.body as {
      accessToken: string;
      refreshToken: string;
      expiresIn: number;
      sessionId: string;
      isNewUser: boolean;
      username: string;
      recoveryKey: string;
      passkey: { id: string };
    }),
    passkeyDevice: att.passkey,
  };
}

export const todayUtc = () => localDate("UTC");

/** Signed in + profile + settings (today is a training day) + Awakening done. */
export async function awakenedUser(awakening: Record<string, unknown> = {}, settings: Record<string, unknown> = {}) {
  const t = await signIn();
  const wd = isoWeekday(todayUtc());
  const trainingDays = [wd, (wd % 7) + 1, ((wd + 2) % 7) + 1].sort();
  const p = await call("/v1/me/profile", {
    method: "PUT",
    token: t.accessToken,
    body: { username: t.username, avatarId: "a01", birthYear: 1995 },
  });
  if (p.status !== 200) throw new Error(`profile ${p.status} ${JSON.stringify(p.body)}`);
  const s = await call("/v1/me/settings", {
    method: "PUT",
    token: t.accessToken,
    body: {
      goals: ["habit"],
      limitations: [],
      trainingDays,
      timezone: "UTC",
      healthConsent: true,
      reminderTime: "18:30",
      ...settings,
    },
  });
  if (s.status !== 200) throw new Error(`settings ${s.status} ${JSON.stringify(s.body)}`);
  const a = await call("/v1/awakening", {
    token: t.accessToken,
    body: {
      pushups: 0,
      pushupsPartial: true,
      squats: 6,
      coreReps: 3,
      cardioMinutes: 12,
      cardioMode: "walk",
      ...awakening,
    },
  });
  if (a.status !== 200) throw new Error(`awakening ${a.status} ${JSON.stringify(a.body)}`);
  return { ...t, awakening: a.body!, trainingDays };
}

export { env };

/** A party of [n] awakened Challengers, the first its leader. */
export async function partyOf(n: number) {
  const users = [];
  for (let i = 0; i < n; i++) users.push(await awakenedUser());
  const created = await call("/v1/party", { method: "POST", token: users[0]!.accessToken });
  for (const u of users.slice(1))
    await call("/v1/party/join", { token: u.accessToken, body: { code: created.body!.party.inviteCode } });
  return { users, partyId: created.body!.party.id as string };
}
