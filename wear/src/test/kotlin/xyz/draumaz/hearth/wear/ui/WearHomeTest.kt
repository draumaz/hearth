package xyz.draumaz.hearth.wear.ui

import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.draumaz.hearth.shared.CameraFrameMeta
import xyz.draumaz.hearth.shared.HaEntityConfig
import xyz.draumaz.hearth.shared.HaEntityState
import xyz.draumaz.hearth.shared.WatchConfig
import xyz.draumaz.hearth.wear.data.acceptsFrame
import xyz.draumaz.hearth.wear.relay.relayResult
import xyz.draumaz.hearth.wear.tiles.face
import xyz.draumaz.hearth.wear.tiles.clickId

class WearHomeTest {
    @Test fun lockTapIsBoundToTheDisplayedObservation() {
        val door = HaEntityConfig("lock.front", "Door")
        val shown = HaEntityState(door.entityId, "unlocked", lastUpdatedEpochMs = 120L)
        val id = door.clickId(shown)
        assertFalse(id == "toggle:lock.front")
        assertFalse(id == door.clickId(shown.copy(state = "locked")))
        assertFalse(id == door.clickId(shown.copy(lastUpdatedEpochMs = 121L)))
        assertEquals("unlocked", door.actionFor(shown).currentState)
        assertEquals(120L, door.actionFor(shown).observedLockUpdateMs)
        assertFalse(door.canRun(null))
        assertFalse(door.canRun(shown.copy(state = "jammed")))
    }

    @Test fun levelsSnapToFanSpeedsAndRespectEndpoints() {
        assertEquals(listOf(0, 33, 67, 100), listOf(-5f, 32f, 68f, 105f).map { snappedLevel(it, 3) })
        assertEquals(57, snappedLevel(56.7f, 100))
        val lamp = HaEntityConfig("light.a", "Lamp")
        val state = HaEntityState(lamp.entityId, "on", levelPercent = 57)
        assertEquals("57%", controlLabel(lamp, state))
        assertEquals("Off", controlLabel(lamp, state.copy(state = "off")))
    }

    @Test fun idleActionsRemainAvailableButUnknownSwitchesDoNot() {
        val scene = HaEntityConfig("scene.movie", "Movie")
        val light = HaEntityConfig("light.room", "Room")
        val idle = HaEntityState(scene.entityId, "unknown")
        assertEquals("Activate", controlLabel(scene, idle))
        assertTrue(scene.canRun(idle))
        assertFalse(scene.canRun(idle.copy(state = "unavailable")))
        assertFalse(light.canRun(idle.copy(entityId = light.entityId)))
        assertFalse(light.canRun(null))
        assertTrue(light.canRun(HaEntityState(light.entityId, "off")))
    }

    @Test fun transitionalStatesKeepTheDestinationIcon() {
        for ((id, state) in listOf("cover.garage" to "opening", "lock.front" to "unlocking")) {
            val control = HaEntityConfig(id, "Door")
            val moving = HaEntityState(id, state)
            assertFalse(control.canRun(moving))
            assertEquals(true, control.face(moving).active)
            assertEquals(state.replaceFirstChar { it.uppercaseChar() }, controlLabel(control, moving))
        }
    }

    @Test fun oldFramesAreHiddenAfterCameraChangeOrSignOut() {
        val config = WatchConfig(isHaConfigured = true, cameraEntityId = "camera.porch")
        val frame = CameraFrameMeta("camera.porch", 123L)
        assertTrue(config.acceptsFrame(frame))
        assertFalse(config.copy(cameraEntityId = "camera.yard").acceptsFrame(frame))
        assertFalse(config.copy(isHaConfigured = false).acceptsFrame(frame))
        assertFalse(config.copy(cameraEntityId = null).acceptsFrame(frame))
    }

    @Test(expected = CancellationException::class)
    fun relayDoesNotTreatCancellationAsOffline() {
        relayResult<Unit> { throw CancellationException() }
    }
}
