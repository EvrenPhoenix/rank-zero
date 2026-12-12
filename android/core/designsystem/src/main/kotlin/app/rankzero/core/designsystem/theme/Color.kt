package app.rankzero.core.designsystem.theme

import androidx.compose.ui.graphics.Color

/**
 * Rank Zero palette: near-black "void" surfaces with a cyan -> violet energy
 * accent. Rank colours climb from cold grey (E) to gold (S).
 */
object RzColors {
    val Void = Color(0xFF04060C)
    val Abyss = Color(0xFF0A0F1E)
    val Panel = Color(0xFF0E1530)
    val PanelHigh = Color(0xFF151E40)
    val Line = Color(0xFF223061)
    /** Neutral 1dp outline for chips, steppers and fields. */
    val Hairline = Color(0xFF2A3870)

    // "Halo" look (Evren's pick, 2026-12-11; docs/brand/ui-concepts).
    /** Panel fill, top to bottom. */
    val PanelTop = Color(0xFF141C3C)
    val PanelBottom = Color(0xFF0D1430)
    /** Empty part of progress bars. */
    val Track = Color(0xFF1B2550)
    /** Panel labels and outline-button text: a soft cyan. */
    val SoftCyan = Color(0xFF7FDCF0)
    /** Primary button fill, left to right. */
    val ButtonStart = Color(0xFF2BC6E0)
    val ButtonEnd = Color(0xFF7A55F0)

    val Cyan = Color(0xFF3DF2FF)
    val Violet = Color(0xFF8B5CFF)
    val Magenta = Color(0xFFE04BFF)

    val TextPrimary = Color(0xFFE6F1FF)
    val TextMuted = Color(0xFF8A9BB8)
    val TextFaint = Color(0xFF55627D)

    val Success = Color(0xFF3DFFB0)
    val Warning = Color(0xFFFFC857)
    val Danger = Color(0xFFFF4D6D)

    /** The starting rank (2026-12-12): a dim slate below E's light grey. */
    val RankF = Color(0xFF6E7891)
    val RankE = Color(0xFF9AA5B8)
    val RankD = Color(0xFF4ADE80)
    val RankC = Color(0xFF3DF2FF)
    val RankB = Color(0xFF4D8DFF)
    val RankA = Color(0xFFA66BFF)
    val RankS = Color(0xFFFFD166)
}
