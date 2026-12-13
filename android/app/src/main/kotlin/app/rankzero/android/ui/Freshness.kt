package app.rankzero.android.ui

import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.rankzero.core.designsystem.component.LocalOnScreen
import java.time.LocalDate

/**
 * When a screen's data was last loaded, so coming back to the screen reloads it only when it may
 * be out of date: on a new local day, or once it is older than [maxAgeMs]. Never loaded counts as
 * stale, so a failed load is tried again on the next return.
 */
class Freshness(
    private val maxAgeMs: Long = MAX_AGE_MS,
    private val elapsedMs: () -> Long = SystemClock::elapsedRealtime,
    private val today: () -> LocalDate = LocalDate::now,
) {
    private var loadedAt = 0L
    private var loadedOn: LocalDate? = null

    /** The data was loaded just now. */
    fun loaded() {
        loadedAt = elapsedMs()
        loadedOn = today()
    }

    fun stale(): Boolean = loadedOn != today() || elapsedMs() - loadedAt >= maxAgeMs

    companion object {
        const val MAX_AGE_MS = 5 * 60_000L
    }
}

/**
 * Calls [onReturn] whenever this screen comes back into view after being away: the app returns
 * to the front, a screen opened on top of it closes, or (as a tab page) it slides back in. Not
 * when it first shows, since screens load on open themselves; and only the page on screen reacts,
 * so the neighbours kept ready beside it don't load in the background.
 */
@Composable
fun OnReturn(onReturn: () -> Unit) {
    val latest by rememberUpdatedState(onReturn)
    val onScreen = LocalOnScreen.current
    val visible by rememberUpdatedState(onScreen)
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        var away = false
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> away = true
                Lifecycle.Event.ON_START -> if (away) {
                    away = false
                    if (visible) latest()
                }
                else -> Unit
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    val wasAway = remember { BooleanArray(1) }
    LaunchedEffect(onScreen) {
        if (!onScreen) {
            wasAway[0] = true
        } else if (wasAway[0]) {
            wasAway[0] = false
            latest()
        }
    }
}
