package xyz.draumaz.hearth.tiles

import android.service.quicksettings.Tile
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.draumaz.hearth.ha.EntityState

class TileMotionTest {
    private val light = EntityState("light.fairy_lights", "off", JsonObject(emptyMap()))
    private val switch = light.copy(entityId = "switch.lamp")
    private val lock = light.copy(entityId = "lock.door", state = "locked")

    @Test
    fun fairyLightsAreOptInEvenForAnEntityNamedFairyLights() {
        assertEquals(TileMotion.Bulb, TileMotion.of(light, null))
        assertEquals(TileMotion.Fairy, TileMotion.of(light, "fairy_lights"))
        assertEquals(TileMotion.Fairy, TileMotion.of(switch, "fairy_lights"))
        assertNull(TileMotion.of(light, "sparkles"))
    }

    @Test
    fun resolvedIconWinsOverDomain() {
        assertEquals(TileMotion.Door, TileMotion.of(lock, "door"))
        assertEquals(TileMotion.Door, TileMotion.of(light, "door"))
        assertEquals(TileMotion.Lamp, TileMotion.of(switch, "lamp"))
        assertEquals(TileMotion.Lamp, TileMotion.of(light, "lamp"))
        assertEquals(TileMotion.Bulb, TileMotion.of(light, "lightbulb"))
        assertNull(TileMotion.of(lock, null))
        assertNull(TileMotion.of(switch, null))
    }

    @Test
    fun animateOnlyStateChangesForTheSameAvailableBinding() {
        val off = TileFace(light.entityId, "lamp", TileMotion.Lamp, Tile.STATE_INACTIVE)
        val on = off.copy(state = Tile.STATE_ACTIVE)
        val unknown = off.copy(state = Tile.STATE_UNAVAILABLE)
        assertTrue(on.transitionsFrom(off))
        assertTrue(off.transitionsFrom(on))
        assertFalse(on.transitionsFrom(null))
        assertFalse(on.transitionsFrom(on))
        assertFalse(on.transitionsFrom(unknown))
        assertFalse(unknown.transitionsFrom(on))
        assertFalse(on.transitionsFrom(off.copy(entityId = switch.entityId)))
        assertFalse(on.transitionsFrom(off.copy(glyph = "lightbulb")))
        assertFalse(on.copy(motion = null).transitionsFrom(off.copy(motion = null)))
    }
}
