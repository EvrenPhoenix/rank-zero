import { jwtVerify, SignJWT } from "jose";
import { AppError } from "../errors";

export const ACCESS_TOKEN_TTL_S = 15 * 60;
const ISSUER = "rank-zero";
const AUDIENCE = "rank-zero-app";

function key(secret: string | undefined): Uint8Array {
  if (!secret || secret.length < 32) throw new AppError("internal", "Server auth is not configured");
  return new TextEncoder().encode(secret);
}

export async function signAccessToken(
  userId: string,
  secret: string | undefined,
  nowS = Math.floor(Date.now() / 1000),
) {
  return new SignJWT({})
    .setProtectedHeader({ alg: "HS256", typ: "JWT" })
    .setSubject(userId)
    .setIssuer(ISSUER)
    .setAudience(AUDIENCE)
    .setIssuedAt(nowS)
    .setExpirationTime(nowS + ACCESS_TOKEN_TTL_S)
    .sign(key(secret));
}

/** Returns the user id, or throws 401. */
export async function verifyAccessToken(token: string, secret: string | undefined): Promise<string> {
  try {
    const { payload } = await jwtVerify(token, key(secret), {
      issuer: ISSUER,
      audience: AUDIENCE,
      algorithms: ["HS256"],
    });
    if (typeof payload.sub !== "string") throw new Error("no sub");
    return payload.sub;
  } catch (e) {
    if (e instanceof AppError) throw e;
    throw new AppError("unauthorized", "Session expired. Sign in again.");
  }
}
