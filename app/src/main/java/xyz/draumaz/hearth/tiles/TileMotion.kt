package xyz.draumaz.hearth.tiles

import android.service.quicksettings.Tile
import androidx.annotation.DrawableRes
import xyz.draumaz.hearth.R
import xyz.draumaz.hearth.ha.EntityState
import xyz.draumaz.hearth.ui.components.entityGlyphIcon
import xyz.draumaz.hearth.ui.components.icon
import xyz.draumaz.hearth.ui.components.isDoor

/** SystemUI owns playback. Supply a complete transition in one tile update. */
internal enum class TileMotion(
    @DrawableRes private val off: Int,
    @DrawableRes private val on: Int,
    @DrawableRes private val turningOff: Int,
    @DrawableRes private val turningOn: Int,
) {
    Door(R.drawable.qs_door_off, R.drawable.qs_door_on, R.drawable.qs_door_off_motion, R.drawable.qs_door_on_motion),
    Bulb(R.drawable.qs_bulb_off, R.drawable.qs_bulb_on, R.drawable.qs_bulb_off_motion, R.drawable.qs_bulb_on_motion),
    Lamp(R.drawable.qs_lamp_off, R.drawable.qs_lamp_on, R.drawable.qs_lamp_off_motion, R.drawable.qs_lamp_on_motion),
    Fairy(R.drawable.qs_fairy_off, R.drawable.qs_fairy_on, R.drawable.qs_fairy_off_motion, R.drawable.qs_fairy_on_motion);

    @DrawableRes
    fun drawable(active: Boolean, animate: Boolean): Int = when {
        animate -> if (active) turningOn else turningOff
        else -> if (active) on else off
    }

    companion object {
        // Resolve the glyph first. A switch may represent a lamp, and a light may have a
        // completely unrelated custom icon. Never guess from the entity's name.
        fun of(entity: EntityState, glyph: String?): TileMotion? {
            val icon = entity.icon(glyph)
            return when {
                icon.isDoor -> Door
                icon == entityGlyphIcon("fairy_lights") -> Fairy
                icon == entityGlyphIcon("lamp") -> Lamp
                icon == entityGlyphIcon("lightbulb") -> Bulb
                else -> null
            }
        }
    }
}

internal data class TileFace(
    val entityId: String,
    val glyph: String?,
    val motion: TileMotion?,
    val state: Int,
) {
    fun transitionsFrom(previous: TileFace?): Boolean =
        motion != null && previous != null && previous.entityId == entityId &&
            previous.glyph == glyph && previous.motion == motion &&
            previous.state != Tile.STATE_UNAVAILABLE && state != Tile.STATE_UNAVAILABLE &&
            state != previous.state
}
