package xyz.draumaz.hearth.ui.components

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.draumaz.hearth.ha.EntityState

class DoorIconTest {
    private val lock = EntityState("lock.entry", "locked", JsonObject(emptyMap()))
    private val cover = EntityState("cover.entry", "open", buildJsonObject { put("device_class", "door") })

    @Test
    fun followsTheResolvedGlyph() {
        assertFalse(lock.icon().isDoor)
        assertTrue(lock.icon("door").isDoor)
        assertTrue(cover.icon().isDoor)
        assertFalse(cover.icon("garage").isDoor)
    }

    @Test
    fun followsLockPredictionsAndRollbacks() {
        assertFalse(lock.doorOpen)
        assertTrue(lock.copy(state = "unlocking", optimistic = true).doorOpen)
        assertTrue(lock.copy(state = "unlocked").doorOpen)
        assertFalse(lock.copy(state = "locking", optimistic = true).doorOpen)
        assertTrue(lock.copy(state = "unlocked").doorOpen)
    }

    @Test
    fun closingCoverSwingsShutWhileStillActive() {
        assertTrue(cover.copy(state = "opening").doorOpen)
        assertTrue(cover.doorOpen)
        val closing = cover.copy(state = "closing")
        assertTrue(closing.isActive)
        assertFalse(closing.doorOpen)
        assertFalse(cover.copy(state = "closed").doorOpen)
    }

    @Test
    fun otherEntitiesFollowActivity() {
        val sensor = EntityState("binary_sensor.entry", "on", JsonObject(emptyMap()))
        assertTrue(sensor.doorOpen)
        assertFalse(sensor.copy(state = "off").doorOpen)
    }
}
