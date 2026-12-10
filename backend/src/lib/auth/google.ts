import { createRemoteJWKSet, jwtVerify, type JWTVerifyGetKey } from "jose";
import { AppError } from "../errors";

export const GOOGLE_JWKS_URL = "https://www.googleapis.com/oauth2/v3/certs";
let jwks: JWTVerifyGetKey | undefined;

export interface GoogleIdentity {
  sub: string;
  email: string;
}

/**
 * Verifies a Google ID token from Android Credential Manager ("Sign in with
 * Google"): RS256 signature against Google's keys, issuer, audience = our Web
 * client ID, expiry, verified email.
 */
export async function verifyGoogleIdToken(idToken: string, webClientId: string | undefined): Promise<GoogleIdentity> {
  if (!webClientId) throw new AppError("internal", "Google Sign-In is not configured");
  jwks ??= createRemoteJWKSet(new URL(GOOGLE_JWKS_URL));
  try {
    const { payload } = await jwtVerify(idToken, jwks, {
      issuer: ["https://accounts.google.com", "accounts.google.com"],
      audience: webClientId,
      algorithms: ["RS256"],
    });
    if (typeof payload.sub !== "string" || typeof payload.email !== "string") throw new Error("missing claims");
    if (payload.email_verified !== true) throw new AppError("unauthorized", "Google email is not verified");
    return { sub: payload.sub, email: payload.email.toLowerCase() };
  } catch (e) {
    if (e instanceof AppError) throw e;
    throw new AppError("unauthorized", "Google sign-in failed");
  }
}

/** Tests only: forget cached Google keys. */
export function resetGoogleKeysCache() {
  jwks = undefined;
}
