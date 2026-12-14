export type AppBindings = {
  Bindings: Env;
  /** `userId` and `timezone` (the signed-in user's IANA zone, "UTC" if unset) are set by `requireAuth`. */
  Variables: { requestId: string; userId: string; timezone: string };
};
