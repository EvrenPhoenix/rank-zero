import type { ChatMessage } from "./prompt";

export interface ChatResult {
  text: string;
  tokensIn: number | null;
  tokensOut: number | null;
  latencyMs: number;
}

/** A chat call the tuner can use; injectable so tests never reach a real provider. */
export type ChatFn = (messages: ChatMessage[]) => Promise<ChatResult>;

export class AiCallError extends Error {
  constructor(
    readonly code: "timeout" | "http" | "bad_response" | "network",
    message: string,
  ) {
    super(message);
  }
}

export const AI_TIMEOUT_MS = 20_000;

/**
 * OpenAI-compatible chat completion (NVIDIA API, or Cloudflare AI Gateway in
 * front of it when AI_GATEWAY_URL is set). Low temperature, tiny answer, one
 * retry on timeouts, network errors, 429 and 5xx. Never logs prompt or answer.
 * AI_REASONING_EFFORT (e.g. "none") is sent only when set: reasoning models
 * otherwise spend the whole small answer budget thinking and return nothing.
 */
export function openAiCompatibleChat(
  env: Pick<Env, "AI_BASE_URL" | "AI_MODEL" | "NVIDIA_API_KEY"> & {
    AI_GATEWAY_URL?: string;
    AI_REASONING_EFFORT?: string;
  },
  fetcher: typeof fetch = fetch,
): ChatFn {
  const base = (env.AI_GATEWAY_URL || env.AI_BASE_URL).replace(/\/+$/, "");
  const reasoning = env.AI_REASONING_EFFORT ? { reasoning_effort: env.AI_REASONING_EFFORT } : {};
  return async (messages) => {
    let last: AiCallError | undefined;
    for (let attempt = 0; attempt < 2; attempt++) {
      const started = Date.now();
      let res: Response;
      try {
        res = await fetcher(`${base}/chat/completions`, {
          method: "POST",
          headers: { "Content-Type": "application/json", Authorization: `Bearer ${env.NVIDIA_API_KEY}` },
          body: JSON.stringify({
            model: env.AI_MODEL,
            messages,
            temperature: 0.2,
            max_tokens: 120,
            stream: false,
            ...reasoning,
          }),
          signal: AbortSignal.timeout(AI_TIMEOUT_MS),
        });
      } catch (e) {
        const name = (e as Error).name;
        last = new AiCallError(name === "TimeoutError" || name === "AbortError" ? "timeout" : "network", name);
        continue;
      }
      if (!res.ok) {
        last = new AiCallError("http", `provider returned ${res.status}`);
        if (res.status === 429 || res.status >= 500) continue;
        throw last;
      }
      let body: {
        choices?: { message?: { content?: unknown } }[];
        usage?: { prompt_tokens?: number; completion_tokens?: number };
      };
      try {
        body = await res.json();
      } catch {
        throw new AiCallError("bad_response", "body is not JSON");
      }
      const text = body.choices?.[0]?.message?.content;
      if (typeof text !== "string") throw new AiCallError("bad_response", "no message content");
      return {
        text,
        tokensIn: body.usage?.prompt_tokens ?? null,
        tokensOut: body.usage?.completion_tokens ?? null,
        latencyMs: Date.now() - started,
      };
    }
    throw last ?? new AiCallError("network", "no attempt made");
  };
}
