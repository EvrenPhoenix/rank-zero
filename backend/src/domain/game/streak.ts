import { gameConfig, type GameConfig } from "./config";
import { addDays, daysBetween } from "./dates";
import { dayType } from "./schedule";
import type { DayRecord, PlayerContext } from "./types";

/**
 * A day keeps the streak if it's a rest day (scheduled, or its rest quest), a pain/mobility day, or
 * the quest reached the threshold. A rest quest has no exercises, so its completion stays 0: it is
 * stored whenever the app asks for that day, and must keep the streak like a rest day without one.
 */
export function dayKept(cfg: GameConfig, ctx: PlayerContext, date: string, rec: DayRecord | undefined): boolean {
  if (daysBetween(ctx.startDate, date) < 0) return false;
  if (rec?.kind === "mobility" || rec?.kind === "rest") return true;
  if (rec && rec.completion >= cfg.streakMinPercent) return true;
  return !rec && dayType(cfg, date, ctx.trainingDays) === "rest";
}

/** Current streak in calendar days, ending today if today is kept, else yesterday. */
export function currentStreak(
  ctx: PlayerContext,
  history: DayRecord[],
  today: string,
  cfg: GameConfig = gameConfig,
): number {
  const records = new Map(history.map((h) => [h.date, h]));
  let d = dayKept(cfg, ctx, today, records.get(today)) ? today : addDays(today, -1);
  let n = 0;
  for (let i = 0; i < 2000 && dayKept(cfg, ctx, d, records.get(d)); i++) {
    n++;
    d = addDays(d, -1);
  }
  return n;
}
