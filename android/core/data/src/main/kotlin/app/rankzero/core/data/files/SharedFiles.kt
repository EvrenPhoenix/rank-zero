package app.rankzero.core.data.files

import android.content.Context
import java.io.File
import java.io.OutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Files handed to other apps through the share sheet: the data export and share cards, in the cache
 * folder the app's FileProvider serves ("shared", `res/xml/file_paths.xml`). They hold one Challenger's
 * data (the export has their email, check-ins and chat), so they go whenever the phone's data does:
 * signing out, deleting the account, another Challenger signing in. Written off the main thread.
 */
class SharedFiles(private val dir: File) {
    suspend fun write(name: String, content: (OutputStream) -> Unit): File = withContext(Dispatchers.IO) {
        dir.mkdirs()
        File(dir, name).also { file -> file.outputStream().use(content) }
    }

    suspend fun clear() {
        withContext(Dispatchers.IO) { dir.deleteRecursively() }
    }

    companion object {
        fun of(context: Context) = SharedFiles(File(context.applicationContext.cacheDir, "shared"))
    }
}
