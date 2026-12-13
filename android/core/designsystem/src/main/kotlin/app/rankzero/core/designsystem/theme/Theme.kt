package app.rankzero.core.designsystem.theme

import androidx.compose.foundation.LocalIndication
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider

private val RzColorScheme = darkColorScheme(
    primary = RzColors.Cyan,
    onPrimary = RzColors.OnAccent,
    secondary = RzColors.Azure,
    onSecondary = RzColors.TextPrimary,
    tertiary = RzColors.Magenta,
    background = RzColors.Void,
    onBackground = RzColors.TextPrimary,
    surface = RzColors.Abyss,
    onSurface = RzColors.TextPrimary,
    surfaceVariant = RzColors.Panel,
    onSurfaceVariant = RzColors.TextMuted,
    surfaceContainer = RzColors.Panel,
    surfaceContainerHigh = RzColors.PanelHigh,
    outline = RzColors.Line,
    error = RzColors.Danger,
)

/** Rank Zero is dark-only by design (the "void" the System speaks from). */
@Composable
fun RankZeroTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = RzColorScheme, typography = RzTypography) {
        // Most screens draw straight on the void (no Surface), where the default
        // content colour is black, so taps rippled black-on-black and felt dead.
        // Give every clickable a visible cyan press ripple and light content colour.
        CompositionLocalProvider(
            LocalContentColor provides RzColors.TextPrimary,
            LocalIndication provides PressRipple,
            content = content,
        )
    }
}

private val PressRipple = ripple(color = RzColors.Cyan)
