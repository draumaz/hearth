package xyz.draumaz.hearth.widgets

import xyz.draumaz.hearth.R
import xyz.draumaz.hearth.data.Settings
import xyz.draumaz.hearth.ha.EntityState
import xyz.draumaz.hearth.watch.WatchTileMax
import xyz.draumaz.hearth.watch.watchable
import kotlin.math.ceil
import kotlin.math.min

/**
 * The home screen widgets' choices and layout, kept free of Android so they can be tested.
 * They follow the watch's tiles: the same entities can go on either, with the same defaults.
 */

/** The controls widget shows at most as many buttons as the watch's tile. */
const val WidgetButtonsMax = WatchTileMax

/** The widget's buttons: the user's own pick, or else the first controllable favourites. */
fun widgetEntityIds(settings: Settings?): List<String> =
    settings?.widgetEntities
        ?: settings?.pinned.orEmpty().filter(::watchable).take(WidgetButtonsMax)

/** The widget's camera: the user's pick, or else the first camera on Home. */
fun widgetCameraId(settings: Settings?, entities: Map<String, EntityState>): String? =
    settings?.widgetCamera?.takeIf { it in entities || entities.isEmpty() }
        ?: settings?.cameras?.firstOrNull { it in entities || entities.isEmpty() }
        ?: entities.values.filter { it.domain == "camera" }.minByOrNull { it.name }?.entityId

/**
 * How [count] buttons sit in a widget: [rows] holds each row's count, [columns] the widest.
 * [stagger] is the watch's two-button diagonal (one low, one high), used where there's height
 * to spare for it.
 */
data class WidgetGrid(val rows: List<Int>, val columns: Int, val stagger: Boolean = false)

/**
 * The watch's tile is round, so it has a fixed arrangement per count; a widget is any shape the
 * user drags it to, so this picks the row count that makes the buttons largest (more columns on
 * a tie, as the watch prefers wide rows), then shares the buttons out evenly, fuller rows first.
 */
fun widgetGrid(count: Int, widthDp: Float, heightDp: Float): WidgetGrid {
    if (count <= 0) return WidgetGrid(emptyList(), 0)
    val w = widthDp.coerceAtLeast(1f)
    val h = heightDp.coerceAtLeast(1f)
    var bestRows = 1
    var bestSize = -1f
    for (rows in 1..count) {
        val columns = ceil(count / rows.toFloat()).toInt()
        // A row count that leaves the same columns as a smaller one only adds empty rows.
        if (rows > 1 && ceil(count / (rows - 1f)).toInt() == columns) continue
        val size = min(w / columns, h / rows)
        if (size > bestSize + 0.01f) {
            bestSize = size
            bestRows = rows
        }
    }
    val base = count / bestRows
    val extra = count % bestRows
    val rows = List(bestRows) { i -> base + if (i < extra) 1 else 0 }
    val columns = rows.max()
    // Two side by side in a box with height to spare: one dips, the other rises, as on the watch.
    val stagger = count == 2 && bestRows == 1 && h >= w / 2 * 1.15f
    return WidgetGrid(rows, columns, stagger)
}

/** The watch tile's glyph for an entity, from the same set, so the two look alike. */
fun widgetGlyph(domain: String, on: Boolean): Int = when (domain.lowercase()) {
    "light" -> R.drawable.widget_glyph_light
    "fan" -> R.drawable.widget_glyph_fan
    "lock" -> if (on) R.drawable.widget_glyph_lock_open else R.drawable.widget_glyph_lock_closed
    "cover" -> R.drawable.widget_glyph_cover
    "script" -> R.drawable.widget_glyph_script
    "scene" -> R.drawable.widget_glyph_scene
    "button", "input_button" -> R.drawable.widget_glyph_button
    else -> R.drawable.widget_glyph_switch
}

/** The watch's six scallops (7, 9, 12, 6, 10 and 8 lobes), one per slot in turn. */
val WidgetScallops: List<Pair<Int, Int>> = listOf(
    R.drawable.widget_scallop_0_filled to R.drawable.widget_scallop_0_outlined,
    R.drawable.widget_scallop_1_filled to R.drawable.widget_scallop_1_outlined,
    R.drawable.widget_scallop_2_filled to R.drawable.widget_scallop_2_outlined,
    R.drawable.widget_scallop_3_filled to R.drawable.widget_scallop_3_outlined,
    R.drawable.widget_scallop_4_filled to R.drawable.widget_scallop_4_outlined,
    R.drawable.widget_scallop_5_filled to R.drawable.widget_scallop_5_outlined,
)
