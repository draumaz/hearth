package xyz.draumaz.hearth.wear.tiles

import xyz.draumaz.hearth.shared.HaEntityConfig
import xyz.draumaz.hearth.shared.HaEntityState
import xyz.draumaz.hearth.wear.R

internal data class MotionFrames(val still: Int, val animation: Int)

internal val motionFrames = mapOf(
    "door_on" to MotionFrames(R.drawable.wear_door_on, R.drawable.wear_door_on_motion),
    "door_off" to MotionFrames(R.drawable.wear_door_off, R.drawable.wear_door_off_motion),
    "lightbulb_on" to MotionFrames(R.drawable.wear_bulb_on, R.drawable.wear_bulb_on_motion),
    "lightbulb_off" to MotionFrames(R.drawable.wear_bulb_off, R.drawable.wear_bulb_off_motion),
    "lamp_on" to MotionFrames(R.drawable.wear_lamp_on, R.drawable.wear_lamp_on_motion),
    "lamp_off" to MotionFrames(R.drawable.wear_lamp_off, R.drawable.wear_lamp_off_motion),
    "fairy_lights_on" to MotionFrames(R.drawable.wear_fairy_on, R.drawable.wear_fairy_on_motion),
    "fairy_lights_off" to MotionFrames(R.drawable.wear_fairy_off, R.drawable.wear_fairy_off_motion),
)

internal data class ControlFace(val entityId: String, val glyph: String, val active: Boolean?) {
    fun resource(previous: ControlFace?, tapped: Boolean, allowMotion: Boolean): String {
        if (active == null) return glyph
        val id = glyph + if (active) "_on" else "_off"
        if (id !in motionFrames) return glyph
        // A phone confirmation of the optimistic state must not replay the tap.
        val changed = previous != null && previous.entityId == entityId && previous.glyph == glyph &&
            previous.active != null && previous.active != active
        // The scallop acknowledges a lock tap immediately. Swing the door only on a reported change.
        val animateTap = tapped && !entityId.startsWith("lock.")
        return if (allowMotion && (animateTap || changed)) "${id}_motion" else id
    }
}

internal fun HaEntityConfig.face(state: HaEntityState?): ControlFace {
    val active = when {
        isMomentary || state == null || state.isUnavailable -> null
        state.state == "opening" || state.state == "unlocking" -> true
        else -> state.isOn
    }
    return ControlFace(entityId, controlGlyph(active == true), active)
}

internal const val CLICK_TOGGLE_PREFIX = "toggle:"

internal fun HaEntityConfig.clickId(shown: HaEntityState?): String {
    val prefix = "$CLICK_TOGGLE_PREFIX$entityId"
    return if (domain == "lock") "$prefix:${shown?.state}:${shown?.lastUpdatedEpochMs}" else prefix
}
