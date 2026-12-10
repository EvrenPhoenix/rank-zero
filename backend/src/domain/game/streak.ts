import { gameConfig, type GameConfig } from "./config";
import { addDays, daysBetween } from "./dates";
import { dayType } from "./schedule";
import type { DayRecord, PlayerContext } from "./types";

/** A day keeps the streak if it's a scheduled rest day, a pain/mobility day, or the quest reached the threshold. */
export function dayKept(cfg: GameConfig, ctx: PlayerContext, date: string, rec: DayRecord | undefined): boolean {
  if (daysBetween(ctx.startDate, date) < 0) return false;
  if (rec?.kind === "mobility") return true;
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
