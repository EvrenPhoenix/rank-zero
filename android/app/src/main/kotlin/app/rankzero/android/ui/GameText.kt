package app.rankzero.android.ui

import android.annotation.SuppressLint
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

/**
 * Game wording by key (generated from shared/game-config/game-strings.en.json
 * into R.string.<prefix><key>). Falls back to the key so a missing string is visible, not a crash.
 */
@SuppressLint("DiscouragedApi")
fun Context.gameString(prefix: String, key: String): String {
    val id = resources.getIdentifier("$prefix$key", "string", packageName)
    return if (id != 0) getString(id) else key
}

@Composable fun systemLine(key: String) = LocalContext.current.gameString("system_", key)
@Composable fun exerciseName(id: String) = LocalContext.current.gameString("ex_", "${id}_name")
@Composable fun exerciseCues(id: String): List<String> = (1..3).map { LocalContext.current.gameString("ex_", "${id}_cue_$it") }
@Composable fun titleName(id: String) = LocalContext.current.gameString("title_", "${id}_name")
@Composable fun titleDesc(id: String) = LocalContext.current.gameString("title_", "${id}_desc")
@Composable fun term(key: String) = LocalContext.current.gameString("term_", key)

/** "6 reps", "6 each side", "45s", "10 min". */
@Composable
fun amountText(amount: Int, unit: String, perSide: Boolean): String {
    val ctx = LocalContext.current
    return when {
        unit == "seconds" && amount >= 120 -> ctx.getString(app.rankzero.android.R.string.amount_minutes, amount / 60)
        unit == "seconds" -> ctx.getString(app.rankzero.android.R.string.amount_seconds, amount)
        perSide -> ctx.getString(app.rankzero.android.R.string.amount_reps_side, amount)
        else -> ctx.getString(app.rankzero.android.R.string.amount_reps, amount)
    }
}
