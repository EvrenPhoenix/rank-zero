import { describe, expect, it } from "vitest";
import banned from "../../shared/game-config/banned-terms.json";
import { gameStrings } from "../src/config/game-config";
import appStrings from "../../android/app/src/main/res/values/strings.xml?raw";

/** Keeps borrowed terminology, and diet/weight/punishment language, out of all game wording and the app's UI text (see docs/glossary.md). */
describe("original IP guard", () => {
  const all = [
    ...Object.entries(gameStrings.terms),
    ...Object.entries(gameStrings.system_lines),
    ...Object.entries(gameStrings.exercises),
    ...Object.entries(gameStrings.titles),
    // The app's plain UI text (buttons, settings, errors) reads the same way.
    ...[...appStrings.matchAll(/<string name="([^"]+)"[^>]*>([\s\S]*?)<\/string>/g)].map(
      ([, k, v]) => [`app:${k}`, v ?? ""] as const,
    ),
  ];

  it.each(banned.terms)("game wording never uses %j", (term) => {
    const re = new RegExp(`\\b${term.replace(/[.*+?^${}()|[\]\\]/g, "\\$&")}\\b`, "i");
    const hits = all.filter(([, text]) => re.test(text)).map(([key]) => key);
    expect(hits, `banned term "${term}" found in: ${hits.join(", ")}`).toEqual([]);
  });
});

describe("game wording is complete", () => {
  it("every exercise has a name and three cues; every title a name and description", async () => {
    const { gameConfig } = await import("../src/domain/game");
    const ids = [...Object.values(gameConfig.ladders.tracks).flat(), ...gameConfig.ladders.mobility].map((s) => s.id);
    for (const id of ids)
      for (const k of ["name", "cue_1", "cue_2", "cue_3"])
        expect(gameStrings.exercises[`${id}_${k}`], `${id}_${k}`).toBeTruthy();
    for (const t of gameConfig.titles)
      for (const k of ["name", "desc"]) expect(gameStrings.titles[`${t.id}_${k}`], `${t.id}_${k}`).toBeTruthy();
  });
});
