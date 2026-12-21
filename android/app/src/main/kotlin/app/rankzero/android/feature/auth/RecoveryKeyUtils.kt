package app.rankzero.android.feature.auth

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PersistableBundle
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.EncodeHintType
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import kotlin.random.Random

/**
 * Utilities for Rank Zero's 32-character cryptographically secure recovery key:
 *  - Exact 32 characters from unambiguous alphabet (no O, 0, I, 1, or symbols)
 *  - Displayed in eight groups of four separated by hyphens
 *  - Automatic normalisation of case, spaces, and hyphens on recovery
 *  - Sensitive clipboard protection + 60-second auto-clear
 *  - Offline local QR generation and image decoding via ZXing (never sent to any server)
 */
object RecoveryKeyUtils {
    const val LENGTH = 32
    const val GROUP_SIZE = 4
    const val GROUP_COUNT = 8
    const val ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    private val ALPHABET_SET = ALPHABET.toSet()
    private const val CLIPBOARD_CLEAR_DELAY_MS = 60_000L

    private val clearHandler = Handler(Looper.getMainLooper())
    private var pendingClear: Runnable? = null

    fun normalise(raw: String): String =
        raw.uppercase().replace(Regex("[\\s-]+"), "")

    fun isValid(raw: String): Boolean {
        val clean = normalise(raw)
        if (clean.length != LENGTH) return false
        return clean.all { it in ALPHABET_SET }
    }

    fun format(raw: String): String {
        val clean = normalise(raw)
        return clean.chunked(GROUP_SIZE).joinToString("-")
    }

    fun groups(raw: String): List<String> =
        normalise(raw).chunked(GROUP_SIZE)

    /** Picks two distinct group indices (0..7) for a lightweight save-confirmation check. */
    fun pickVerificationGroups(random: Random = Random.Default): Pair<Int, Int> {
        val first = random.nextInt(GROUP_COUNT)
        var second = random.nextInt(GROUP_COUNT - 1)
        if (second >= first) second++
        return if (first < second) first to second else second to first
    }

    /** Formats a clean plain-text export file for user-chosen SAF storage. */
    fun exportText(formattedKey: String, username: String? = null): String = buildString {
        appendLine("Rank Zero Recovery Key")
        if (!username.isNullOrBlank()) appendLine("Username: $username")
        appendLine()
        appendLine(format(formattedKey))
        appendLine()
        appendLine("Keep this file private and somewhere safe. Anyone with this key can recover your account.")
        appendLine("Each recovery key can only be used once. A new key is issued after recovery.")
    }

    /** Extracts a 32-character recovery key from pasted text or an imported backup file. */
    fun extractKey(content: String): String? {
        val hyphenPattern = Regex("\\b[A-HJ-NP-Za-hj-np-z2-9]{4}(?:-[A-HJ-NP-Za-hj-np-z2-9]{4}){7}\\b")
        val spacedPattern = Regex("\\b[A-HJ-NP-Za-hj-np-z2-9]{4}(?:[ \\t]+[A-HJ-NP-Za-hj-np-z2-9]{4}){7}\\b")
        val barePattern = Regex("\\b[A-HJ-NP-Za-hj-np-z2-9]{32}\\b")
        for (line in content.lineSequence()) {
            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue
            hyphenPattern.find(trimmed)?.value?.let { match ->
                if (isValid(match)) return format(match)
            }
            spacedPattern.find(trimmed)?.value?.let { match ->
                if (isValid(match)) return format(match)
            }
            barePattern.find(trimmed)?.value?.let { match ->
                if (isValid(match)) return format(match)
            }
            val direct = normalise(trimmed)
            if (isValid(direct)) return format(direct)
        }
        return null
    }

    /** Copies the recovery key marked sensitive (Android 13+) and clears the clipboard after 60 s. */
    fun copySensitive(context: Context, rawKey: String) {
        val formatted = format(rawKey)
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        val clip = ClipData.newPlainText("Rank Zero recovery key", formatted).apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                description.extras = PersistableBundle().apply {
                    putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
                }
            }
        }
        clipboard.setPrimaryClip(clip)
        pendingClear?.let(clearHandler::removeCallbacks)
        val clearTask = Runnable {
            runCatching {
                val current = clipboard.primaryClip?.getItemAt(0)?.text?.toString()
                if (current == formatted) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        clipboard.clearPrimaryClip()
                    } else {
                        clipboard.setPrimaryClip(ClipData.newPlainText("", ""))
                    }
                }
            }
        }
        pendingClear = clearTask
        clearHandler.postDelayed(clearTask, CLIPBOARD_CLEAR_DELAY_MS)
    }

    /** Generates a crisp offline QR code bitmap for the recovery key (zero network calls). */
    fun generateQrBitmap(rawKey: String, sizePx: Int = 640): Bitmap {
        val formatted = format(rawKey)
        val hints = mapOf(
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
            EncodeHintType.MARGIN to 2,
        )
        val matrix = QRCodeWriter().encode(formatted, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
        val pixels = IntArray(sizePx * sizePx) { idx ->
            val x = idx % sizePx
            val y = idx / sizePx
            if (matrix.get(x, y)) Color.BLACK else Color.WHITE
        }
        return Bitmap.createBitmap(pixels, sizePx, sizePx, Bitmap.Config.ARGB_8888)
    }

    /** Decodes a recovery key QR code from a locally selected bitmap (zero network calls). */
    fun decodeQrBitmap(bitmap: Bitmap): String? = runCatching {
        val width = bitmap.width
        val height = bitmap.height
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        val source = RGBLuminanceSource(width, height, pixels)
        val binary = BinaryBitmap(HybridBinarizer(source))
        val hints = mapOf(DecodeHintType.TRY_HARDER to true)
        val text = QRCodeReader().decode(binary, hints).text
        extractKey(text)
    }.getOrNull()
}
