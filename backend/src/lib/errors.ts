import { z } from "@hono/zod-openapi";

/** Every error response from the API has this shape. */
export const ErrorResponseSchema = z
  .object({
    error: z.object({
      code: z.string().openapi({ example: "not_found" }),
      message: z.string().openapi({ example: "Route not found" }),
      requestId: z.string().openapi({ example: "6f1c0e0e-6a1b-4c1e-9d3a-1f0f7d9b2a11" }),
      details: z.unknown().optional(),
    }),
  })
  .openapi("ErrorResponse");

export type ErrorCode =
  "bad_request" | "unauthorized" | "forbidden" | "not_found" | "conflict" | "rate_limited" | "internal";

const STATUS: Record<ErrorCode, 400 | 401 | 403 | 404 | 409 | 429 | 500> = {
  bad_request: 400,
  unauthorized: 401,
  forbidden: 403,
  not_found: 404,
  conflict: 409,
  rate_limited: 429,
  internal: 500,
};

export class AppError extends Error {
  constructor(
    readonly code: ErrorCode,
    message: string,
    readonly details?: unknown,
  ) {
    super(message);
    this.name = "AppError";
  }

  get status() {
    return STATUS[this.code];
  }
}

export function errorBody(code: ErrorCode, message: string, requestId: string, details?: unknown) {
  return { error: { code, message, requestId, ...(details === undefined ? {} : { details }) } };
}

/** A D1 error from a UNIQUE constraint on `what` (e.g. "profiles.username_lower"). */
export const isUniqueError = (e: unknown, what: string) => String(e).includes("UNIQUE") && String(e).includes(what);
