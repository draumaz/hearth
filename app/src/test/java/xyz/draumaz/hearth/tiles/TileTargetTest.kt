package xyz.draumaz.hearth.tiles

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlinx.serialization.json.JsonObject
import xyz.draumaz.hearth.ha.EntityState

class TileTargetTest {
    @Test fun staleSystemUiAndDefaultOffAreNotDeviceState() {
        for (id in listOf("light.a", "switch.b", "fan.c", "input_boolean.d")) {
            assertTrue(canToggleDirectly(id))
            assertNull(tileTarget(id, null, false))
            assertNull(tileTarget(id, null, true))
            assertNull(tileTarget(id, "light.previous", true))
            assertEquals(true, tileTarget(id, id, false))
            assertEquals(false, tileTarget(id, id, true))
        }
    }

    @Test fun cameraTilesOpenTheViewerAndNeverPredictASwitch() {
        val id = "camera.porch"
        assertTrue(EntityTileService.tileable(EntityState(id, "idle", JsonObject(emptyMap()))))
        assertTrue(opensCamera(id))
        assertFalse(opensCamera("switch.camera"))
        assertFalse(canToggleDirectly(id))
        for (live in listOf(null, id)) {
            assertNull(tileTarget(id, live, true))
            assertNull(tileTarget(id, live, false))
        }
    }

    @Test fun locksNeverUseGenericToggleOrPredictAnUnlock() {
        val door = "lock.front"
        assertFalse(canToggleDirectly(door))
        for (live in listOf(null, door)) {
            assertEquals(false, tileTarget(door, live, true))
            assertNull(tileTarget(door, live, false))
            assertNull(tileTarget(door, live, null))
        }
        assertFalse(canToggleDirectly("valve.water"))
        assertNull(tileTarget("valve.water", "valve.water", false))
    }
}
