package app.rankzero.core.designsystem.theme

import androidx.compose.ui.graphics.Color

/**
 * Rank Zero palette in the "Obsidian" look (Evren, 2026-12-13; docs/design/ui-direction.md):
 * a serious System interface. Matte near-black surfaces, crisp 1dp lines, one cool accent used
 * sparingly. Rank colours climb from cold grey (F) to gold (S).
 */
object RzColors {
    /** The background: near-black with a cool cast, also the system bars. */
    val Void = Color(0xFF05070C)
    val Abyss = Color(0xFF080B12)

    /** Panel surface (matte, nearly opaque) and a raised surface inside it (selected tab, tiles). */
    val Panel = Color(0xFF0B0F18)
    val PanelHigh = Color(0xFF121826)

    /** Dividers and neutral 1dp edges. */
    val Line = Color(0xFF1B2331)

    /** Neutral 1dp outline for chips, steppers and secondary buttons (their words say what they are). */
    val Hairline = Color(0xFF283245)

    /**
     * Edge of a text field at rest. The edge is what shows where to type, so it keeps at least 3:1
     * on every surface (WCAG 1.4.11): 3.5:1 on the backdrop, 3.3:1 on panels, 3.1:1 on `PanelHigh`.
     */
    val FieldEdge = Color(0xFF5B677B)

    /** Solid fill, top to bottom (share card, dock). */
    val PanelTop = Color(0xFF0D121C)
    val PanelBottom = Color(0xFF080B12)

    /** Empty part of progress bars and rings. */
    val Track = Color(0xFF171E2B)

    /** Panel labels and quiet accents: a muted ice blue. */
    val SoftCyan = Color(0xFF8FBCD2)

    /** The primary button: solid accent, a touch lighter at the top. */
    val ButtonStart = Color(0xFF6FD6F4)
    val ButtonEnd = Color(0xFF52C4EA)

    /** Text and icons on the accent. */
    val OnAccent = Color(0xFF041019)

    /** The one accent: a cool ice cyan for progress, selection and the System's voice. */
    val Cyan = Color(0xFF5CCDEE)

    /** A deeper blue, only as the start of progress gradients and for quiet secondary marks. */
    val Azure = Color(0xFF3E7BE0)
    val Magenta = Color(0xFFE04BFF)
    val TextPrimary = Color(0xFFE9EEF6)
    val TextMuted = Color(0xFF8A95A8)
    /** Quiet text (hints, timestamps, scale ends). At least 4.6:1 on every surface, so small text still meets WCAG AA. */
    val TextFaint = Color(0xFF758398)
    val Success = Color(0xFF3FD9A0)
    val Warning = Color(0xFFF2C14E)
    val Danger = Color(0xFFF2556F)

    /** The starting rank (2026-12-12): a dim slate below E's light grey. */
    val RankF = Color(0xFF6E7891)
    val RankE = Color(0xFF9AA5B8)
    val RankD = Color(0xFF4ADE80)
    val RankC = Color(0xFF3DF2FF)
    val RankB = Color(0xFF4D8DFF)
    val RankA = Color(0xFFA66BFF)
    val RankS = Color(0xFFFFD166)
}
