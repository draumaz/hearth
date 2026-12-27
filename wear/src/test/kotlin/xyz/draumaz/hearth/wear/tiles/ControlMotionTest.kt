package xyz.draumaz.hearth.wear.tiles

import org.junit.Assert.assertEquals
import org.junit.Test
import xyz.draumaz.hearth.shared.HaEntityConfig
import xyz.draumaz.hearth.shared.HaEntityState

class ControlMotionTest {
    @Test fun tapsAndExternalChangesPlayOnceInBothDirections() {
        for (key in listOf("lightbulb", "door", "lamp", "fairy_lights")) {
            val off = ControlFace("switch.room", key, false)
            val on = off.copy(active = true)
            assertEquals("${key}_off", off.resource(null, false, true))
            assertEquals("${key}_on_motion", on.resource(null, true, true))
            assertEquals("${key}_on", on.resource(on, false, true))
            assertEquals("${key}_off_motion", off.resource(on, false, true))
            assertEquals("${key}_on_motion", on.resource(off, false, true))
            assertEquals("${key}_off", off.resource(on, true, false))
        }
    }

    @Test fun lockTapsKeepTheShownDoorUntilThePhoneReportsMovement() {
        val lock = HaEntityConfig("lock.front", "Front", glyph = "door")
        fun face(state: String) = lock.face(HaEntityState(lock.entityId, state))
        val locked = face("locked")
        val unlocked = face("unlocked")
        assertEquals("door_off", locked.resource(null, true, true))
        assertEquals("door_off", locked.resource(locked, true, true))
        assertEquals("door_on_motion", face("unlocking").resource(locked, false, true))
        assertEquals("door_on", unlocked.resource(face("unlocking"), false, true))
        assertEquals("door_on", unlocked.resource(unlocked, true, true))
        assertEquals("door_off_motion", locked.resource(unlocked, false, true))
        assertEquals("door_off", locked.resource(unlocked, false, false))
    }

    @Test fun motionMatchesTheSelectedIconAndOnlyKnownStateChanges() {
        val config = HaEntityConfig("light.room", "Room")
        val state = HaEntityState(config.entityId, "on")
        val on = config.face(state)
        val unknown = config.face(state.copy(state = "unavailable"))
        assertEquals("lightbulb", unknown.resource(on, false, true))
        assertEquals("lightbulb_on", on.resource(unknown, false, true))
        assertEquals("lightbulb_on", on.resource(on.copy(glyph = "lamp", active = false), false, true))
        assertEquals("lightbulb_on", on.resource(on.copy(entityId = "light.other", active = false), false, true))
        assertEquals("star", config.copy(glyph = "star").face(state).resource(on, true, true))
        val scene = HaEntityConfig("scene.bedtime", "Bedtime", glyph = "lamp")
        assertEquals("lamp", scene.face(null).resource(null, true, true))
    }
}
