// Secrets are not in wrangler.jsonc, so `wrangler types` cannot see them.
// Declare them here (all optional: code must handle a missing secret).
declare namespace Cloudflare {
  interface Env {
    /** NVIDIA API key (testing phase). Only the Worker ever sees this. */
    NVIDIA_API_KEY?: string;
  }
}
