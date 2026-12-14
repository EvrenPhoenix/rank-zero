import { env, exports } from "cloudflare:workers";
import { isoWeekday } from "../src/domain/game";
import { localDate } from "../src/lib/time";

export const BASE = "https://api.rankzero.test";
let ipCounter = 1;

/** Each helper user gets its own fake IP so per-IP rate limits don't interfere between tests. */
export function newIp() {
  ipCounter++;
  return `10.${(ipCounter >> 16) & 255}.${(ipCounter >> 8) & 255}.${ipCounter & 255}`;
}

export async function call(path: string, init: { method?: string; token?: string; body?: unknown; ip?: string } = {}) {
  const headers: Record<string, string> = { "cf-connecting-ip": init.ip ?? newIp() };
  if (init.token) headers.authorization = `Bearer ${init.token}`;
  if (init.body !== undefined) headers["content-type"] = "application/json";
  const res = await exports.default.fetch(`${BASE}${path}`, {
    method: init.method ?? (init.body !== undefined ? "POST" : "GET"),
    headers,
    body: init.body !== undefined ? JSON.stringify(init.body) : undefined,
  });
  const text = await res.text();
  return { status: res.status, body: text ? (JSON.parse(text) as Record<string, any>) : null }; // eslint-disable-line @typescript-eslint/no-explicit-any
}

/** Signs in a fresh user via the dev-only magic link. */
export async function signIn(email = `c${crypto.randomUUID().slice(0, 8)}@example.com`) {
  const start = await call("/v1/auth/magic-link", { body: { email } });
  if (start.status !== 202) throw new Error(`magic-link ${start.status} ${JSON.stringify(start.body)}`);
  const v = await call("/v1/auth/magic-link/verify", { body: { token: start.body!.devToken } });
  if (v.status !== 200) throw new Error(`verify ${v.status}`);
  return v.body as { accessToken: string; refreshToken: string; isNewUser: boolean };
}

export const todayUtc = () => localDate("UTC");

/** Signed in + profile + settings (today is a training day) + Awakening done. */
export async function awakenedUser(awakening: Record<string, unknown> = {}, settings: Record<string, unknown> = {}) {
  const t = await signIn();
  const wd = isoWeekday(todayUtc());
  const trainingDays = [wd, (wd % 7) + 1, ((wd + 2) % 7) + 1].sort();
  const name = `c_${crypto.randomUUID().slice(0, 8)}`;
  const p = await call("/v1/me/profile", {
    method: "PUT",
    token: t.accessToken,
    body: { username: name, avatarId: "a01", birthYear: 1995 },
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
