package app.rankzero.android.screenshot

import app.rankzero.android.feature.party.ChatItem
import app.rankzero.android.feature.party.ChatMember
import app.rankzero.android.feature.party.ChatUi
import app.rankzero.android.feature.party.SendState
import app.rankzero.core.data.network.AwakeningResultDto
import app.rankzero.core.data.network.MeDto
import app.rankzero.core.data.network.NextRankDto
import app.rankzero.core.data.network.PartyDto
import app.rankzero.core.data.network.PartyMemberDto
import app.rankzero.core.data.network.ProfileDto
import app.rankzero.core.data.network.QuestDto
import app.rankzero.core.data.network.QuestExerciseDto
import app.rankzero.core.data.network.RankBestDto
import app.rankzero.core.data.network.RiftDto
import app.rankzero.core.data.network.RiftHitDto
import app.rankzero.core.data.network.SettingsDto
import app.rankzero.core.data.network.StatsDto
import app.rankzero.core.data.network.StatusDto
import app.rankzero.core.data.network.TitleDto
import app.rankzero.core.data.network.TitleProgressDto
import app.rankzero.core.data.network.TrackProgressDto

/** Sample state for the screenshot tests, built from real ladder and title ids in shared/game-config. */
internal object Samples {
    const val DATE = "2026-12-11"

    private data class Plan(val track: String, val exerciseId: String, val stage: Int, val unit: String, val amounts: List<Int>, val restS: Int)

    private val plan = listOf(
        Plan("push", "knee_pushup", 3, "reps", listOf(8, 8, 7), 75),
        Plan("legs", "box_squat", 1, "reps", listOf(10, 10, 10), 60),
        Plan("core", "crunch", 1, "reps", listOf(12, 12), 45),
        Plan("cardio", "easy_jog", 3, "seconds", listOf(600), 0),
    )
    private val stageCounts = mapOf("push" to 8, "legs" to 7, "core" to 7, "cardio" to 7)

    /** Today's quest with the first [doneSets] sets done; an exercise with every set done is rated and finalized. */
    fun quest(doneSets: Int = 0): QuestDto {
        var left = doneSets
        val exercises = plan.mapIndexed { i, p ->
            val done = p.amounts.map { a -> if (left > 0) { left--; a } else null }
            val finished = done.none { it == null }
            QuestExerciseDto(
                position = i,
                track = p.track,
                exerciseId = p.exerciseId,
                stage = p.stage,
                unit = p.unit,
                perSide = false,
                amounts = p.amounts,
                restS = p.restS,
                done = done,
                rating = if (finished) "okay" else null,
                finalized = finished,
            )
        }
        val total = plan.sumOf { it.amounts.size }
        val completion = (minOf(doneSets, total) * 100) / total
        return QuestDto(
            id = "q1",
            date = DATE,
            kind = "normal",
            dayType = "training",
            messageKey = "quest_normal", // the plan's line, as the server sends it all day
            completion = completion,
            exercises = exercises,
        )
    }

    /** The first exercise (knee push-ups) with [doneSets] sets done; rated and finalized only when [finalized]. */
    fun exercise(doneSets: Int, finalized: Boolean = false): QuestExerciseDto =
        quest(doneSets).exercises[0].copy(finalized = finalized, rating = if (finalized) "okay" else null)

    /** A timed exercise (a 10-minute easy jog) whose one set is done, waiting for its rating. */
    fun timedExercise(): QuestExerciseDto = quest(doneSets = 9).exercises[3].copy(finalized = false, rating = null)

    /** The exercise that comes after [exercise]. */
    fun nextExercise(): QuestExerciseDto = quest().exercises[1]

    fun meWithSettings(aiTuning: Boolean = false, aiPersonal: Boolean = false) = me().copy(
        username = "Kestrel",
        passkeyCount = 2,
        recoveryKeyConfirmed = true,
        aiAvailable = true,
        settings = SettingsDto(
            goals = listOf("strength", "habit"),
            limitations = emptyList(),
            trainingDays = listOf(1, 3, 5),
            reminderTime = "18:00",
            timezone = "Europe/London",
            healthConsent = true,
            aiTuning = aiTuning,
            aiPersonal = aiPersonal,
        ),
    )

    /** The Awakening result for a beginner: wall push-ups, chair squats, crunches, easy walks. */
    fun awakeningResult() = AwakeningResultDto(
        tracks = listOf(
            TrackProgressDto("push", 0, "wall_pushup", listOf(6, 6), 8),
            TrackProgressDto("legs", 1, "box_squat", listOf(8, 8), 7),
            TrackProgressDto("core", 1, "crunch", listOf(8, 8), 7),
            TrackProgressDto("cardio", 0, "easy_walk", listOf(420), 7),
        ),
        stats = StatsDto(strength = 6, endurance = 5, agility = 4, vitality = 6),
        rank = "F",
        startDate = DATE,
    )

    fun restDay() = QuestDto(
        id = "q2",
        date = DATE,
        kind = "normal",
        dayType = "rest",
        messageKey = "quest_rest",
        completion = 0,
        exercises = emptyList(),
    )

    /**
     * Rank D, working toward C with bad knees and past full push-ups: the push-up milestone is
     * counted on diamond push-ups, and the easy jog became the brisk walk their ladder stops at.
     */
    fun meAtRankD() = me().let { m ->
        m.copy(
            status = m.status!!.copy(
                level = 7,
                rank = "D",
                nextRank = NextRankDto(
                    rank = "C",
                    minLevel = 10,
                    minBestStreak = 0,
                    bests = listOf(
                        RankBestDto("push", minStage = 5, minAmount = 10, met = false, stage = 6, amount = 9),
                        RankBestDto("cardio", minStage = 3, minAmount = 1200, met = true, stage = 1, amount = 1500),
                    ),
                ),
            ),
        )
    }

    /** The Challenger after 9 quests (Lv. 4, Rank E); with no quests done, a true first day (Lv. 1, Rank F). */
    fun me(questsCompleted: Int = 9) = if (questsCompleted == 0) firstDay() else MeDto(
        userId = "u1",
        profile = ProfileDto(username = "Kestrel", avatarId = "a01", visibility = "friends", equippedTitleId = "first_step"),
        awakened = true,
        today = DATE,
        status = StatusDto(
            level = 4,
            xp = 1240,
            xpIntoLevel = 140,
            xpForNextLevel = 400,
            rank = "E",
            stats = StatsDto(strength = 14, endurance = 11, agility = 8, vitality = 12),
            streak = 4,
            bestStreak = 6,
            restDaysLeftThisWeek = 2,
            dungeonsCleared = 0,
            questsCompleted = questsCompleted,
            tracks = plan.map { TrackProgressDto(it.track, it.stage, it.exerciseId, it.amounts, stageCounts.getValue(it.track)) },
            nextRank = NextRankDto(
                rank = "D",
                minLevel = 6,
                minBestStreak = 7,
                bests = listOf(
                    RankBestDto("push", minStage = 3, minAmount = 8, met = true),
                    RankBestDto("legs", minStage = 2, minAmount = 10, met = false),
                ),
            ),
        ),
    )

    private fun firstDay() = MeDto(
        userId = "u1",
        profile = ProfileDto(username = "Kestrel", avatarId = "a01", visibility = "friends", equippedTitleId = null),
        awakened = true,
        today = DATE,
        status = StatusDto(
            level = 1,
            xp = 0,
            xpIntoLevel = 0,
            xpForNextLevel = 100,
            rank = "F",
            stats = StatsDto(strength = 6, endurance = 5, agility = 4, vitality = 6),
            streak = 0,
            bestStreak = 0,
            restDaysLeftThisWeek = 2,
            dungeonsCleared = 0,
            questsCompleted = 0,
            tracks = plan.map { TrackProgressDto(it.track, it.stage, it.exerciseId, it.amounts, stageCounts.getValue(it.track)) },
            nextRank = NextRankDto(rank = "E", minLevel = 2, minBestStreak = 0, bests = emptyList()),
        ),
    )

    private val allTitles = listOf(
        TitleDto("first_step", "first", "common", false, TitleProgressDto(0, 1)),
        TitleDto("spark_3", "streak", "common", false, TitleProgressDto(2, 3)),
        TitleDto("ten_quests", "first", "common", false, TitleProgressDto(4, 10)),
        TitleDto("week_warden", "streak", "rare", false, TitleProgressDto(4, 7)),
        TitleDto("wall_breaker", "first", "common", false, TitleProgressDto(0, 1)),
        TitleDto("iron_habit", "streak", "epic", false, TitleProgressDto(4, 30)),
        TitleDto("unbroken", "streak", "legendary", false, TitleProgressDto(4, 100)),
        TitleDto("dawn_patrol", "fun", "common", false),
    )

    /** The first [unlocked] titles are owned (no progress then, as the server sends). */
    fun titles(unlocked: Int) = allTitles.mapIndexed { i, t -> if (i < unlocked) t.copy(unlocked = true, progress = null) else t }

    const val MY_ID = "u-kestrel"

    /** A party of three mid-week: one done today, one still to go, one on a rest day. */
    fun party(cleared: Boolean = false) = PartyDto(
        id = "p1",
        inviteCode = "K7MQ2RXA",
        inviteExpiresAt = "2026-12-18T16:00:00Z",
        members = listOf(
            PartyMemberDto(MY_ID, "Kestrel", "a01", "leader", "E", 4, 3, "first_step", "done"),
            PartyMemberDto("u-wren", "Wren", "a03", "member", "D", 9, 12, "week_warden", "open"),
            PartyMemberDto("u-sable", "Sable", "a05", "member", "E", 2, 0, null, "rest"),
        ),
        rift = RiftDto(
            weekStart = "2026-12-07",
            hp = 840,
            damage = if (cleared) 840 else 375,
            clearedAt = if (cleared) "2026-12-11T18:20:00Z" else null,
            hits = listOf(RiftHitDto(MY_ID, 200), RiftHitDto("u-wren", 100), RiftHitDto("u-sable", 75)),
        ),
    )

    /** An evening in party chat (times in UTC); text only when [mode] is "text". */
    fun chat(mode: String): ChatUi {
        val t = java.time.Instant.parse("2026-12-10T18:02:00Z").toEpochMilli()
        val min = 60_000L
        val all = listOf(
            ChatItem("m1", "u-wren", "text", "Leg day done. Who's next?", t),
            ChatItem("m2", "u-sable", "signal", "rest_day", t + 3 * min),
            ChatItem("m3", MY_ID, "signal", "you_got_this", t + 4 * min),
            ChatItem("m4", "u-wren", "text", "The Rift is under half. Two more days like this and it's sealed.", t + 24 * 3600_000L + 7 * min),
            ChatItem("m5", MY_ID, "text", "On it after work.", t + 24 * 3600_000L + 9 * min),
            ChatItem("c6", MY_ID, "signal", "lets_go", t + 24 * 3600_000L + 10 * min, SendState.SENDING),
        )
        return ChatUi(
            loading = false,
            mode = mode,
            items = if (mode == "text") all else all.filter { it.kind == "signal" },
            members = mapOf(
                MY_ID to ChatMember("Kestrel", "a01"),
                "u-wren" to ChatMember("Wren", "a03"),
                "u-sable" to ChatMember("Sable", "a05"),
            ),
            myUserId = MY_ID,
            live = true,
        )
    }
}
