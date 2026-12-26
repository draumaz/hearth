package xyz.draumaz.hearth.wear.tiles

import xyz.draumaz.hearth.wear.R

internal data class ScallopVariant(
    val filledId: String,
    val outlinedId: String,
    val filledRes: Int,
    val outlinedRes: Int,
    val spinDegrees: Float,
    @androidx.annotation.ColorRes val accent: Int,
    @androidx.annotation.ColorRes val outline: Int,
)

internal val SCALLOP_VARIANTS = listOf(
    ScallopVariant(
        "bg_scallop_0_f", "bg_scallop_0_o",
        R.drawable.bg_scallop_0_filled, R.drawable.bg_scallop_0_outlined,
        360f / 7f, R.color.control_honey, R.color.control_honey_outline,
    ),
    ScallopVariant(
        "bg_scallop_1_f", "bg_scallop_1_o",
        R.drawable.bg_scallop_1_filled, R.drawable.bg_scallop_1_outlined,
        90f, R.color.control_sky, R.color.control_sky_outline,
    ),
    ScallopVariant(
        "bg_scallop_2_f", "bg_scallop_2_o",
        R.drawable.bg_scallop_2_filled, R.drawable.bg_scallop_2_outlined,
        60f, R.color.control_rose, R.color.control_rose_outline,
    ),
    ScallopVariant(
        "bg_scallop_3_f", "bg_scallop_3_o",
        R.drawable.bg_scallop_3_filled, R.drawable.bg_scallop_3_outlined,
        90f, R.color.control_sage, R.color.control_sage_outline,
    ),
    ScallopVariant(
        "bg_scallop_4_f", "bg_scallop_4_o",
        R.drawable.bg_scallop_4_filled, R.drawable.bg_scallop_4_outlined,
        90f, R.color.control_lilac, R.color.control_lilac_outline,
    ),
    ScallopVariant(
        "bg_scallop_5_f", "bg_scallop_5_o",
        R.drawable.bg_scallop_5_filled, R.drawable.bg_scallop_5_outlined,
        120f, R.color.control_seaglass, R.color.control_seaglass_outline,
    ),
)
