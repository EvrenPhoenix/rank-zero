import { describe, expect, it } from "vitest";
import wranglerRaw from "../wrangler.jsonc?raw";
import * as entry from "../src/index";
import { CRON_DAILY_CLEANUP, CRON_HOURLY_AI } from "../src/jobs/crons";

describe("Worker entry", () => {
  it("exports only handlers and the chat room (wrangler dev refuses anything else)", () => {
    expect(Object.keys(entry).sort()).toEqual(["PartyRoom", "default"]);
  });

  it("every env schedules exactly the crons the scheduled handler knows", () => {
    const json = wranglerRaw
      .split("\n")
      .filter((l) => !l.trim().startsWith("//"))
      .join("\n")
      .replace(/,(\s*[}\]])/g, "$1");
    const config = JSON.parse(json) as { env: Record<string, { triggers?: { crons: string[] } }> };
    for (const name of ["staging", "production"])
      expect([...(config.env[name]!.triggers?.crons ?? [])].sort(), name).toEqual(
        [CRON_DAILY_CLEANUP, CRON_HOURLY_AI].sort(),
      );
  });
});
