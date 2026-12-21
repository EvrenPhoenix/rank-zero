/**
 * WebAuthn / FIDO2 configuration and base64url helpers backed by `@simplewebauthn/server`.
 *
 * Strictly validates relying party ID, permitted origins (HTTPS + Android APK key hashes),
 * single-use challenges, user verification, and authenticator signature counters.
 */
import {
  generateAuthenticationOptions,
  generateRegistrationOptions,
  verifyAuthenticationResponse,
  verifyRegistrationResponse,
  type AuthenticationResponseJSON,
  type AuthenticatorTransport,
  type RegistrationResponseJSON,
} from "@simplewebauthn/server";

export interface RpConfig {
  rpID: string;
  rpName: string;
  expectedOrigins: string[];
}

export function getRpConfig(env: Env): RpConfig {
  const rpID = (env.RP_ID || "").trim();
  const rpName = (env.RP_NAME || "Rank Zero").trim();
  const configuredOrigins = (env.WEBAUTHN_ORIGINS || "")
    .split(",")
    .map((o) => o.trim())
    .filter(Boolean);
  const certOrigins = (env.ASSETLINKS_SHA256_FINGERPRINTS || "")
    .split(",")
    .map((fp) => fp.trim())
    .filter(Boolean)
    .map(sha256HexColonToAndroidOrigin)
    .filter((o): o is string => o !== null);
  const origins = [...new Set([...configuredOrigins, ...certOrigins])];
  return { rpID, rpName, expectedOrigins: origins };
}

/** Converts `AA:BB:...` SHA-256 certificate fingerprint into WebAuthn `android:apk-key-hash:<b64url>` origin. */
export function sha256HexColonToAndroidOrigin(fingerprint: string): string | null {
  const cleaned = fingerprint.replace(/:/g, "").trim();
  if (!/^[0-9a-fA-F]{64}$/.test(cleaned)) return null;
  const bytes = new Uint8Array(32);
  for (let i = 0; i < 32; i++) {
    bytes[i] = parseInt(cleaned.slice(i * 2, i * 2 + 2), 16);
  }
  return `android:apk-key-hash:${bytesToBase64Url(bytes)}`;
}

export function bytesToBase64Url(bytes: Uint8Array): string {
  let binary = "";
  for (let i = 0; i < bytes.length; i++) binary += String.fromCharCode(bytes[i]!);
  return btoa(binary).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}

export function base64UrlToBytes(b64url: string): Uint8Array<ArrayBuffer> {
  const padded = b64url.replace(/-/g, "+").replace(/_/g, "/") + "=".repeat((4 - (b64url.length % 4)) % 4);
  const binary = atob(padded);
  const buf = new ArrayBuffer(binary.length);
  const out = new Uint8Array(buf);
  for (let i = 0; i < binary.length; i++) out[i] = binary.charCodeAt(i);
  return out;
}

export function parseTransports(json: string): AuthenticatorTransport[] {
  try {
    const parsed = JSON.parse(json);
    if (Array.isArray(parsed)) return parsed.filter((t): t is AuthenticatorTransport => typeof t === "string");
  } catch {
    // ignore malformed legacy data
  }
  return [];
}

/** Builds Android Digital Asset Links statement for `/.well-known/assetlinks.json`. */
export function buildAssetLinks(env: Env) {
  const packageNames = (env.ASSETLINKS_PACKAGE_NAME || "")
    .split(",")
    .map((p) => p.trim())
    .filter(Boolean);
  const fingerprints = (env.ASSETLINKS_SHA256_FINGERPRINTS || "")
    .split(",")
    .map((f) => f.trim().toUpperCase())
    .filter((f) => /^([0-9A-F]{2}:){31}[0-9A-F]{2}$/.test(f));

  if (packageNames.length === 0 || fingerprints.length === 0) return [];
  return packageNames.map((packageName) => ({
    relation: ["delegate_permission/common.handle_all_urls", "delegate_permission/common.get_login_creds"],
    target: {
      namespace: "android_app",
      package_name: packageName,
      sha256_cert_fingerprints: fingerprints,
    },
  }));
}

export {
  generateAuthenticationOptions,
  generateRegistrationOptions,
  verifyAuthenticationResponse,
  verifyRegistrationResponse,
  type AuthenticationResponseJSON,
  type AuthenticatorTransport,
  type RegistrationResponseJSON,
};
