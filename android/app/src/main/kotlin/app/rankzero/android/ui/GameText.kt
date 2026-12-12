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

/**
 * Game wording by key (generated from shared/game-config/game-strings.en.json
 * into R.string.<prefix><key>). The lookup is by name, so optimised builds keep these strings
 * via res/raw/keep.xml, and CI checks the shrunk APK (scripts/check-apk-game-strings.sh).
 * If a string is still missing, show readable words ("Daily checkin"), never a crash or a raw key.
 */
@SuppressLint("DiscouragedApi")
fun Resources.gameString(packageName: String, prefix: String, key: String): String {
    val id = getIdentifier("$prefix$key", "string", packageName)
    return if (id != 0) getString(id) else readableKey(key)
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

/** "6 reps", "6 each side", "45s", "10 min". */
@Composable
fun amountText(amount: Int, unit: String, perSide: Boolean): String = when {
    unit == "seconds" && amount >= 120 -> stringResource(R.string.amount_minutes, amount / 60)
    unit == "seconds" -> stringResource(R.string.amount_seconds, amount)
    perSide -> stringResource(R.string.amount_reps_side, amount)
    else -> pluralStringResource(R.plurals.amount_reps, amount, amount)
}
