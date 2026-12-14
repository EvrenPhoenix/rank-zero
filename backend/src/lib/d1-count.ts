/**
 * D1 answers at most 50 round trips in one request on the free plan and fails the request at the
 * 51st ("Too many API requests by single Worker invocation"). A batch counts once.
 */
export const D1_CALLS_PER_REQUEST = 50;

/**
 * D1 with its round trips counted as D1 counts them for that limit: each first/all/run/raw call is
 * one, and so is a whole batch. A batch gets the statements D1 itself prepared, never the wrappers.
 */
export function countD1(db: D1Database): { db: D1Database; calls: () => number } {
  let n = 0;
  const inner = new WeakMap<object, D1PreparedStatement>();
  const statement = (s: D1PreparedStatement): D1PreparedStatement => {
    const counted = new Proxy(s, {
      get(target, key) {
        const value = Reflect.get(target, key, target) as unknown;
        if (typeof value !== "function") return value;
        if (key === "bind") return (...args: unknown[]) => statement(value.apply(target, args) as D1PreparedStatement);
        if (key === "first" || key === "all" || key === "run" || key === "raw")
          return (...args: unknown[]) => {
            n++;
            return value.apply(target, args) as unknown;
          };
        return value.bind(target) as unknown;
      },
    });
    inner.set(counted, s);
    return counted;
  };
  const counted = new Proxy(db, {
    get(target, key) {
      if (key === "prepare") return (query: string) => statement(target.prepare(query));
      if (key === "batch")
        return (stmts: D1PreparedStatement[]) => {
          n++;
          return target.batch(stmts.map((s) => inner.get(s) ?? s));
        };
      const value = Reflect.get(target, key, target) as unknown;
      return typeof value === "function" ? (value.bind(target) as unknown) : value;
    },
  });
  return { db: counted, calls: () => n };
}
