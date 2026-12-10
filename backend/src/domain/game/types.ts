import type { Limitation, Rating, Track, Unit } from "./config";
import type { DayType } from "./schedule";

/** Where a Challenger stands on one track. `amounts` = next prescription, one entry per set. */
export interface TrackState {
  track: Track;
  stage: number;
  amounts: number[];
  /** Consecutive sessions that hit the stage target (rated easy/okay). */
  hits: number;
  /** Consecutive sessions rated hard. */
  hardStreak: number;
}

export type QuestKind = "normal" | "light" | "rest" | "recovery" | "slipping" | "mobility";

/** One finished (or missed) day, as the engine needs it. */
export interface DayRecord {
  date: string;
  kind: QuestKind;
  /** 0..100: average of per-exercise completion. */
  completion: number;
  /** Weighted volume done per track (amount x (4 + stage) quarter units). */
  volume: Partial<Record<Track, number>>;
}

export interface QuestExercise {
  track: Track | "mobility";
  exerciseId: string;
  stage: number;
  unit: Unit;
  perSide: boolean;
  amounts: number[];
  restS: number;
  /** Eased by the AI (ADR-0013); never set by the rule engine. Never changes progression. */
  adapted?: boolean;
}

export interface Quest {
  date: string;
  kind: QuestKind;
  dayType: DayType;
  messageKey: string;
  exercises: QuestExercise[];
}

export interface PlayerContext {
  trainingDays: number[];
  limitations: Limitation[];
  /** Local date of the Awakening; nothing before it counts as missed. */
  startDate: string;
}

export type { Limitation, Rating, Track };
