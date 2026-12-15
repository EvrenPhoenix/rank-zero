import { app } from "../src/app";
import { env, newIp } from "./helpers";

/**
 * D1 with every round trip counted (each first/all/run/raw call and each batch), and an optional
 * hook that runs before each batch with the batch's SQL: a test can write there as another request
 * would at that moment, to stage a race.
 */
export function spyD1(db: D1Database, beforeBatch?: (sql: string[]) => Promise<void>) {
  const n = { trips: 0 };
  const sqlOf = new WeakMap<object, string>();
  const statement = (s: D1PreparedStatement, sql: string): D1PreparedStatement => {
    const proxy = new Proxy(s, {
      get(target, key) {
        const value = Reflect.get(target, key, target) as unknown;
        if (typeof value !== "function") return value;
        if (key === "bind")
          return (...args: unknown[]) => statement(value.apply(target, args) as D1PreparedStatement, sql);
        if (key === "first" || key === "all" || key === "run" || key === "raw")
          return (...args: unknown[]) => {
            n.trips++;
            return value.apply(target, args) as unknown;
          };
        return value.bind(target) as unknown;
      },
    });
    sqlOf.set(proxy, sql);
    return proxy;
  };
  const proxy = new Proxy(db, {
    get(target, key) {
      if (key === "prepare") return (query: string) => statement(target.prepare(query), query);
      if (key === "batch")
        return async (stmts: D1PreparedStatement[]) => {
          n.trips++;
          await beforeBatch?.(stmts.map((s) => sqlOf.get(s) ?? ""));
          return target.batch(stmts);
        };
      const value = Reflect.get(target, key, target) as unknown;
      return typeof value === "function" ? (value.bind(target) as unknown) : value;
    },
  });
  return { db: proxy, n };
}

/** A request served with the given D1 in place of the real one. */
export async function requestWith(db: D1Database, path: string, token: string, body?: unknown, method?: string) {
  const res = await app.request(
    path,
    {
      method: method ?? (body === undefined ? "GET" : "POST"),
      headers: { authorization: `Bearer ${token}`, "content-type": "application/json", "cf-connecting-ip": newIp() },
      body: body === undefined ? undefined : JSON.stringify(body),
    },
    { ...env, DB: db },
  );
  return { status: res.status, body: (await res.json()) as Record<string, unknown> };
}
