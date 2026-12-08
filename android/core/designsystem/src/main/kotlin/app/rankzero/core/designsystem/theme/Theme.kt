package app.rankzero.core.designsystem.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val RzColorScheme = darkColorScheme(
    primary = RzColors.Cyan,
    onPrimary = RzColors.Void,
    secondary = RzColors.Violet,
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
    MaterialTheme(colorScheme = RzColorScheme, typography = RzTypography, content = content)
}
