package xyz.draumaz.hearth.wear.tiles

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import xyz.draumaz.hearth.shared.WatchConfig

internal fun WatchConfig.controlsChangedSince(previous: WatchConfig): Boolean =
    isHaConfigured != previous.isHaConfigured || selectedEntities != previous.selectedEntities

internal data class ControlSlot(val x: Float, val y: Float, val size: Float, val target: Float)

internal fun controlsGrid(count: Int, width: Int, height: Int): List<ControlSlot> {
    val diameter = minOf(width, height).takeIf { it > 0 } ?: 192
    val scale = diameter / 192f
    // Angles run clockwise from the right edge. Keep the phone's reading order,
    // even when the cluster leans to one side. The sixth layout fills the centre.
    val (baseSize, angles) = when (count) {
        1 -> 132 to listOf(null)
        2 -> 92 to listOf(162, -18)
        3 -> 86 to listOf(218, -22, 98)
        4 -> 76 to listOf(218, -52, 128, 38)
        5 -> 68 to listOf(-84, 204, -12, 132, 60)
        6 -> 62 to listOf(-89, 199, null, -17, 127, 55)
        else -> error("Expected one to six controls")
    }
    val size = baseSize * scale
    val radius = 94 * scale - size / 2
    val centres = angles.map { angle ->
        if (angle == null) 0f to 0f else {
            val radians = Math.toRadians(angle.toDouble())
            radius * cos(radians).toFloat() to radius * sin(radians).toFloat()
        }
    }
    // ProtoLayout hit regions are rectangles. Trim their transparent corners
    // where neighbouring scallops interlock, leaving room for pixel rounding.
    return centres.mapIndexed { index, (x, y) ->
        var target = size
        centres.forEachIndexed { other, (cx, cy) ->
            if (index != other) target = minOf(target, maxOf(abs(cx - x), abs(cy - y)) - 1f)
        }
        ControlSlot(x, y, size, floor(target))
    }
}
