package app.rankzero.core.designsystem.theme

import androidx.compose.ui.graphics.Color

/**
 * Rank Zero palette in the "Water" look (Evren, 2026-12-13; docs/design/water-ui.md):
 * deep, clear water with light from the surface, clear glass layers and one accent,
 * aqua into azure. Rank colours climb from cold grey (F) to gold (S).
 */
object RzColors {
    /** Deepest water: the bottom of every screen and the system bars. */
    val Void = Color(0xFF02070F)
    val Abyss = Color(0xFF05111F)
    /** Solid surfaces (dock base, fields). */
    val Panel = Color(0xFF0A1B2E)
    val PanelHigh = Color(0xFF0F2438)
    val Line = Color(0xFF1B3550)

    /** Neutral 1dp outline for chips, steppers and fields. */
    val Hairline = Color(0xFF23405C)

    /** Solid fill, top to bottom, where glass can't be used (share card, dock base). */
    val PanelTop = Color(0xFF0C2136)
    val PanelBottom = Color(0xFF071526)

    /** Empty part of progress bars and rings. */
    val Track = Color(0xFF12283D)

    /** Foam: panel labels and secondary text on glass. */
    val SoftCyan = Color(0xFF9BE9F2)

    /** The primary droplet button, top-left to bottom-right. */
    val ButtonStart = Color(0xFF5BE7F2)
    val ButtonEnd = Color(0xFF3A8BF2)

    /** Text and icons on the droplet (dark on bright water reads at 5:1 or better). */
    val OnWater = Color(0xFF03192B)

    /** Aqua, the one accent: progress, selection, links. */
    val Cyan = Color(0xFF4FE0EE)

    /** Aqua's deeper end, used in gradients and as a quiet second accent. */
    val Azure = Color(0xFF3F86F5)
    val Magenta = Color(0xFFE04BFF)
    val TextPrimary = Color(0xFFEAF6FF)
    val TextMuted = Color(0xFF8CA3BA)
    val TextFaint = Color(0xFF5A7389)
    val Success = Color(0xFF45E6B0)
    val Warning = Color(0xFFFFC857)
    val Danger = Color(0xFFFF5C7A)

    /** The starting rank (2026-12-12): a dim slate below E's light grey. */
    val RankF = Color(0xFF6E7891)
    val RankE = Color(0xFF9AA5B8)
    val RankD = Color(0xFF4ADE80)
    val RankC = Color(0xFF3DF2FF)
    val RankB = Color(0xFF4D8DFF)
    val RankA = Color(0xFFA66BFF)
    val RankS = Color(0xFFFFD166)
}
