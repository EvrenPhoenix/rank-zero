package app.rankzero.android.ui

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Resources
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import app.rankzero.android.R
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

private val stringIdCache = ConcurrentHashMap<String, Int>()

/**
 * Game wording by key (generated from shared/game-config/game-strings.en.json
 * into R.string.<prefix><key>). The lookup is by name, so optimised builds keep these strings
 * via res/raw/keep.xml, and CI checks the shrunk APK (scripts/check-apk-game-strings.sh).
 * If a string is still missing, show readable words ("Daily checkin"), never a crash or a raw key.
 */
@SuppressLint("DiscouragedApi")
fun Resources.gameString(packageName: String, prefix: String, key: String): String {
    val cacheKey = "$packageName:$prefix$key"
    val cached = stringIdCache[cacheKey]
    if (cached != null) {
        val found = runCatching { getString(cached) }.getOrNull()
        if (found != null) return found
        stringIdCache.remove(cacheKey, cached)
    }
    val id = getIdentifier("$prefix$key", "string", packageName)
    if (id == 0) return readableKey(key)
    stringIdCache[cacheKey] = id
    return getString(id)
}

/** "knee_pushup_name" -> "Knee pushup": a last-resort label for a missing game string. */
internal fun readableKey(key: String): String =
    key.removeSuffix("_name").removeSuffix("_desc").replace('_', ' ').trim().replaceFirstChar { it.uppercaseChar() }

fun Context.gameString(prefix: String, key: String): String = resources.gameString(packageName, prefix, key)

/** Configuration-aware lookup inside composition (re-reads on language/config changes). */
@Composable
private fun game(prefix: String, key: String): String = LocalResources.current.gameString(LocalContext.current.packageName, prefix, key)

@Composable fun systemLine(key: String) = game("system_", key)
@Composable fun exerciseName(id: String) = game("ex_", "${id}_name")
@Composable fun exerciseCues(id: String): List<String> = (1..3).map { game("ex_", "${id}_cue_$it") }
@Composable fun titleName(id: String) = game("title_", "${id}_name")
@Composable fun titleDesc(id: String) = game("title_", "${id}_desc")
@Composable fun term(key: String) = game("term_", key)

/** A stepper's − and + buttons as a screen reader names them: "Fewer push-ups", "More push-ups". */
@Composable fun fewerOf(thing: Int) = stringResource(R.string.a11y_fewer, stringResource(thing))

@Composable fun moreOf(thing: Int) = stringResource(R.string.a11y_more, stringResource(thing))

/** A timed amount as shown: "45s" under two minutes, "7:17" from two minutes up (the hold timer counts the same way). */
fun clockText(seconds: Int): String = if (seconds >= 120) "${seconds / 60}:%02d".format(Locale.ROOT, seconds % 60) else "${seconds}s"

/** A timed amount as a screen reader says it: "45 seconds", "25 minutes", "7 minutes 17 seconds". */
@Composable
fun spokenDuration(seconds: Int): String {
    val m = seconds / 60
    val s = seconds % 60
    return when {
        seconds < 120 -> pluralStringResource(R.plurals.a11y_seconds, seconds, seconds)
        s == 0 -> pluralStringResource(R.plurals.a11y_minutes, m, m)
        else -> stringResource(R.string.a11y_minutes_seconds, pluralStringResource(R.plurals.a11y_minutes, m, m), pluralStringResource(R.plurals.a11y_seconds, s, s))
    }
}

/** "6 reps", "6 each side", "45s", "10 min". */
@Composable
fun amountText(amount: Int, unit: String, perSide: Boolean): String = when {
    unit == "seconds" && amount >= 120 -> stringResource(R.string.amount_minutes, amount / 60)
    unit == "seconds" -> stringResource(R.string.amount_seconds, amount)
    perSide -> stringResource(R.string.amount_reps_side, amount)
    else -> pluralStringResource(R.plurals.amount_reps, amount, amount)
}
