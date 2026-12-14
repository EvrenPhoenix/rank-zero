package app.rankzero.core.data.system

import androidx.datastore.core.CorruptionException
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.File
import kotlin.io.path.createTempDirectory

class SafeDataStoreTest {
    private val key = stringPreferencesKey("refresh_token_v1")

    /** A preferences file holding bytes that aren't a preferences file (a storage fault). */
    private fun damagedFile(): File = File(createTempDirectory("datastore").toFile(), "session.preferences_pb")
        .apply { writeBytes(byteArrayOf(0x0A, 0x7F, 0x01)) } // a field longer than the file

    private fun <T> withStore(file: File, safe: Boolean, block: suspend (DataStore<Preferences>) -> T): T {
        val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        try {
            val store = PreferenceDataStoreFactory.create(corruptionHandler = if (safe) resetWhenDamaged else null, scope = scope) { file }
            return runBlocking { block(store) }
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `a damaged file fails every read without the handler`() {
        assertThrows(CorruptionException::class.java) { withStore(damagedFile(), safe = false) { it.data.first() } }
    }

    @Test
    fun `a damaged file starts again empty, and works from then on`() {
        val file = damagedFile()
        withStore(file, safe = true) { store ->
            assertThat(store.data.first()[key]).isNull() // signed out, not stuck
            store.edit { it[key] = "sealed-token" }
            assertThat(store.data.first()[key]).isEqualTo("sealed-token")
        }
        // Stored for good: the file was rewritten whole (protobuf keeps the string as it is).
        assertThat(String(file.readBytes(), Charsets.ISO_8859_1)).contains("sealed-token")
    }
}
