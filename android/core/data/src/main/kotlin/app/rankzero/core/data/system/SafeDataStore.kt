package app.rankzero.core.data.system

import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStore

/**
 * A damaged preferences file (a storage fault, a write cut off by a full disk) starts again empty
 * instead of failing every read for good: without this, reading the session at launch would throw
 * each time and the app could never open again until its data was cleared. Empty means signed out
 * (the session) or "ask again today" (the daily prompt).
 */
internal val resetWhenDamaged = ReplaceFileCorruptionHandler<Preferences> { emptyPreferences() }

/** [preferencesDataStore] that starts empty when its file is damaged ([resetWhenDamaged]). */
internal fun safePreferencesDataStore(name: String) = preferencesDataStore(name, corruptionHandler = resetWhenDamaged)
