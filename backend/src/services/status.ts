import { bundledProgression } from "../config/game-config";
import { levelForTotalXp } from "../domain/leveling";
import { gameConfig as cfg, milestoneMet, milestoneNow, RANKS, restDays } from "../domain/game";
import { restDaysLeftThisWeek } from "./game";
import { bestsRead, historyRead, readTogether, settingsRead, statsRead, streakThrough, tracksRead } from "./player";

/** The Status window, computed fresh (streak is recomputed so a missed yesterday shows today). */
export async function buildStatus(db: D1Database, userId: string, today: string) {
  // None of these reads needs another's answer: one round trip.
  const [stats, settings, tracks, history, todayRow, bests] = await readTogether(db, [
    statsRead(db, userId),
    settingsRead(db, userId),
    tracksRead(db, userId),
    historyRead(db, userId, today),
    {
      stmt: db
        .prepare("SELECT kind, completion FROM daily_quests WHERE user_id = ? AND local_date = ?")
        .bind(userId, today),
      parse: (rows) => rows[0] as { kind: "normal"; completion: number } | undefined,
    },
    bestsRead(db, userId),
  ]);
  if (!stats || !settings?.startDate) return null;
  if (todayRow) history.push({ date: today, kind: todayRow.kind, completion: todayRow.completion, volume: {} });
  const ctx = { trainingDays: settings.trainingDays, limitations: settings.limitations, startDate: settings.startDate };
  const streak = await streakThrough(db, userId, ctx, history, today);
  const lp = levelForTotalXp(stats.xp, bundledProgression.levelCurve);
  const next = cfg.ranks.find((r) => RANKS.indexOf(r.rank) === RANKS.indexOf(stats.rank) + 1);
  return {
    level: lp.level,
    xp: stats.xp,
    xpIntoLevel: lp.xpIntoLevel,
    xpForNextLevel: lp.xpForNextLevel,
    rank: stats.rank,
    stats: { strength: stats.strength, endurance: stats.endurance, agility: stats.agility, vitality: stats.vitality },
    streak,
    bestStreak: Math.max(stats.bestStreak, streak),
    restDaysLeftThisWeek: restDaysLeftThisWeek(settings.trainingDays, today),
    dungeonsCleared: stats.dungeonsCleared,
    questsCompleted: stats.questsCompleted,
    tracks: tracks.map((t) => ({
      track: t.track,
      stage: t.stage,
      exerciseId: cfg.ladders.tracks[t.track][t.stage]!.id,
      amounts: t.amounts,
      stageCount: cfg.ladders.tracks[t.track].length,
      hits: t.hits,
      hardStreak: t.hardStreak,
    })),
    nextRank: next
      ? {
          rank: next.rank,
          minLevel: next.minLevel,
          minBestStreak: next.minBestStreak,
          bests: next.bests.map((b) => ({
            ...b,
            met: milestoneMet(bests, b, settings.limitations),
            ...milestoneNow(b, {
              stage: tracks.find((t) => t.track === b.track)?.stage ?? 0,
              bests,
              limitations: settings.limitations,
            }),
          })),
        }
      : null,
  };
}

export { restDays };
