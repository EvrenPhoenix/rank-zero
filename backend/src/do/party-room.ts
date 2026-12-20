/**
 * PartyRoom (ADR-0014): one Durable Object per party, holding its chat.
 *
 * - Messages live in the object's SQLite for 30 days: every read leaves older ones out and
 *   deletes them, and an alarm at the oldest one's 30th day deletes them in a quiet party too.
 * - Clients send through the Worker's REST route (validated there); the room only
 *   stores, enforces the per-person pace (1 every 2 s, 200 a day) and pushes new
 *   messages to open WebSockets.
 * - WebSockets use the Hibernation API, so an idle party costs nothing.
 * - The Worker attaches who is connecting (and whom they blocked) after checking the
 *   token and membership; the room is never reachable from outside the Worker.
 */
import { DurableObject } from "cloudflare:workers";

export const RETAIN_MS = 30 * 24 * 60 * 60 * 1000;
export const MIN_GAP_MS = 2000;
export const DAILY_MAX = 200;
const DAY_MS = 24 * 60 * 60 * 1000;

export type ChatKind = "text" | "signal";

export type ChatMessage = {
  id: string;
  userId: string;
  kind: ChatKind;
  /** The text, or the signal id ("lets_go"). */
  body: string;
  createdAt: number;
};

export type PostResult = { ok: true; message: ChatMessage } | { ok: false; reason: "too_fast" | "daily_limit" };

interface Attachment {
  userId: string;
  blocked: string[];
  signalsOnly: boolean;
}

export class PartyRoom extends DurableObject<Env> {
  constructor(ctx: DurableObjectState, env: Env) {
    super(ctx, env);
    // Keep-alive pings are answered by the runtime without waking the room.
    ctx.setWebSocketAutoResponse(new WebSocketRequestResponsePair("ping", "pong"));
    void ctx.blockConcurrencyWhile(async () => this.schema());
  }

  private schema() {
    const sql = this.ctx.storage.sql;
    sql.exec(`CREATE TABLE IF NOT EXISTS messages (
      id TEXT PRIMARY KEY,
      client_id TEXT NOT NULL UNIQUE,
      user_id TEXT NOT NULL,
      kind TEXT NOT NULL,
      body TEXT NOT NULL,
      created_at INTEGER NOT NULL
    )`);
    sql.exec("CREATE INDEX IF NOT EXISTS idx_messages_time ON messages(created_at)");
    sql.exec("CREATE INDEX IF NOT EXISTS idx_messages_user ON messages(user_id, created_at)");
  }

  /** Deletes messages past the 30 days (the time index finds them). */
  private prune(now = Date.now()): void {
    this.ctx.storage.sql.exec("DELETE FROM messages WHERE created_at < ?", now - RETAIN_MS);
  }

  /** Wakes the room when its oldest message turns 30 days old, or clears the alarm when none are left. */
  private async scheduleExpiry(): Promise<void> {
    const oldest = this.ctx.storage.sql.exec<{ t: number | null }>("SELECT MIN(created_at) AS t FROM messages").one().t;
    if (oldest === null) await this.ctx.storage.deleteAlarm();
    else await this.ctx.storage.setAlarm(oldest + RETAIN_MS);
  }

  /** A quiet party's messages still go after 30 days, though nobody posts or reads. */
  override async alarm(): Promise<void> {
    this.prune();
    await this.scheduleExpiry();
  }

  /** Stores a message (idempotent by clientId) and pushes it to everyone connected who hasn't blocked the sender. */
  async post(input: { clientId: string; userId: string; kind: ChatKind; body: string }): Promise<PostResult> {
    const sql = this.ctx.storage.sql;
    const now = Date.now();
    this.prune(now);
    const existing = sql
      .exec<{ id: string; user_id: string; kind: ChatKind; body: string; created_at: number }>(
        "SELECT id, user_id, kind, body, created_at FROM messages WHERE client_id = ?",
        input.clientId,
      )
      .toArray()[0];
    if (existing)
      return {
        ok: true,
        message: {
          id: existing.id,
          userId: existing.user_id,
          kind: existing.kind,
          body: existing.body,
          createdAt: existing.created_at,
        },
      };

    const last = sql
      .exec<{ t: number | null; n: number }>(
        "SELECT MAX(created_at) AS t, COUNT(*) AS n FROM messages WHERE user_id = ? AND created_at > ?",
        input.userId,
        now - DAY_MS,
      )
      .one();
    if (last.t !== null && now - last.t < MIN_GAP_MS) return { ok: false, reason: "too_fast" };
    if (last.n >= DAILY_MAX) return { ok: false, reason: "daily_limit" };

    const message: ChatMessage = {
      id: crypto.randomUUID(),
      userId: input.userId,
      kind: input.kind,
      body: input.body,
      createdAt: now,
    };
    sql.exec(
      "INSERT INTO messages (id, client_id, user_id, kind, body, created_at) VALUES (?, ?, ?, ?, ?, ?)",
      message.id,
      input.clientId,
      message.userId,
      message.kind,
      message.body,
      message.createdAt,
    );
    if ((await this.ctx.storage.getAlarm()) === null) await this.scheduleExpiry();

    const frame = JSON.stringify({ type: "message", message });
    for (const ws of this.ctx.getWebSockets()) {
      const a = ws.deserializeAttachment() as Attachment | null;
      if (a?.blocked.includes(message.userId) || (a?.signalsOnly && message.kind !== "signal")) continue;
      try {
        ws.send(frame);
      } catch {
        // A socket closing right now; it will be cleaned up by webSocketClose.
      }
    }
    return { ok: true, message };
  }

  /**
   * Newest first, up to `limit`, older than `before` (ms) when given. Leaves out the
   * viewer's blocked Challengers, and free text when the party is on signals only.
   */
  async list(opts: {
    before?: number | null;
    limit: number;
    exclude?: string[];
    signalsOnly?: boolean;
  }): Promise<ChatMessage[]> {
    this.prune();
    return this.ctx.storage.sql
      .exec<{ id: string; user_id: string; kind: ChatKind; body: string; created_at: number }>(
        `SELECT id, user_id, kind, body, created_at FROM messages
         WHERE created_at < ?
           AND user_id NOT IN (SELECT value FROM json_each(?))
           AND (? = 0 OR kind = 'signal')
         ORDER BY created_at DESC, id DESC LIMIT ?`,
        opts.before ?? Number.MAX_SAFE_INTEGER,
        JSON.stringify(opts.exclude ?? []),
        opts.signalsOnly ? 1 : 0,
        opts.limit,
      )
      .toArray()
      .map((r) => ({ id: r.id, userId: r.user_id, kind: r.kind, body: r.body, createdAt: r.created_at }));
  }

  async get(id: string): Promise<ChatMessage | null> {
    this.prune();
    const r = this.ctx.storage.sql
      .exec<{ id: string; user_id: string; kind: ChatKind; body: string; created_at: number }>(
        "SELECT id, user_id, kind, body, created_at FROM messages WHERE id = ?",
        id,
      )
      .toArray()[0];
    return r ? { id: r.id, userId: r.user_id, kind: r.kind, body: r.body, createdAt: r.created_at } : null;
  }

  /** A Challenger's own messages (data export). */
  async messagesOf(userId: string): Promise<ChatMessage[]> {
    this.prune();
    return this.ctx.storage.sql
      .exec<{ id: string; user_id: string; kind: ChatKind; body: string; created_at: number }>(
        "SELECT id, user_id, kind, body, created_at FROM messages WHERE user_id = ? ORDER BY created_at",
        userId,
      )
      .toArray()
      .map((r) => ({ id: r.id, userId: r.user_id, kind: r.kind, body: r.body, createdAt: r.created_at }));
  }

  /** Account deletion: their messages go, for everyone. */
  async deleteUser(userId: string): Promise<void> {
    this.ctx.storage.sql.exec("DELETE FROM messages WHERE user_id = ?", userId);
    await this.scheduleExpiry();
    await this.kick(userId);
  }

  /** Someone left or was removed: close their sockets so they stop receiving the chat. */
  async kick(userId: string): Promise<void> {
    for (const ws of this.ctx.getWebSockets()) {
      const a = ws.deserializeAttachment() as Attachment | null;
      if (a?.userId === userId) ws.close(4001, "left party");
    }
  }

  /** Block list changed: update open sockets for this Challenger so live delivery follows immediately. */
  async setBlocked(userId: string, blocked: string[]): Promise<void> {
    for (const ws of this.ctx.getWebSockets()) {
      const a = ws.deserializeAttachment() as Attachment | null;
      if (a?.userId === userId) ws.serializeAttachment({ ...a, blocked } satisfies Attachment);
    }
  }

  /** Members changed and with them the chat mode: tell open sockets, and filter by it from now on. */
  async setMode(mode: "text" | "signals"): Promise<void> {
    const frame = JSON.stringify({ type: "mode", mode });
    for (const ws of this.ctx.getWebSockets()) {
      const a = ws.deserializeAttachment() as Attachment | null;
      if (!a) continue;
      ws.serializeAttachment({ ...a, signalsOnly: mode !== "text" } satisfies Attachment);
      try {
        ws.send(frame);
      } catch {
        // closing
      }
    }
  }

  /** The party ended: close everything and erase the room. */
  async destroy(): Promise<void> {
    for (const ws of this.ctx.getWebSockets()) ws.close(4002, "party ended");
    await this.ctx.storage.deleteAlarm();
    await this.ctx.storage.deleteAll();
    this.schema(); // a late request still finds an (empty) room
  }

  /** WebSocket upgrade, forwarded by the Worker with the caller's identity in headers. */
  override async fetch(request: Request): Promise<Response> {
    const userId = request.headers.get("x-rz-user");
    if (request.headers.get("upgrade")?.toLowerCase() !== "websocket" || !userId)
      return new Response("expected websocket", { status: 426 });
    const blocked = (request.headers.get("x-rz-blocked") ?? "").split(",").filter(Boolean);
    const signalsOnly = request.headers.get("x-rz-mode") !== "text";
    const { 0: client, 1: server } = new WebSocketPair();
    this.ctx.acceptWebSocket(server);
    server.serializeAttachment({ userId, blocked, signalsOnly } satisfies Attachment);
    return new Response(null, { status: 101, webSocket: client });
  }

  /** Clients only ping (normally answered by the auto-response); everything they say goes through REST. */
  override async webSocketMessage(ws: WebSocket, data: string | ArrayBuffer): Promise<void> {
    if (data === "ping") ws.send("pong");
  }

  override async webSocketClose(ws: WebSocket, code: number): Promise<void> {
    try {
      ws.close(code === 1005 ? 1000 : code, "closing");
    } catch {
      // already closed
    }
  }
}
