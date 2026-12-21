package app.rankzero.core.designsystem.component

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.rankzero.core.designsystem.theme.RzColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Display sizes for [OrnamentalTitleFrame]. */
enum class TitleFrameSize(
    val minHeight: Dp,
    val horizontalPadding: Dp,
    val verticalPadding: Dp,
    val fontSize: TextUnit,
    val longFontSize: TextUnit,
    val lineHeight: TextUnit,
    val strokeDp: Dp,
    val maxLines: Int,
) {
    /** Compact two-column collectible grid card on the Titles screen. */
    GRID(
        minHeight = 62.dp,
        horizontalPadding = 16.dp,
        verticalPadding = 10.dp,
        fontSize = 13.5.sp,
        longFontSize = 11.5.sp,
        lineHeight = 16.sp,
        strokeDp = 1.dp,
        maxLines = 2,
    ),

    /** Enlarged showcase preview in the Title detail bottom sheet. */
    PREVIEW(
        minHeight = 80.dp,
        horizontalPadding = 26.dp,
        verticalPadding = 16.dp,
        fontSize = 19.sp,
        longFontSize = 16.sp,
        lineHeight = 23.sp,
        strokeDp = 1.25.dp,
        maxLines = 2,
    ),

    /** Thumbnail inside the Title Guide listing. */
    GUIDE(
        minHeight = 46.dp,
        horizontalPadding = 12.dp,
        verticalPadding = 7.dp,
        fontSize = 11.5.sp,
        longFontSize = 10.sp,
        lineHeight = 13.5.sp,
        strokeDp = 0.9.dp,
        maxLines = 2,
    ),

    /** Miniature badge displayed directly beneath usernames across the app. */
    INLINE(
        minHeight = 26.dp,
        horizontalPadding = 11.dp,
        verticalPadding = 4.dp,
        fontSize = 10.sp,
        longFontSize = 9.sp,
        lineHeight = 12.sp,
        strokeDp = 0.85.dp,
        maxLines = 1,
    ),
}

/** Visual rarity palette — restrained, elegant, harmonious with Obsidian dark surfaces. */
data class TitleRarityPalette(
    val id: String,
    val label: String,
    val primary: Color,
    val secondary: Color,
    val text: Color,
    val fill: Color,
    val tier: Int,
)

private val LockedPalette = TitleRarityPalette(
    id = "locked",
    label = "Locked",
    primary = Color(0xFF3E4859),
    secondary = Color(0xFF2D3544),
    text = Color(0xFF8390A3),
    fill = Color(0xFF0A0E16),
    tier = 0,
)

object TitleRarities {
    val Common = TitleRarityPalette(
        id = "common",
        label = "Common",
        primary = Color(0xFFBCC7D6),
        secondary = Color(0xFF7D8A9C),
        text = Color(0xFFDCE4EE),
        fill = Color(0xFF0E131D),
        tier = 1,
    )
    val Uncommon = TitleRarityPalette(
        id = "uncommon",
        label = "Uncommon",
        primary = Color(0xFF47C995),
        secondary = Color(0xFF2A8A65),
        text = Color(0xFF96E7C4),
        fill = Color(0xFF0A1416),
        tier = 2,
    )
    val Rare = TitleRarityPalette(
        id = "rare",
        label = "Rare",
        primary = Color(0xFF5CCDEE),
        secondary = Color(0xFF2E87AC),
        text = Color(0xFFA7E8FA),
        fill = Color(0xFF0A131E),
        tier = 3,
    )
    val Epic = TitleRarityPalette(
        id = "epic",
        label = "Epic",
        primary = Color(0xFFA77BFF),
        secondary = Color(0xFF6A45B5),
        text = Color(0xFFD7C2FF),
        fill = Color(0xFF100E1E),
        tier = 4,
    )
    val Legendary = TitleRarityPalette(
        id = "legendary",
        label = "Legendary",
        primary = Color(0xFFE6C57A),
        secondary = Color(0xFFA78540),
        text = Color(0xFFF6E3B2),
        fill = Color(0xFF15120D),
        tier = 5,
    )
    val Mythic = TitleRarityPalette(
        id = "mythic",
        label = "Mythic",
        primary = Color(0xFFD9576E),
        secondary = Color(0xFF8C2A3E),
        text = Color(0xFFF4A8B5),
        fill = Color(0xFF160B11),
        tier = 6,
    )
    val Unique = TitleRarityPalette(
        id = "unique",
        label = "Unique",
        primary = Color(0xFF8CE4FF),
        secondary = Color(0xFFE8C87A),
        text = Color(0xFFF4EFE4),
        fill = Color(0xFF0E111B),
        tier = 7,
    )

    val ordered: List<TitleRarityPalette> = listOf(Common, Uncommon, Rare, Epic, Legendary, Mythic, Unique)

    fun of(rarity: String): TitleRarityPalette = when (rarity.lowercase()) {
        "common" -> Common
        "uncommon" -> Uncommon
        "rare" -> Rare
        "epic" -> Epic
        "legendary" -> Legendary
        "mythic" -> Mythic
        "unique" -> Unique
        else -> Common
    }

    /** Curated per-title colour signatures for Unique prestige titles. */
    fun paletteFor(rarity: String, frameId: String, unlocked: Boolean): TitleRarityPalette {
        if (!unlocked) return LockedPalette
        if (rarity.lowercase() != "unique") return of(rarity)
        return when (frameId) {
            "starlight_frame" -> Unique.copy(
                primary = Color(0xFFE6D096),
                secondary = Color(0xFF8FBCD2),
                text = Color(0xFFF7F0DE),
                fill = Color(0xFF11121B),
            )
            "aurora_filigree" -> Unique.copy(
                primary = Color(0xFF56D8B8),
                secondary = Color(0xFF7FA6FF),
                text = Color(0xFFD9F7F0),
                fill = Color(0xFF0B141A),
            )
            "singularity_eye" -> Unique.copy(
                primary = Color(0xFFA992FF),
                secondary = Color(0xFF5CCDEE),
                text = Color(0xFFE8E2FF),
                fill = Color(0xFF0D0E1D),
            )
            "celestial_seal" -> Unique.copy(
                primary = Color(0xFFF0D284),
                secondary = Color(0xFFDF6880),
                text = Color(0xFFFFF1D6),
                fill = Color(0xFF140E16),
            )
            else -> Unique
        }
    }
}

private enum class Silhouette {
    RECT,
    CHAMFERED,
    STEPPED,
    CONCENTRIC_OVAL,
    SHIELD_BEVEL,
    EXTENDED_RAILS,
    DOUBLE_LOOP,
    HEX_CUT,
    LANCET_ARCH,
    SCROLL_NOTCH,
    CRESTED,
    TWIN_PILLAR,
}

private enum class CornerStyle {
    NONE,
    DIAMOND,
    BRACKET,
    STAR,
    RIVET,
    KNOT,
    STEP_CUT,
    LEAF_CURL,
    SPEAR,
    CRESCENT,
    RING,
    INNER_TICK,
}

private enum class SideOrnament {
    NONE,
    LAUREL,
    CONCENTRIC_ARCS,
    MOTION_LINES,
    DIAMOND_FLANK,
    PILLARS,
    RAYS,
    CRESCENT_FLANK,
    WINGS,
    WAVE_CURVE,
    HOURGLASS,
    RIFT_CLASP,
    PULSE_TICK,
    PATH_DOTS,
}

private enum class CardinalOrnament {
    NONE,
    TALLY_MARKS,
    FOUR_STARS,
    CENTER_DIAMOND,
    CHEVRON,
    EMBER_DOTS,
    CROWN_PEAK,
    ROMAN_TICKS,
    SCALES,
    ECLIPSE_ARC,
    GROUND_BAR,
    HALO,
    ANCHOR,
    COMPASS_TICKS,
}

private data class FrameSpec(
    val silhouette: Silhouette,
    val corner: CornerStyle,
    val side: SideOrnament,
    val cardinal: CardinalOrnament,
    val doubleOutline: Boolean = false,
    val innerDash: Boolean = false,
)

private val FrameRegistry: Map<String, FrameSpec> = mapOf(
    // Signature frames matching the exact written specification
    "angular_diamond" to FrameSpec(Silhouette.CHAMFERED, CornerStyle.DIAMOND, SideOrnament.DIAMOND_FLANK, CardinalOrnament.NONE, doubleOutline = true),
    "stepped_edge" to FrameSpec(Silhouette.STEPPED, CornerStyle.STEP_CUT, SideOrnament.NONE, CardinalOrnament.GROUND_BAR),
    "concentric_arcs" to FrameSpec(Silhouette.CONCENTRIC_OVAL, CornerStyle.RING, SideOrnament.CONCENTRIC_ARCS, CardinalOrnament.NONE, doubleOutline = true),
    "four_stars" to FrameSpec(Silhouette.RECT, CornerStyle.STAR, SideOrnament.NONE, CardinalOrnament.FOUR_STARS),
    "tally_marks" to FrameSpec(Silhouette.RECT, CornerStyle.INNER_TICK, SideOrnament.NONE, CardinalOrnament.TALLY_MARKS),
    "reinforced_corner" to FrameSpec(Silhouette.CHAMFERED, CornerStyle.BRACKET, SideOrnament.PILLARS, CardinalOrnament.CENTER_DIAMOND, doubleOutline = true),
    "motion_lines" to FrameSpec(Silhouette.RECT, CornerStyle.NONE, SideOrnament.MOTION_LINES, CardinalOrnament.NONE),
    "laurel_branches" to FrameSpec(Silhouette.CONCENTRIC_OVAL, CornerStyle.LEAF_CURL, SideOrnament.LAUREL, CardinalOrnament.CENTER_DIAMOND),
    "extended_rails" to FrameSpec(Silhouette.EXTENDED_RAILS, CornerStyle.DIAMOND, SideOrnament.NONE, CardinalOrnament.CENTER_DIAMOND, doubleOutline = true),
    "unbroken_loop" to FrameSpec(Silhouette.DOUBLE_LOOP, CornerStyle.KNOT, SideOrnament.NONE, CardinalOrnament.CENTER_DIAMOND, doubleOutline = true),

    // Beginner
    "twin_pillars" to FrameSpec(Silhouette.TWIN_PILLAR, CornerStyle.INNER_TICK, SideOrnament.PILLARS, CardinalOrnament.NONE),
    "horizon_arc" to FrameSpec(Silhouette.RECT, CornerStyle.NONE, SideOrnament.NONE, CardinalOrnament.ECLIPSE_ARC),
    "chevron_rise" to FrameSpec(Silhouette.CHAMFERED, CornerStyle.INNER_TICK, SideOrnament.NONE, CardinalOrnament.CHEVRON),
    "lancet_arch" to FrameSpec(Silhouette.LANCET_ARCH, CornerStyle.SPEAR, SideOrnament.NONE, CardinalOrnament.CENTER_DIAMOND),
    "split_corner" to FrameSpec(Silhouette.STEPPED, CornerStyle.BRACKET, SideOrnament.DIAMOND_FLANK, CardinalOrnament.NONE),
    "ember_dots" to FrameSpec(Silhouette.RECT, CornerStyle.RIVET, SideOrnament.NONE, CardinalOrnament.EMBER_DOTS),

    // Discipline
    "shield_bevel" to FrameSpec(Silhouette.SHIELD_BEVEL, CornerStyle.DIAMOND, SideOrnament.PILLARS, CardinalOrnament.CENTER_DIAMOND),
    "braided_rail" to FrameSpec(Silhouette.RECT, CornerStyle.KNOT, SideOrnament.PATH_DOTS, CardinalOrnament.ROMAN_TICKS, doubleOutline = true, innerDash = true),
    "riveted_frame" to FrameSpec(Silhouette.CHAMFERED, CornerStyle.RIVET, SideOrnament.PILLARS, CardinalOrnament.GROUND_BAR, doubleOutline = true),
    "anchor_notch" to FrameSpec(Silhouette.SHIELD_BEVEL, CornerStyle.BRACKET, SideOrnament.NONE, CardinalOrnament.ANCHOR, doubleOutline = true),
    "monolith_bar" to FrameSpec(Silhouette.TWIN_PILLAR, CornerStyle.BRACKET, SideOrnament.PILLARS, CardinalOrnament.GROUND_BAR, doubleOutline = true),
    "blade_flank" to FrameSpec(Silhouette.HEX_CUT, CornerStyle.SPEAR, SideOrnament.WINGS, CardinalOrnament.CHEVRON, doubleOutline = true),
    "radiant_crown" to FrameSpec(Silhouette.CRESTED, CornerStyle.STAR, SideOrnament.RAYS, CardinalOrnament.CROWN_PEAK, doubleOutline = true),

    // Physical
    "stride_wave" to FrameSpec(Silhouette.RECT, CornerStyle.NONE, SideOrnament.WAVE_CURVE, CardinalOrnament.NONE),
    "pedestal_base" to FrameSpec(Silhouette.STEPPED, CornerStyle.INNER_TICK, SideOrnament.NONE, CardinalOrnament.GROUND_BAR),
    "hex_core" to FrameSpec(Silhouette.HEX_CUT, CornerStyle.DIAMOND, SideOrnament.DIAMOND_FLANK, CardinalOrnament.NONE, doubleOutline = true),
    "ground_line" to FrameSpec(Silhouette.RECT, CornerStyle.BRACKET, SideOrnament.NONE, CardinalOrnament.GROUND_BAR, doubleOutline = true),
    "double_tier" to FrameSpec(Silhouette.STEPPED, CornerStyle.RIVET, SideOrnament.PILLARS, CardinalOrnament.NONE, doubleOutline = true),
    "plumb_lines" to FrameSpec(Silhouette.TWIN_PILLAR, CornerStyle.INNER_TICK, SideOrnament.MOTION_LINES, CardinalOrnament.GROUND_BAR),
    "pulse_line" to FrameSpec(Silhouette.RECT, CornerStyle.DIAMOND, SideOrnament.PULSE_TICK, CardinalOrnament.NONE),
    "diamond_lattice" to FrameSpec(Silhouette.HEX_CUT, CornerStyle.DIAMOND, SideOrnament.DIAMOND_FLANK, CardinalOrnament.CENTER_DIAMOND, doubleOutline = true, innerDash = true),
    "apex_wings" to FrameSpec(Silhouette.CRESTED, CornerStyle.SPEAR, SideOrnament.WINGS, CardinalOrnament.CHEVRON, doubleOutline = true),
    "anvil_notch" to FrameSpec(Silhouette.CHAMFERED, CornerStyle.BRACKET, SideOrnament.HOURGLASS, CardinalOrnament.GROUND_BAR, doubleOutline = true),
    "column_crest" to FrameSpec(Silhouette.TWIN_PILLAR, CornerStyle.LEAF_CURL, SideOrnament.PILLARS, CardinalOrnament.CROWN_PEAK, doubleOutline = true),
    "tempest_arc" to FrameSpec(Silhouette.CONCENTRIC_OVAL, CornerStyle.STAR, SideOrnament.WAVE_CURVE, CardinalOrnament.ECLIPSE_ARC, doubleOutline = true),

    // Quests
    "compass_tick" to FrameSpec(Silhouette.HEX_CUT, CornerStyle.INNER_TICK, SideOrnament.NONE, CardinalOrnament.COMPASS_TICKS),
    "truth_scales" to FrameSpec(Silhouette.RECT, CornerStyle.DIAMOND, SideOrnament.NONE, CardinalOrnament.SCALES),
    "roman_border" to FrameSpec(Silhouette.RECT, CornerStyle.STEP_CUT, SideOrnament.PILLARS, CardinalOrnament.ROMAN_TICKS, doubleOutline = true),
    "seal_frame" to FrameSpec(Silhouette.DOUBLE_LOOP, CornerStyle.RING, SideOrnament.DIAMOND_FLANK, CardinalOrnament.CENTER_DIAMOND, doubleOutline = true),
    "crest_shield" to FrameSpec(Silhouette.SHIELD_BEVEL, CornerStyle.KNOT, SideOrnament.LAUREL, CardinalOrnament.CROWN_PEAK, doubleOutline = true),
    "ornate_decagon" to FrameSpec(Silhouette.HEX_CUT, CornerStyle.STAR, SideOrnament.RIFT_CLASP, CardinalOrnament.CROWN_PEAK, doubleOutline = true, innerDash = true),
    "starlight_frame" to FrameSpec(Silhouette.DOUBLE_LOOP, CornerStyle.STAR, SideOrnament.RAYS, CardinalOrnament.FOUR_STARS, doubleOutline = true),

    // Recovery
    "rising_arcs" to FrameSpec(Silhouette.CONCENTRIC_OVAL, CornerStyle.CRESCENT, SideOrnament.CONCENTRIC_ARCS, CardinalOrnament.CHEVRON, doubleOutline = true),
    "plume_wings" to FrameSpec(Silhouette.SCROLL_NOTCH, CornerStyle.LEAF_CURL, SideOrnament.WINGS, CardinalOrnament.FOUR_STARS, doubleOutline = true),
    "dawn_rays" to FrameSpec(Silhouette.RECT, CornerStyle.NONE, SideOrnament.RAYS, CardinalOrnament.ECLIPSE_ARC),
    "crescent_frame" to FrameSpec(Silhouette.RECT, CornerStyle.CRESCENT, SideOrnament.CRESCENT_FLANK, CardinalOrnament.EMBER_DOTS),
    "balance_diamond" to FrameSpec(Silhouette.CHAMFERED, CornerStyle.DIAMOND, SideOrnament.NONE, CardinalOrnament.SCALES),

    // Rank
    "angled_cut" to FrameSpec(Silhouette.CHAMFERED, CornerStyle.INNER_TICK, SideOrnament.NONE, CardinalOrnament.CHEVRON),
    "path_markers" to FrameSpec(Silhouette.RECT, CornerStyle.RIVET, SideOrnament.PATH_DOTS, CardinalOrnament.NONE),
    "spear_tip" to FrameSpec(Silhouette.LANCET_ARCH, CornerStyle.SPEAR, SideOrnament.DIAMOND_FLANK, CardinalOrnament.CHEVRON),
    "double_chevron" to FrameSpec(Silhouette.HEX_CUT, CornerStyle.BRACKET, SideOrnament.MOTION_LINES, CardinalOrnament.CHEVRON, doubleOutline = true),
    "stepped_spire" to FrameSpec(Silhouette.STEPPED, CornerStyle.STAR, SideOrnament.PILLARS, CardinalOrnament.CROWN_PEAK, doubleOutline = true),
    "imperial_crest" to FrameSpec(Silhouette.CRESTED, CornerStyle.KNOT, SideOrnament.LAUREL, CardinalOrnament.CROWN_PEAK, doubleOutline = true),
    "sovereign_peak" to FrameSpec(Silhouette.CRESTED, CornerStyle.STAR, SideOrnament.WINGS, CardinalOrnament.HALO, doubleOutline = true),
    "astral_halo" to FrameSpec(Silhouette.CONCENTRIC_OVAL, CornerStyle.STAR, SideOrnament.RAYS, CardinalOrnament.HALO, doubleOutline = true),

    // Dedication & Party
    "rift_diamond" to FrameSpec(Silhouette.HEX_CUT, CornerStyle.DIAMOND, SideOrnament.RIFT_CLASP, CardinalOrnament.CENTER_DIAMOND, doubleOutline = true),
    "twin_seal" to FrameSpec(Silhouette.DOUBLE_LOOP, CornerStyle.RING, SideOrnament.RIFT_CLASP, CardinalOrnament.TALLY_MARKS, doubleOutline = true),
    "quad_node" to FrameSpec(Silhouette.CHAMFERED, CornerStyle.RING, SideOrnament.DIAMOND_FLANK, CardinalOrnament.EMBER_DOTS, doubleOutline = true),
    "pillar_frame" to FrameSpec(Silhouette.TWIN_PILLAR, CornerStyle.RIVET, SideOrnament.PILLARS, CardinalOrnament.NONE, doubleOutline = true),
    "medallion_corners" to FrameSpec(Silhouette.SCROLL_NOTCH, CornerStyle.RING, SideOrnament.LAUREL, CardinalOrnament.COMPASS_TICKS, doubleOutline = true),
    "hourglass_edge" to FrameSpec(Silhouette.SCROLL_NOTCH, CornerStyle.DIAMOND, SideOrnament.HOURGLASS, CardinalOrnament.ECLIPSE_ARC, doubleOutline = true),
    "heritage_scroll" to FrameSpec(Silhouette.SCROLL_NOTCH, CornerStyle.KNOT, SideOrnament.PILLARS, CardinalOrnament.ROMAN_TICKS, doubleOutline = true),

    // Exceptional
    "parallel_spark" to FrameSpec(Silhouette.EXTENDED_RAILS, CornerStyle.STAR, SideOrnament.MOTION_LINES, CardinalOrnament.FOUR_STARS, doubleOutline = true),
    "eclipse_rings" to FrameSpec(Silhouette.CONCENTRIC_OVAL, CornerStyle.CRESCENT, SideOrnament.CONCENTRIC_ARCS, CardinalOrnament.HALO, doubleOutline = true),
    "knotwork_frame" to FrameSpec(Silhouette.DOUBLE_LOOP, CornerStyle.KNOT, SideOrnament.LAUREL, CardinalOrnament.CENTER_DIAMOND, doubleOutline = true, innerDash = true),
    "aurora_filigree" to FrameSpec(Silhouette.EXTENDED_RAILS, CornerStyle.LEAF_CURL, SideOrnament.WINGS, CardinalOrnament.FOUR_STARS, doubleOutline = true),
    "singularity_eye" to FrameSpec(Silhouette.HEX_CUT, CornerStyle.RING, SideOrnament.CONCENTRIC_ARCS, CardinalOrnament.HALO, doubleOutline = true),
    "celestial_seal" to FrameSpec(Silhouette.CRESTED, CornerStyle.STAR, SideOrnament.LAUREL, CardinalOrnament.HALO, doubleOutline = true, innerDash = true),
)

private fun specFor(frameId: String, rarity: String): FrameSpec {
    FrameRegistry[frameId]?.let { return it }
    // Graceful fallback for any future server-added title without requiring an app update.
    return when (rarity.lowercase()) {
        "unique" -> FrameSpec(Silhouette.CRESTED, CornerStyle.STAR, SideOrnament.LAUREL, CardinalOrnament.HALO, doubleOutline = true)
        "mythic" -> FrameSpec(Silhouette.CRESTED, CornerStyle.STAR, SideOrnament.WINGS, CardinalOrnament.CROWN_PEAK, doubleOutline = true)
        "legendary" -> FrameSpec(Silhouette.DOUBLE_LOOP, CornerStyle.KNOT, SideOrnament.LAUREL, CardinalOrnament.CENTER_DIAMOND, doubleOutline = true)
        "epic" -> FrameSpec(Silhouette.HEX_CUT, CornerStyle.DIAMOND, SideOrnament.PILLARS, CardinalOrnament.CHEVRON, doubleOutline = true)
        "rare" -> FrameSpec(Silhouette.CHAMFERED, CornerStyle.DIAMOND, SideOrnament.NONE, CardinalOrnament.CENTER_DIAMOND)
        "uncommon" -> FrameSpec(Silhouette.STEPPED, CornerStyle.INNER_TICK, SideOrnament.NONE, CardinalOrnament.NONE)
        else -> FrameSpec(Silhouette.RECT, CornerStyle.INNER_TICK, SideOrnament.NONE, CardinalOrnament.NONE)
    }
}

/**
 * Returns the canonical frame motif ID for a known title ID when only `titleId` is available
 * (e.g. Status, Party member cards, ShareCard, Celebration overlay).
 */
fun frameIdForTitle(titleId: String): String = TitleIdToFrame[titleId] ?: titleId

/** Canonical rarity fallback for places where only `titleId` is available. */
fun rarityForTitle(titleId: String): String = TitleIdToRarity[titleId] ?: "common"

private val TitleIdToFrame: Map<String, String> = mapOf(
    "first_step" to "stepped_edge",
    "the_beginning" to "twin_pillars",
    "spark_3" to "four_stars",
    "awakening" to "horizon_arc",
    "rising_spirit" to "chevron_rise",
    "the_initiate" to "lancet_arch",
    "breaking_ground" to "split_corner",
    "early_ember" to "ember_dots",
    "week_warden" to "shield_bevel",
    "momentum" to "motion_lines",
    "daily_ritual" to "braided_rail",
    "iron_habit" to "riveted_frame",
    "steadfast" to "anchor_notch",
    "iron_will" to "reinforced_corner",
    "unwavering" to "monolith_bar",
    "unbroken" to "unbroken_loop",
    "relentless" to "blade_flank",
    "eternal_flame" to "radiant_crown",
    "wall_breaker" to "angular_diamond",
    "first_stride" to "stride_wave",
    "solid_foundation" to "pedestal_base",
    "iron_core" to "hex_core",
    "floor_is_mine" to "ground_line",
    "squat_standard" to "double_tier",
    "still_timber" to "plumb_lines",
    "steady_pulse" to "pulse_line",
    "steel_resolve" to "diamond_lattice",
    "gravity_defier" to "apex_wings",
    "forged_in_fire" to "anvil_notch",
    "balance_master" to "column_crest",
    "force_of_nature" to "tempest_arc",
    "limitless" to "extended_rails",
    "ten_quests" to "tally_marks",
    "quest_seeker" to "compass_tick",
    "honest_effort" to "truth_scales",
    "half_century" to "roman_border",
    "the_finisher" to "seal_frame",
    "centurion" to "crest_shield",
    "quest_master" to "ornate_decagon",
    "thousandfold" to "starlight_frame",
    "back_from_zero" to "concentric_arcs",
    "second_wind" to "laurel_branches",
    "rise_again" to "rising_arcs",
    "phoenix" to "plume_wings",
    "dawn_patrol" to "dawn_rays",
    "midnight_grinder" to "crescent_frame",
    "measured_climb" to "balance_diamond",
    "the_outlier" to "angled_cut",
    "trailblazer" to "path_markers",
    "vanguard" to "spear_tip",
    "beyond_ordinary" to "double_chevron",
    "ascendant" to "stepped_spire",
    "the_elite" to "imperial_crest",
    "apex" to "sovereign_peak",
    "transcendent" to "astral_halo",
    "rift_sealer" to "rift_diamond",
    "rift_veteran" to "twin_seal",
    "seasoned" to "quad_node",
    "the_faithful" to "pillar_frame",
    "veteran" to "medallion_corners",
    "timeless" to "hourglass_edge",
    "legacy" to "heritage_scroll",
    "beyond_limits" to "parallel_spark",
    "eclipse" to "eclipse_rings",
    "the_unyielding" to "knotwork_frame",
    "beyond_measure" to "aurora_filigree",
    "singularity" to "singularity_eye",
    "absolute" to "celestial_seal",
)

private val TitleIdToRarity: Map<String, String> = mapOf(
    "first_step" to "common", "the_beginning" to "common", "spark_3" to "common",
    "awakening" to "common", "rising_spirit" to "common", "the_initiate" to "uncommon",
    "breaking_ground" to "uncommon", "early_ember" to "common",
    "week_warden" to "rare", "momentum" to "uncommon", "daily_ritual" to "rare",
    "iron_habit" to "epic", "steadfast" to "rare", "iron_will" to "epic",
    "unwavering" to "epic", "unbroken" to "legendary", "relentless" to "legendary",
    "eternal_flame" to "mythic",
    "wall_breaker" to "common", "first_stride" to "common", "solid_foundation" to "common",
    "iron_core" to "uncommon", "floor_is_mine" to "rare", "squat_standard" to "uncommon",
    "still_timber" to "uncommon", "steady_pulse" to "rare", "steel_resolve" to "epic",
    "gravity_defier" to "epic", "forged_in_fire" to "epic", "balance_master" to "epic",
    "force_of_nature" to "legendary", "limitless" to "legendary",
    "ten_quests" to "common", "quest_seeker" to "uncommon", "honest_effort" to "common",
    "half_century" to "rare", "the_finisher" to "epic", "centurion" to "legendary",
    "quest_master" to "mythic", "thousandfold" to "unique",
    "back_from_zero" to "rare", "second_wind" to "rare", "rise_again" to "epic",
    "phoenix" to "legendary", "dawn_patrol" to "common", "midnight_grinder" to "common",
    "measured_climb" to "rare",
    "the_outlier" to "uncommon", "trailblazer" to "uncommon", "vanguard" to "rare",
    "beyond_ordinary" to "epic", "ascendant" to "epic", "the_elite" to "legendary",
    "apex" to "mythic", "transcendent" to "mythic",
    "rift_sealer" to "rare", "rift_veteran" to "epic", "seasoned" to "rare",
    "the_faithful" to "rare", "veteran" to "epic", "timeless" to "legendary",
    "legacy" to "legendary",
    "beyond_limits" to "epic", "eclipse" to "mythic", "the_unyielding" to "mythic",
    "beyond_measure" to "unique", "singularity" to "unique", "absolute" to "unique",
)

/**
 * Individually crafted, scalable vector ornamental title frame rendered purely with Compose
 * `Canvas` draw calls and refined serif typography.
 *
 * - Locked titles render in muted graphite and understated silver-grey.
 * - Unlocked titles reveal their full rarity colours and layered craftsmanship.
 * - Equipped titles display a delicate cyan underline directly beneath the frame.
 * - Newly unlocked titles play a single refined diagonal metallic reflection (no continuous loop).
 */
@Composable
fun OrnamentalTitleFrame(
    name: String,
    rarity: String,
    frameId: String,
    unlocked: Boolean,
    size: TitleFrameSize,
    modifier: Modifier = Modifier,
    equipped: Boolean = false,
    showEquippedUnderline: Boolean = false,
    playSheen: Boolean = false,
    onSheenFinished: () -> Unit = {},
) {
    val palette = remember(rarity, frameId, unlocked) { TitleRarities.paletteFor(rarity, frameId, unlocked) }
    val spec = remember(frameId, rarity) { specFor(frameId, rarity) }
    val instant = reducedMotion()
    val sheen = remember(frameId, playSheen) { Animatable(if (playSheen && unlocked && !instant) -0.35f else 1.5f) }

    LaunchedEffect(playSheen, unlocked, instant) {
        if (playSheen && unlocked) {
            if (!instant) {
                sheen.snapTo(-0.35f)
                sheen.animateTo(1.35f, tween(durationMillis = 1050, easing = FastOutSlowInEasing))
            }
            onSheenFinished()
        }
    }

    val isLong = name.length > 14
    val fontSize = if (isLong) size.longFontSize else size.fontSize
    val compactOrnaments = size == TitleFrameSize.INLINE
    val showDouble = spec.doubleOutline && !compactOrnaments

    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .then(if (size == TitleFrameSize.GRID || size == TitleFrameSize.PREVIEW) Modifier.fillMaxWidth() else Modifier)
                .defaultMinSize(minHeight = size.minHeight)
                .then(if (size == TitleFrameSize.INLINE) Modifier.widthIn(min = 76.dp, max = 180.dp) else Modifier)
                .drawWithContent {
                    val strokePx = size.strokeDp.toPx()
                    val inset = when {
                        compactOrnaments -> strokePx * 2f
                        size == TitleFrameSize.GUIDE -> strokePx * 3.8f
                        else -> strokePx * 5f
                    }
                    val bounds = Rect(inset, inset * 0.85f, this.size.width - inset, this.size.height - inset * 0.85f)
                    val borderBrush = Brush.linearGradient(
                        colors = if (unlocked) {
                            listOf(palette.primary, palette.secondary, palette.primary)
                        } else {
                            listOf(palette.primary, palette.secondary, palette.primary)
                        },
                        start = Offset(bounds.left, bounds.top),
                        end = Offset(bounds.right, bounds.bottom),
                    )
                    val fillBrush = Brush.verticalGradient(
                        colors = if (unlocked) {
                            listOf(palette.fill.copy(alpha = 0.96f), RzColors.Void.copy(alpha = 0.96f))
                        } else {
                            listOf(palette.fill.copy(alpha = 0.72f), RzColors.Void.copy(alpha = 0.72f))
                        },
                        startY = bounds.top,
                        endY = bounds.bottom,
                    )

                    val outerPath = buildSilhouettePath(spec.silhouette, bounds, compactOrnaments)
                    drawPath(outerPath, brush = fillBrush)

                    // Subtle metallic reflection pass for newly unlocked titles (one-shot, stops cleanly).
                    val sheenPos = sheen.value
                    if (unlocked && sheenPos in -0.35f..1.35f) {
                        clipPath(outerPath) {
                            val sweepX = bounds.left + bounds.width * sheenPos
                            val band = bounds.width * 0.28f
                            drawRect(
                                brush = Brush.linearGradient(
                                    colors = listOf(Color.Transparent, Color.White.copy(alpha = 0.26f), Color.Transparent),
                                    start = Offset(sweepX - band, bounds.top),
                                    end = Offset(sweepX + band * 0.6f, bounds.bottom),
                                ),
                                topLeft = Offset(bounds.left, bounds.top),
                                size = Size(bounds.width, bounds.height),
                            )
                        }
                    }

                    // Primary crisp border
                    drawPath(
                        outerPath,
                        brush = borderBrush,
                        style = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Miter),
                    )

                    // Optional inner hairline / dashed filigree
                    if (showDouble || spec.innerDash && !compactOrnaments) {
                        val innerInset = strokePx * 3.2f
                        val innerBounds = Rect(
                            bounds.left + innerInset,
                            bounds.top + innerInset,
                            bounds.right - innerInset,
                            bounds.bottom - innerInset,
                        )
                        if (innerBounds.width > 12f && innerBounds.height > 8f) {
                            val innerPath = buildSilhouettePath(spec.silhouette, innerBounds, compact = true)
                            val dash = if (spec.innerDash) PathEffect.dashPathEffect(floatArrayOf(4f, 4f)) else null
                            drawPath(
                                innerPath,
                                color = palette.secondary.copy(alpha = if (unlocked) 0.68f else 0.45f),
                                style = Stroke(width = strokePx * 0.62f, pathEffect = dash, cap = StrokeCap.Round),
                            )
                        }
                    }

                    // Ornaments tailored to each frame's silhouette & rarity
                    val accent = palette.primary.copy(alpha = if (unlocked) 0.92f else 0.58f)
                    val subtle = palette.secondary.copy(alpha = if (unlocked) 0.72f else 0.42f)
                    if (!compactOrnaments) {
                        drawCorners(spec.corner, bounds, strokePx, accent, subtle)
                        drawSideOrnaments(spec.side, bounds, strokePx, accent, subtle)
                        drawCardinalOrnaments(spec.cardinal, bounds, strokePx, accent, subtle)
                    } else if (palette.tier >= 3 || spec.corner == CornerStyle.DIAMOND || spec.corner == CornerStyle.STAR) {
                        // Miniature corner sparkle on inline username badges for higher rarities
                        val d = strokePx * 2.2f
                        drawDiamond(Offset(bounds.left, bounds.center.y), d, accent)
                        drawDiamond(Offset(bounds.right, bounds.center.y), d, accent)
                    }

                    drawContent()
                }
                .padding(horizontal = size.horizontalPadding, vertical = size.verticalPadding),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = name,
                style = TextStyle(
                    fontFamily = FontFamily.Serif,
                    fontWeight = if (unlocked && palette.tier >= 5) FontWeight.Medium else FontWeight.Normal,
                    fontSize = fontSize,
                    lineHeight = size.lineHeight,
                    letterSpacing = if (compactOrnaments) 0.3.sp else 0.45.sp,
                ),
                color = palette.text,
                textAlign = TextAlign.Center,
                maxLines = size.maxLines,
                overflow = TextOverflow.Ellipsis,
            )
        }

        if (showEquippedUnderline && equipped && unlocked) {
            Spacer(Modifier.height(6.dp))
            Box(
                Modifier
                    .width(if (size == TitleFrameSize.PREVIEW) 48.dp else 30.dp)
                    .height(2.dp)
                    .drawWithContent {
                        drawRoundRect(
                            color = RzColors.Cyan,
                            cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx()),
                        )
                    },
            )
        }
    }
}

private fun buildSilhouettePath(style: Silhouette, b: Rect, compact: Boolean): Path {
    val p = Path()
    val w = b.width
    val h = b.height
    val c = minOf(h * 0.24f, w * 0.09f)
    when (style) {
        Silhouette.RECT, Silhouette.EXTENDED_RAILS, Silhouette.TWIN_PILLAR -> {
            p.addRect(b)
        }
        Silhouette.CHAMFERED, Silhouette.HEX_CUT -> {
            val cut = if (style == Silhouette.HEX_CUT) minOf(h * 0.46f, w * 0.14f) else c
            p.moveTo(b.left + cut, b.top)
            p.lineTo(b.right - cut, b.top)
            p.lineTo(b.right, b.top + if (style == Silhouette.HEX_CUT) h / 2f else cut)
            if (style != Silhouette.HEX_CUT) p.lineTo(b.right, b.bottom - cut)
            p.lineTo(b.right - cut, b.bottom)
            p.lineTo(b.left + cut, b.bottom)
            p.lineTo(b.left, b.bottom - if (style == Silhouette.HEX_CUT) h / 2f else cut)
            if (style != Silhouette.HEX_CUT) p.lineTo(b.left, b.top + cut)
            p.close()
        }
        Silhouette.STEPPED -> {
            val s = if (compact) c * 0.5f else c * 0.7f
            p.moveTo(b.left + s * 1.4f, b.top)
            p.lineTo(b.right - s * 1.4f, b.top)
            p.lineTo(b.right - s * 1.4f, b.top + s * 0.7f)
            p.lineTo(b.right - s * 0.6f, b.top + s * 0.7f)
            p.lineTo(b.right - s * 0.6f, b.top + s * 1.4f)
            p.lineTo(b.right, b.top + s * 1.4f)
            p.lineTo(b.right, b.bottom - s * 1.4f)
            p.lineTo(b.right - s * 0.6f, b.bottom - s * 1.4f)
            p.lineTo(b.right - s * 0.6f, b.bottom - s * 0.7f)
            p.lineTo(b.right - s * 1.4f, b.bottom - s * 0.7f)
            p.lineTo(b.right - s * 1.4f, b.bottom)
            p.lineTo(b.left + s * 1.4f, b.bottom)
            p.lineTo(b.left + s * 1.4f, b.bottom - s * 0.7f)
            p.lineTo(b.left + s * 0.6f, b.bottom - s * 0.7f)
            p.lineTo(b.left + s * 0.6f, b.bottom - s * 1.4f)
            p.lineTo(b.left, b.bottom - s * 1.4f)
            p.lineTo(b.left, b.top + s * 1.4f)
            p.lineTo(b.left + s * 0.6f, b.top + s * 1.4f)
            p.lineTo(b.left + s * 0.6f, b.top + s * 0.7f)
            p.lineTo(b.left + s * 1.4f, b.top + s * 0.7f)
            p.close()
        }
        Silhouette.CONCENTRIC_OVAL -> {
            p.addRoundRect(androidx.compose.ui.geometry.RoundRect(b, CornerRadius(h * 0.48f, h * 0.48f)))
        }
        Silhouette.DOUBLE_LOOP -> {
            p.addRoundRect(androidx.compose.ui.geometry.RoundRect(b, CornerRadius(h * 0.2f, h * 0.2f)))
        }
        Silhouette.SHIELD_BEVEL -> {
            val mid = h * 0.16f
            p.moveTo(b.left + c, b.top)
            p.lineTo(b.right - c, b.top)
            p.lineTo(b.right, b.top + mid)
            p.lineTo(b.right, b.bottom - mid * 1.4f)
            p.lineTo(b.right - c * 1.2f, b.bottom)
            p.lineTo(b.left + c * 1.2f, b.bottom)
            p.lineTo(b.left, b.bottom - mid * 1.4f)
            p.lineTo(b.left, b.top + mid)
            p.close()
        }
        Silhouette.LANCET_ARCH -> {
            val tip = minOf(h * 0.48f, w * 0.13f)
            p.moveTo(b.left + tip, b.top)
            p.lineTo(b.right - tip, b.top)
            p.quadraticTo(b.right - tip * 0.25f, b.top + h * 0.1f, b.right, b.center.y)
            p.quadraticTo(b.right - tip * 0.25f, b.bottom - h * 0.1f, b.right - tip, b.bottom)
            p.lineTo(b.left + tip, b.bottom)
            p.quadraticTo(b.left + tip * 0.25f, b.bottom - h * 0.1f, b.left, b.center.y)
            p.quadraticTo(b.left + tip * 0.25f, b.top + h * 0.1f, b.left + tip, b.top)
            p.close()
        }
        Silhouette.SCROLL_NOTCH -> {
            val r = c * 0.9f
            p.moveTo(b.left + r, b.top)
            p.lineTo(b.right - r, b.top)
            p.quadraticTo(b.right - r * 0.25f, b.top + r * 0.7f, b.right, b.top + r)
            p.lineTo(b.right, b.bottom - r)
            p.quadraticTo(b.right - r * 0.25f, b.bottom - r * 0.7f, b.right - r, b.bottom)
            p.lineTo(b.left + r, b.bottom)
            p.quadraticTo(b.left + r * 0.25f, b.bottom - r * 0.7f, b.left, b.bottom - r)
            p.lineTo(b.left, b.top + r)
            p.quadraticTo(b.left + r * 0.25f, b.top + r * 0.7f, b.left + r, b.top)
            p.close()
        }
        Silhouette.CRESTED -> {
            val peak = minOf(h * 0.15f, 7f)
            p.moveTo(b.left + c, b.top)
            p.lineTo(b.center.x - c * 1.4f, b.top)
            p.lineTo(b.center.x, b.top - peak)
            p.lineTo(b.center.x + c * 1.4f, b.top)
            p.lineTo(b.right - c, b.top)
            p.lineTo(b.right, b.top + c)
            p.lineTo(b.right, b.bottom - c)
            p.lineTo(b.right - c, b.bottom)
            p.lineTo(b.center.x + c * 1.2f, b.bottom)
            p.lineTo(b.center.x, b.bottom + peak * 0.7f)
            p.lineTo(b.center.x - c * 1.2f, b.bottom)
            p.lineTo(b.left + c, b.bottom)
            p.lineTo(b.left, b.bottom - c)
            p.lineTo(b.left, b.top + c)
            p.close()
        }
    }
    return p
}

private fun DrawScope.drawCorners(style: CornerStyle, b: Rect, s: Float, accent: Color, subtle: Color) {
    val corners = listOf(
        Offset(b.left, b.top) to Offset(1f, 1f),
        Offset(b.right, b.top) to Offset(-1f, 1f),
        Offset(b.left, b.bottom) to Offset(1f, -1f),
        Offset(b.right, b.bottom) to Offset(-1f, -1f),
    )
    val len = minOf(b.height * 0.24f, 12f)
    when (style) {
        CornerStyle.NONE -> Unit
        CornerStyle.DIAMOND -> {
            val d = s * 2.5f
            for ((c, dir) in corners) {
                drawDiamond(Offset(c.x + dir.x * d * 0.9f, c.y + dir.y * d * 0.9f), d, accent)
            }
        }
        CornerStyle.STAR -> {
            val r = s * 3.8f
            for ((c, _) in corners) drawFourPointStar(c, r, accent)
        }
        CornerStyle.BRACKET -> {
            for ((c, dir) in corners) {
                val p = Path().apply {
                    moveTo(c.x - dir.x * s * 1.8f, c.y + dir.y * (len * 0.75f))
                    lineTo(c.x - dir.x * s * 1.8f, c.y - dir.y * s * 1.8f)
                    lineTo(c.x + dir.x * (len * 0.95f), c.y - dir.y * s * 1.8f)
                }
                drawPath(p, color = accent, style = Stroke(width = s * 1.1f, cap = StrokeCap.Square))
            }
        }
        CornerStyle.RIVET -> {
            for ((c, dir) in corners) {
                drawCircle(color = accent, radius = s * 1.6f, center = Offset(c.x + dir.x * s * 4.5f, c.y + dir.y * s * 4.5f))
            }
        }
        CornerStyle.KNOT -> {
            val r = s * 2.6f
            for ((c, dir) in corners) {
                val center = Offset(c.x + dir.x * r * 0.6f, c.y + dir.y * r * 0.6f)
                drawCircle(color = subtle, radius = r, center = center, style = Stroke(width = s * 0.85f))
                drawCircle(color = accent, radius = r * 0.35f, center = center)
            }
        }
        CornerStyle.STEP_CUT -> {
            for ((c, dir) in corners) {
                drawLine(accent, Offset(c.x + dir.x * s * 4f, c.y + dir.y * s * 4f), Offset(c.x + dir.x * (len * 0.8f), c.y + dir.y * s * 4f), strokeWidth = s * 0.8f)
            }
        }
        CornerStyle.LEAF_CURL -> {
            for ((c, dir) in corners) {
                val p = Path().apply {
                    moveTo(c.x + dir.x * s * 2f, c.y + dir.y * (len * 0.7f))
                    quadraticTo(c.x + dir.x * s * 2f, c.y + dir.y * s * 2f, c.x + dir.x * (len * 0.7f), c.y + dir.y * s * 2f)
                }
                drawPath(p, accent, style = Stroke(width = s * 0.9f, cap = StrokeCap.Round))
            }
        }
        CornerStyle.SPEAR -> {
            for ((c, dir) in corners) {
                drawLine(accent, Offset(c.x - dir.x * s * 2.5f, c.y - dir.y * s * 2.5f), Offset(c.x + dir.x * s * 3.5f, c.y + dir.y * s * 3.5f), strokeWidth = s * 0.9f, cap = StrokeCap.Round)
            }
        }
        CornerStyle.CRESCENT -> {
            for ((c, dir) in corners) {
                drawCircle(accent, radius = s * 1.4f, center = Offset(c.x + dir.x * s * 5f, c.y + dir.y * s * 5f), style = Stroke(width = s * 0.75f))
            }
        }
        CornerStyle.RING -> {
            for ((c, dir) in corners) {
                drawCircle(accent, radius = s * 2.1f, center = Offset(c.x + dir.x * s * 2.8f, c.y + dir.y * s * 2.8f), style = Stroke(width = s * 0.8f))
            }
        }
        CornerStyle.INNER_TICK -> {
            for ((c, dir) in corners) {
                drawLine(subtle, Offset(c.x + dir.x * s * 3.5f, c.y + dir.y * s * 2f), Offset(c.x + dir.x * s * 3.5f, c.y + dir.y * s * 6f), strokeWidth = s * 0.75f)
            }
        }
    }
}

private fun DrawScope.drawSideOrnaments(side: SideOrnament, b: Rect, s: Float, accent: Color, subtle: Color) {
    val cy = b.center.y
    val h = b.height
    when (side) {
        SideOrnament.NONE -> Unit
        SideOrnament.LAUREL -> {
            // Symmetrical miniature laurel branches hugging the left & right edges.
            for (dir in listOf(-1f, 1f)) {
                val edgeX = if (dir < 0f) b.left else b.right
                for (i in -2..2) {
                    val y = cy + i * (h * 0.14f)
                    val x = edgeX + dir * (if (kotlin.math.abs(i) == 2) s * 0.8f else 0f)
                    val leaf = Path().apply {
                        moveTo(x, y)
                        quadraticTo(x + dir * s * 3.4f, y - s * 2.1f, x + dir * s * 4.4f, y - s * 0.3f)
                        quadraticTo(x + dir * s * 2.4f, y + s * 1.4f, x, y)
                    }
                    drawPath(leaf, color = if (i == 0) accent else subtle)
                }
            }
        }
        SideOrnament.CONCENTRIC_ARCS -> {
            for (dir in listOf(-1f, 1f)) {
                val edgeX = if (dir < 0f) b.left else b.right
                val rOuter = h * 0.39f
                val rInner = h * 0.28f
                val startAngle = if (dir < 0f) 115f else -65f
                val cxOuter = edgeX - dir * (rOuter - s * 4.2f)
                val cxInner = edgeX - dir * (rInner - s * 2.1f)
                drawArc(
                    color = accent,
                    startAngle = startAngle,
                    sweepAngle = 130f,
                    useCenter = false,
                    topLeft = Offset(cxOuter - rOuter, cy - rOuter),
                    size = Size(rOuter * 2f, rOuter * 2f),
                    style = Stroke(width = s * 0.78f, cap = StrokeCap.Round),
                )
                drawArc(
                    color = subtle,
                    startAngle = startAngle,
                    sweepAngle = 130f,
                    useCenter = false,
                    topLeft = Offset(cxInner - rInner, cy - rInner),
                    size = Size(rInner * 2f, rInner * 2f),
                    style = Stroke(width = s * 0.65f, cap = StrokeCap.Round),
                )
            }
        }
        SideOrnament.MOTION_LINES -> {
            for (dir in listOf(-1f, 1f)) {
                val x = if (dir < 0f) b.left else b.right
                listOf(-0.18f to 5.5f, 0f to 8f, 0.18f to 5.5f).forEach { (oy, len) ->
                    drawLine(
                        color = if (oy == 0f) accent else subtle,
                        start = Offset(x - dir * s * 2.5f, cy + h * oy),
                        end = Offset(x + dir * len * (s / 2f), cy + h * oy),
                        strokeWidth = s * 0.8f,
                        cap = StrokeCap.Round,
                    )
                }
            }
        }
        SideOrnament.DIAMOND_FLANK -> {
            drawDiamond(Offset(b.left, cy), s * 2.7f, accent)
            drawDiamond(Offset(b.right, cy), s * 2.7f, accent)
        }
        SideOrnament.PILLARS -> {
            for (dir in listOf(-1f, 1f)) {
                val x = if (dir < 0f) b.left + s * 4.5f else b.right - s * 4.5f
                drawLine(subtle, Offset(x, b.top + h * 0.22f), Offset(x, b.bottom - h * 0.22f), strokeWidth = s * 0.85f)
            }
        }
        SideOrnament.RAYS -> {
            for (dir in listOf(-1f, 1f)) {
                val x = if (dir < 0f) b.left else b.right
                for (deg in listOf(-25.0, 0.0, 25.0)) {
                    val rad = deg * PI / 180.0
                    val len = s * (if (deg == 0.0) 5.5f else 4f)
                    drawLine(accent, Offset(x, cy), Offset(x + dir * (cos(rad) * len).toFloat(), cy + (sin(rad) * len).toFloat()), strokeWidth = s * 0.75f, cap = StrokeCap.Round)
                }
            }
        }
        SideOrnament.CRESCENT_FLANK -> {
            for (dir in listOf(-1f, 1f)) {
                val x = if (dir < 0f) b.left + s * 2f else b.right - s * 2f
                drawArc(
                    accent,
                    startAngle = if (dir < 0f) 110f else -70f,
                    sweepAngle = 140f,
                    useCenter = false,
                    topLeft = Offset(x - s * 4f, cy - s * 4f),
                    size = Size(s * 8f, s * 8f),
                    style = Stroke(width = s * 0.85f, cap = StrokeCap.Round),
                )
            }
        }
        SideOrnament.WINGS -> {
            for (dir in listOf(-1f, 1f)) {
                val x = if (dir < 0f) b.left else b.right
                val p = Path().apply {
                    moveTo(x, cy - h * 0.22f)
                    lineTo(x + dir * s * 5.2f, cy - h * 0.08f)
                    lineTo(x + dir * s * 3.2f, cy + h * 0.06f)
                    lineTo(x + dir * s * 5f, cy + h * 0.16f)
                    lineTo(x, cy + h * 0.24f)
                }
                drawPath(p, accent, style = Stroke(width = s * 0.85f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
        SideOrnament.WAVE_CURVE -> {
            for (dir in listOf(-1f, 1f)) {
                val x = if (dir < 0f) b.left + s * 3f else b.right - s * 3f
                val p = Path().apply {
                    moveTo(x, cy - h * 0.24f)
                    quadraticTo(x + dir * s * 3.2f, cy - h * 0.1f, x, cy)
                    quadraticTo(x - dir * s * 3.2f, cy + h * 0.1f, x, cy + h * 0.24f)
                }
                drawPath(p, subtle, style = Stroke(width = s * 0.8f, cap = StrokeCap.Round))
            }
        }
        SideOrnament.HOURGLASS -> {
            for (dir in listOf(-1f, 1f)) {
                val x = if (dir < 0f) b.left + s * 5f else b.right - s * 5f
                drawLine(subtle, Offset(x - s * 2f, cy - s * 3f), Offset(x + s * 2f, cy + s * 3f), strokeWidth = s * 0.7f)
                drawLine(subtle, Offset(x + s * 2f, cy - s * 3f), Offset(x - s * 2f, cy + s * 3f), strokeWidth = s * 0.7f)
            }
        }
        SideOrnament.RIFT_CLASP -> {
            for (dir in listOf(-1f, 1f)) {
                val x = if (dir < 0f) b.left else b.right
                drawDiamond(Offset(x, cy), s * 3.3f, accent)
                drawDiamond(Offset(x, cy), s * 1.4f, RzColors.Void)
            }
        }
        SideOrnament.PULSE_TICK -> {
            for (dir in listOf(-1f, 1f)) {
                val x = if (dir < 0f) b.left + s * 1.5f else b.right - s * 1.5f
                val p = Path().apply {
                    moveTo(x, cy - h * 0.2f)
                    lineTo(x, cy - h * 0.07f)
                    lineTo(x + dir * s * 3f, cy)
                    lineTo(x - dir * s * 1.8f, cy + h * 0.07f)
                    lineTo(x, cy + h * 0.2f)
                }
                drawPath(p, accent, style = Stroke(width = s * 0.8f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
        SideOrnament.PATH_DOTS -> {
            for (dir in listOf(-1f, 1f)) {
                val x = if (dir < 0f) b.left else b.right
                listOf(-0.18f, 0f, 0.18f).forEach { oy ->
                    drawCircle(accent, radius = s * 1.1f, center = Offset(x, cy + h * oy))
                }
            }
        }
    }
}

private fun DrawScope.drawCardinalOrnaments(card: CardinalOrnament, b: Rect, s: Float, accent: Color, subtle: Color) {
    val cx = b.center.x
    when (card) {
        CardinalOrnament.NONE -> Unit
        CardinalOrnament.TALLY_MARKS -> {
            // Engraved fine tally marks along top & bottom edges (Ten Down signature).
            val spacing = s * 3.6f
            for (y in listOf(b.top, b.bottom)) {
                for (i in -2..2) {
                    val x = cx + i * spacing
                    drawLine(accent, Offset(x, y - s * 2.2f), Offset(x, y + s * 2.2f), strokeWidth = s * 0.85f, cap = StrokeCap.Round)
                }
            }
        }
        CardinalOrnament.FOUR_STARS -> {
            drawFourPointStar(Offset(cx, b.top), s * 4.4f, accent)
            drawFourPointStar(Offset(cx, b.bottom), s * 4.4f, accent)
        }
        CardinalOrnament.CENTER_DIAMOND -> {
            drawDiamond(Offset(cx, b.top), s * 2.4f, accent)
            drawDiamond(Offset(cx, b.bottom), s * 2.4f, accent)
        }
        CardinalOrnament.CHEVRON -> {
            val w = s * 5.2f
            val h = s * 2.8f
            val p = Path().apply {
                moveTo(cx - w, b.top + h * 0.4f)
                lineTo(cx, b.top - h)
                lineTo(cx + w, b.top + h * 0.4f)
            }
            drawPath(p, accent, style = Stroke(width = s * 0.95f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        CardinalOrnament.EMBER_DOTS -> {
            for (dx in listOf(-s * 5f, 0f, s * 5f)) {
                drawCircle(accent, radius = if (dx == 0f) s * 1.4f else s * 0.95f, center = Offset(cx + dx, b.top))
                drawCircle(subtle, radius = if (dx == 0f) s * 1.1f else s * 0.8f, center = Offset(cx + dx, b.bottom))
            }
        }
        CardinalOrnament.CROWN_PEAK -> {
            drawFourPointStar(Offset(cx, b.top - s * 2.2f), s * 4.2f, accent)
            drawDiamond(Offset(cx, b.bottom), s * 2.1f, subtle)
        }
        CardinalOrnament.ROMAN_TICKS -> {
            for (dx in listOf(-b.width * 0.24f, 0f, b.width * 0.24f)) {
                drawLine(subtle, Offset(cx + dx, b.top - s * 1.5f), Offset(cx + dx, b.top + s * 1.5f), strokeWidth = s * 0.85f)
                drawLine(subtle, Offset(cx + dx, b.bottom - s * 1.5f), Offset(cx + dx, b.bottom + s * 1.5f), strokeWidth = s * 0.85f)
            }
        }
        CardinalOrnament.SCALES -> {
            drawLine(accent, Offset(cx - s * 7f, b.top), Offset(cx + s * 7f, b.top), strokeWidth = s * 1.2f)
            drawDiamond(Offset(cx, b.top), s * 2.2f, accent)
            drawDiamond(Offset(cx, b.bottom), s * 1.8f, subtle)
        }
        CardinalOrnament.ECLIPSE_ARC -> {
            drawArc(
                accent,
                startAngle = 200f,
                sweepAngle = 140f,
                useCenter = false,
                topLeft = Offset(cx - s * 8f, b.top - s * 3.5f),
                size = Size(s * 16f, s * 8f),
                style = Stroke(width = s * 0.9f, cap = StrokeCap.Round),
            )
        }
        CardinalOrnament.GROUND_BAR -> {
            drawLine(accent, Offset(cx - b.width * 0.22f, b.bottom), Offset(cx + b.width * 0.22f, b.bottom), strokeWidth = s * 1.8f, cap = StrokeCap.Round)
        }
        CardinalOrnament.HALO -> {
            drawOval(
                accent,
                topLeft = Offset(cx - s * 10f, b.top - s * 4.2f),
                size = Size(s * 20f, s * 5.2f),
                style = Stroke(width = s * 0.8f),
            )
            drawFourPointStar(Offset(cx, b.bottom), s * 3.2f, accent)
        }
        CardinalOrnament.ANCHOR -> {
            drawLine(accent, Offset(cx - s * 5f, b.bottom), Offset(cx + s * 5f, b.bottom), strokeWidth = s * 1.1f, cap = StrokeCap.Round)
            drawCircle(accent, radius = s * 1.8f, center = Offset(cx, b.top), style = Stroke(width = s * 0.85f))
        }
        CardinalOrnament.COMPASS_TICKS -> {
            drawFourPointStar(Offset(cx, b.top), s * 3.2f, subtle)
            drawLine(subtle, Offset(cx, b.bottom - s * 2.5f), Offset(cx, b.bottom + s * 2.5f), strokeWidth = s * 0.85f)
        }
    }
}

private fun DrawScope.drawDiamond(center: Offset, radius: Float, color: Color) {
    val p = Path().apply {
        moveTo(center.x, center.y - radius)
        lineTo(center.x + radius * 0.82f, center.y)
        lineTo(center.x, center.y + radius)
        lineTo(center.x - radius * 0.82f, center.y)
        close()
    }
    drawPath(p, color = color)
}

private fun DrawScope.drawFourPointStar(center: Offset, radius: Float, color: Color) {
    val inner = radius * 0.28f
    val p = Path().apply {
        moveTo(center.x, center.y - radius)
        lineTo(center.x + inner, center.y - inner)
        lineTo(center.x + radius, center.y)
        lineTo(center.x + inner, center.y + inner)
        lineTo(center.x, center.y + radius)
        lineTo(center.x - inner, center.y + inner)
        lineTo(center.x - radius, center.y)
        lineTo(center.x - inner, center.y - inner)
        close()
    }
    drawPath(p, color = color)
}
