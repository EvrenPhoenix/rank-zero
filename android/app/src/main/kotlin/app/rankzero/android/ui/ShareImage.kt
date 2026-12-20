package app.rankzero.android.ui

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import androidx.core.content.FileProvider
import app.rankzero.core.data.files.SharedFiles

/**
 * Shares a picture drawn on the phone through the Android share sheet (Instagram, TikTok,
 * WhatsApp...). Nothing is uploaded: the PNG sits in the app cache ([SharedFiles], encoded off the
 * main thread), read through FileProvider.
 */
suspend fun shareImage(context: Context, bitmap: Bitmap, fileName: String) {
    val file = SharedFiles.of(context).write(fileName) { out ->
        val copy = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && bitmap.config == Bitmap.Config.HARDWARE) {
            bitmap.copy(Bitmap.Config.ARGB_8888, false)
        } else {
            null
        }
        try {
            (copy ?: bitmap).compress(Bitmap.CompressFormat.PNG, 100, out)
        } finally {
            copy?.recycle()
        }
    }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    val send = Intent(Intent.ACTION_SEND)
        .setType("image/png")
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        .apply { clipData = ClipData.newRawUri("", uri) }
    runCatching { context.startActivity(Intent.createChooser(send, null)) }
}
