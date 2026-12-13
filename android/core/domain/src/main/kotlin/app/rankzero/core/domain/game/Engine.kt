package app.rankzero.core.domain.game

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * Kotlin mirror of backend/src/domain/game (TypeScript is authoritative).
 * Used for instant feedback and for offline days. Held equal to the backend by
 * shared/test-vectors/game. Keep the two in lock-step: change both + regenerate vectors.
 */
class GameEngine(private val cfg: GameConfig) {

    // ------------------------------------------------------------ dates & schedule
    private fun date(s: String) = LocalDate.parse(s)
    private fun addDays(d: String, n: Int) = date(d).plusDays(n.toLong()).toString()
    private fun daysBetween(a: String, b: String) = ChronoUnit.DAYS.between(date(a), date(b)).toInt()

    fun restDays(trainingDays: List<Int>): List<Int> {
        val training = trainingDays.toSet()
        val off = (1..7).filter { it !in training }
        val afterTraining = off.filter { (if (it == 1) 7 else it - 1) in training }
        val others = off.filter { it !in afterTraining }
        val s = cfg.rules.schedule
        val wanted = maxOf(s.minRestDays, minOf(s.maxRestDays, off.size))
        return (afterTraining + others).take(wanted).sorted()
    }

    fun dayType(day: String, trainingDays: List<Int>): DayType {
        val wd = date(day).dayOfWeek.value
        return when {
            wd in trainingDays -> DayType.TRAINING
            wd in restDays(trainingDays) -> DayType.REST
            else -> DayType.LIGHT
        }
    }

    // ------------------------------------------------------------ progression
    fun applySession(state: TrackState, r: SessionResult, limitations: List<Limitation>): SessionOutcome {
        if (r.kind != QuestKind.NORMAL || r.adapted || r.exerciseStage != state.stage || r.prescribed.isEmpty()) return SessionOutcome(state, false)
        val p = cfg.rules.progression
        val def = cfg.stage(state.track, state.stage)
        val completedAll = r.done.size >= r.prescribed.size && r.prescribed.indices.all { (r.done.getOrNull(it) ?: 0) >= r.prescribed[it] }
        fun keep(amounts: List<Int>, hits: Int, hard: Int) = SessionOutcome(state.copy(amounts = amounts, hits = hits, hardStreak = hard), false)

        if (!completedAll) {
            val doneCapped = r.done.mapIndexed { i, d -> minOf(d, r.prescribed.getOrElse(i) { 0 }) }.sum()
            val pct = Math.floorDiv(100 * doneCapped, r.prescribed.sum())
            val hard = if (r.rating == Rating.HARD) state.hardStreak + 1 else 0
            return keep(if (pct < p.lowCompletionPercent) Doses.minusStep(r.prescribed, def) else r.prescribed, 0, hard)
        }
        if (r.rating == Rating.HARD) {
            val hard = state.hardStreak + 1
            if (hard >= p.hardStreakToDeload) return keep(Doses.scaleDown(r.prescribed, def, p.deloadPercent), 0, 0)
            return keep(r.prescribed, 0, hard)
        }
        if (Doses.atTarget(r.prescribed, def)) {
            val hits = state.hits + 1
            val next = cfg.stages(state.track).getOrNull(state.stage + 1)
            if (hits >= p.hitsToAdvance && next != null && next.isAllowed(limitations)) {
                return SessionOutcome(TrackState(state.track, next.stage, Doses.start(next), 0, 0), true)
            }
            return keep(r.prescribed, hits, 0)
        }
        return keep(Doses.increase(r.prescribed, def), 0, 0)
    }

    // ------------------------------------------------------------ quest generation
    fun missedStreak(input: GenerateInput): Int {
        val records = input.history.associateBy { it.date }
        var missed = 0
        for (i in 1..60) {
            val d = addDays(input.date, -i)
            if (daysBetween(input.startDate, d) < 0) break
            if (input.asOf != null && daysBetween(input.asOf, d) >= 0) continue // still in progress
            val rec = records[d]
            if (rec != null && (rec.completion >= cfg.rules.missedDays.missedBelowPercent || rec.kind == QuestKind.MOBILITY)) break
            if (dayType(d, input.trainingDays) == DayType.TRAINING) missed++
        }
        return missed
    }

    private fun exercise(track: String, def: StageDef, amounts: List<Int>) =
        QuestExercise(track, def.id, def.stage, def.unit, def.perSide, amounts, def.restS)

    private fun windowVolume(input: GenerateInput, track: Track, from: Int, to: Int): Int =
        input.history.filter { daysBetween(input.date, it.date) in from..to }.sumOf { it.volume[track.key] ?: 0 }

    private fun applyWeeklyCap(input: GenerateInput, track: Track, def: StageDef, amounts: List<Int>): List<Int> {
        val p = cfg.rules.progression
        val prev = windowVolume(input, track, -13, -7)
        if (prev <= 0) return amounts
        val allowed = Math.floorDiv(prev * p.weeklyVolumeCapPercent, 100) - windowVolume(input, track, -6, -1)
        if (Doses.weightedVolume(amounts, def.stage, p.stageWeightQuarters) <= allowed) return amounts
        val rawAllowed = maxOf(0, allowed) / (p.stageWeightQuarters + def.stage)
        val total = minOf(amounts.sum(), maxOf(rawAllowed, Doses.startTotal(def)))
        return Doses.distribute(total, amounts.size)
    }

    fun generateQuest(input: GenerateInput): Quest {
        val type = dayType(input.date, input.trainingDays)
        fun quest(kind: QuestKind, key: String, ex: List<QuestExercise>) = Quest(input.date, kind, type, key, ex)

        if (input.painToday) {
            val def = cfg.mobility("gentle_mobility")
            return quest(QuestKind.MOBILITY, if (input.painDaysLast7 >= 3) "quest_pain_persistent" else "quest_pain", listOf(exercise("mobility", def, Doses.start(def))))
        }
        val missed = missedStreak(input)
        fun stateOf(t: Track) = input.tracks.first { it.track == t }

        if (missed >= cfg.rules.missedDays.slippingAfterMissed) {
            val def = cfg.stage(Track.LEGS, cfg.highestAllowedStage(Track.LEGS, stateOf(Track.LEGS).stage, input.limitations))
            return quest(QuestKind.SLIPPING, "slipping_short_quest", listOf(exercise("legs", def, listOf(def.start.amount))))
        }
        if (type == DayType.REST) return quest(QuestKind.REST, "quest_rest", emptyList())
        if (type == DayType.LIGHT) {
            val def = cfg.mobility("mobility_flow")
            return quest(QuestKind.LIGHT, "quest_light", listOf(exercise("mobility", def, Doses.start(def))))
        }

        val recovery = missed == 1
        val m = cfg.rules.missedDays
        val sinceStart = daysBetween(input.startDate, input.date)
        val lastTraining = input.history
            .filter { (it.kind == QuestKind.NORMAL || it.kind == QuestKind.RECOVERY) && it.completion >= m.missedBelowPercent }
            .map { daysBetween(it.date, input.date) }
            .filter { it > 0 }
        val longBreak = sinceStart >= m.resetDoseAfterMissed && (lastTraining.isEmpty() || lastTraining.min() > m.resetDoseAfterMissed)

        val exercises = Track.ALL.map { track ->
            val st = stateOf(track)
            val stage = cfg.highestAllowedStage(track, st.stage, input.limitations)
            val def = cfg.stage(track, stage)
            var amounts = when {
                stage != st.stage -> Doses.target(def)
                longBreak -> Doses.start(def)
                else -> st.amounts
            }
            amounts = if (recovery) amounts.map { maxOf(1, Math.floorDiv(it * m.recoveryVolumePercent, 100)) }
            else applyWeeklyCap(input, track, def, amounts)
            exercise(track.key, def, amounts)
        }
        return quest(if (recovery) QuestKind.RECOVERY else QuestKind.NORMAL, if (recovery) "quest_recovery" else "quest_normal", exercises)
    }

    // ------------------------------------------------------------ streak
    /** A rest quest has no exercises (completion 0) but keeps the streak like a rest day without one. */
    fun dayKept(ctx: PlayerContext, day: String, rec: DayRecord?): Boolean {
        if (daysBetween(ctx.startDate, day) < 0) return false
        if (rec?.kind == QuestKind.MOBILITY || rec?.kind == QuestKind.REST) return true
        if (rec != null && rec.completion >= cfg.streakMinPercent) return true
        return rec == null && dayType(day, ctx.trainingDays) == DayType.REST
    }

    fun currentStreak(ctx: PlayerContext, history: List<DayRecord>, today: String): Int {
        val records = history.associateBy { it.date }
        var d = if (dayKept(ctx, today, records[today])) today else addDays(today, -1)
        var n = 0
        while (n < 2000 && dayKept(ctx, d, records[d])) {
            n++
            d = addDays(d, -1)
        }
        return n
    }

    // ------------------------------------------------------------ XP
    fun streakMultiplierPercent(streak: Int): Int {
        val x = cfg.rules.xp
        return 100 + minOf(maxOf(0, streak), x.streakBonusMaxDays) * x.streakBonusPercentPerDay
    }

    fun exerciseXp(stage: Int, completionPercent: Int, streak: Int): Int {
        val x = cfg.rules.xp
        val raw = Math.floorDiv((x.exerciseBase + x.exercisePerStage * stage) * completionPercent, 100)
        return Math.floorDiv(raw * streakMultiplierPercent(streak), 100)
    }

    fun questBonusXp(kind: QuestKind, completionPercent: Int, streak: Int): Int {
        if (kind == QuestKind.REST || completionPercent < 100) return 0
        val bonus = if (kind == QuestKind.NORMAL) cfg.rules.xp.questBonusNormal else cfg.rules.xp.questBonusOther
        return Math.floorDiv(bonus * streakMultiplierPercent(streak), 100)
    }

    /** 0..100 share of a prescription done (each set capped at its prescription). */
    fun exerciseCompletion(prescribed: List<Int>, done: List<Int>): Int {
        val total = prescribed.sum()
        if (total == 0) return 100
        return Math.floorDiv(100 * prescribed.mapIndexed { i, a -> minOf(a, done.getOrElse(i) { 0 }) }.sum(), total)
    }

    fun questCompletion(exercises: List<QuestExercise>, done: List<List<Int>>): Int {
        if (exercises.isEmpty()) return 100
        return exercises.mapIndexed { i, e -> exerciseCompletion(e.amounts, done.getOrElse(i) { emptyList() }) }.sum() / exercises.size
    }
}

/** Dose helpers (mirror of backend/src/domain/game/dose.ts). */
object Doses {
    fun distribute(total: Int, sets: Int): List<Int> {
        val n = maxOf(1, minOf(sets, total))
        val base = total / n
        val rem = total - base * n
        return List(n) { base + if (it < rem) 1 else 0 }
    }
    fun start(def: StageDef) = List(def.start.sets) { def.start.amount }
    fun target(def: StageDef) = List(def.target.sets) { def.target.amount }
    fun startTotal(def: StageDef) = def.start.sets * def.start.amount
    fun atTarget(amounts: List<Int>, def: StageDef) = amounts.size >= def.target.sets && amounts.all { it >= def.target.amount }

    fun increase(amounts: List<Int>, def: StageDef): List<Int> {
        if (atTarget(amounts, def)) return amounts
        if (amounts.all { it >= def.target.amount }) return distribute(amounts.sum() + def.step, amounts.size + 1)
        val next = amounts.toMutableList()
        var i = 0
        for (j in 1 until next.size) if (next[j] < next[i]) i = j
        next[i] = minOf(def.target.amount, next[i] + def.step)
        return next
    }

    fun scaleDown(amounts: List<Int>, def: StageDef, percent: Int): List<Int> {
        val total = maxOf(startTotal(def), Math.floorDiv(amounts.sum() * percent, 100))
        return if (total >= amounts.sum()) amounts else distribute(total, amounts.size)
    }

    fun minusStep(amounts: List<Int>, def: StageDef): List<Int> {
        val total = maxOf(startTotal(def), amounts.sum() - def.step)
        return if (total >= amounts.sum()) amounts else distribute(total, amounts.size)
    }

    fun weightedVolume(amounts: List<Int>, stage: Int, weightQuarters: Int) = amounts.sum() * (weightQuarters + stage)
}
