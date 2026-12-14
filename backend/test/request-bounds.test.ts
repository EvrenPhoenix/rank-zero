import { describe, expect, it } from "vitest";
import { createApp } from "../src/app";

type Schema = {
  $ref?: string;
  type?: string | string[];
  enum?: unknown[];
  const?: unknown;
  pattern?: string;
  maxLength?: number;
  maxItems?: number;
  items?: Schema;
  properties?: Record<string, Schema>;
  anyOf?: Schema[];
  oneOf?: Schema[];
  allOf?: Schema[];
};

/**
 * Every string and list a client can send has a limit, so a request can't make
 * the Worker hash, parse or store more than it needs (fixed values, enums and
 * patterns count as limited).
 */
describe("request bodies", () => {
  it("bound every string and list", () => {
    const doc = createApp().getOpenAPI31Document({ openapi: "3.1.0", info: { title: "t", version: "0" } });
    const comps = (doc.components?.schemas ?? {}) as Record<string, Schema>;
    const unbounded: string[] = [];
    const walk = (s: Schema | undefined, where: string): void => {
      if (!s) return;
      if (s.$ref) return walk(comps[s.$ref.split("/").pop()!], where);
      for (const k of ["anyOf", "oneOf", "allOf"] as const) (s[k] ?? []).forEach((x) => walk(x, where));
      const types = Array.isArray(s.type) ? s.type : [s.type];
      if (types.includes("string") && s.maxLength === undefined && !s.enum && s.const === undefined && !s.pattern)
        unbounded.push(`${where} (text)`);
      if (types.includes("array")) {
        if (s.maxItems === undefined) unbounded.push(`${where} (list)`);
        walk(s.items, `${where}[]`);
      }
      for (const [k, v] of Object.entries(s.properties ?? {})) walk(v, `${where}.${k}`);
    };
    let bodies = 0;
    for (const [path, ops] of Object.entries(doc.paths ?? {}))
      for (const [method, op] of Object.entries(ops as Record<string, { requestBody?: unknown }>)) {
        const body = (op.requestBody as { content?: Record<string, { schema?: Schema }> } | undefined)?.content?.[
          "application/json"
        ]?.schema;
        if (body) {
          bodies++;
          walk(body, `${method.toUpperCase()} ${path}`);
        }
      }
    expect(bodies).toBeGreaterThan(10);
    expect(unbounded).toEqual([]);
  });
});
