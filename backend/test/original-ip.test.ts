import { describe, expect, it } from "vitest";
import banned from "../../shared/game-config/banned-terms.json";
import { gameStrings } from "../src/config/game-config";

/** Keeps borrowed terminology out of all game wording (see docs/glossary.md). */
describe("original IP guard", () => {
  const all = [...Object.entries(gameStrings.terms), ...Object.entries(gameStrings.system_lines)];

  it.each(banned.terms)("game wording never uses %j", (term) => {
    const re = new RegExp(`\\b${term.replace(/[.*+?^${}()|[\]\\]/g, "\\$&")}\\b`, "i");
    const hits = all.filter(([, text]) => re.test(text)).map(([key]) => key);
    expect(hits, `banned term "${term}" found in: ${hits.join(", ")}`).toEqual([]);
  });
});
