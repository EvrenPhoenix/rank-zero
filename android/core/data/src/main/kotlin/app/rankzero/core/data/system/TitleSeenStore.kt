package app.rankzero.core.data.system

import android.content.Context
import androidx.core.content.edit

/**
 * Tracks which unlocked title IDs have already played their one-shot metallic reflection sheen
 * on the Titles screen, so newly unlocked titles sparkle once without repeating on every visit.
 */
interface TitleSeenPreferences {
    fun seenIds(): Set<String>
    fun markSeen(ids: Collection<String>)
    fun clear()
}

object NoOpTitleSeenPreferences : TitleSeenPreferences {
    override fun seenIds(): Set<String> = emptySet()
    override fun markSeen(ids: Collection<String>) = Unit
    override fun clear() = Unit
}

class SharedPrefsTitleSeenStore(context: Context) : TitleSeenPreferences {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun seenIds(): Set<String> = prefs.getStringSet(KEY_SEEN, emptySet())?.toSet().orEmpty()

    override fun markSeen(ids: Collection<String>) {
        if (ids.isEmpty()) return
        val next = seenIds().toMutableSet().apply { addAll(ids) }
        prefs.edit { putStringSet(KEY_SEEN, next) }
    }

    override fun clear() {
        prefs.edit { clear() }
    }

    private companion object {
        const val PREFS_NAME = "rank_zero_titles_seen"
        const val KEY_SEEN = "seen_unlocked_ids"
    }
}
