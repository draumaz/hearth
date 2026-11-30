package xyz.draumaz.hearth.ha

import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PtzTest {
    private fun entity(id: String, name: String) = EntityState.fromJson(
        HaSocket.HaJson.parseToJsonElement(
            """{"entity_id":"$id","state":"unknown","last_changed":"2026-11-29T10:00:00+00:00",
               "last_updated":"2026-11-29T10:00:00+00:00","attributes":{"friendly_name":"$name"}}"""
        ) as JsonObject
    )!!

    @Test
    fun readsDirectionsFromButtonNames() {
        assertEquals(PtzMove.Left, classify("front_ptz_left Front PTZ left"))
        assertEquals(PtzMove.Up, classify("camera_move_up Camera Move up"))
        assertEquals(PtzMove.ZoomIn, classify("cam_ptz_zoom_in Cam PTZ zoom in"))
        assertEquals(PtzMove.Home, classify("cam_ptz_home Cam PTZ home"))
        // Whole words only, and not things that merely mention a direction.
        assertNull(classify("cam_backup Cam backup"))
        assertNull(classify("cam_volume_up Cam volume up"))
        assertNull(classify("cam_reboot Cam reboot"))
    }

    @Test
    fun prefersTheCamerasOwnButtons() {
        val cam = entity("camera.porch", "Porch")
        val left = entity("button.porch_move_left", "Porch Move left")
        val right = entity("button.porch_move_right", "Porch Move right")
        val elsewhere = entity("button.garage_move_up", "Garage Move up")
        val registry = Registry(
            entityDevice = mapOf(cam.entityId to "d1", left.entityId to "d1", right.entityId to "d1", elsewhere.entityId to "d2"),
            entityPlatform = mapOf(cam.entityId to "onvif"),
        )
        val ptz = ptzFor(cam.entityId, registry, listOf(cam, left, right, elsewhere).associateBy { it.entityId })!!
        assertEquals(setOf(PtzMove.Left, PtzMove.Right), ptz.moves.keys)
        assertEquals("button.porch_move_left", ptz[PtzMove.Left]!!.entityId)
    }

    @Test
    fun fallsBackToTheIntegrationsService() {
        val cam = entity("camera.hall", "Hall")
        val onvif = ptzFor(cam.entityId, Registry(entityPlatform = mapOf(cam.entityId to "onvif")), mapOf(cam.entityId to cam))!!
        assertEquals("onvif", onvif[PtzMove.ZoomIn]!!.domain)
        assertEquals("\"DOWN\"", onvif[PtzMove.Down]!!.data["tilt"].toString())
        assertNull(ptzFor(cam.entityId, Registry(entityPlatform = mapOf(cam.entityId to "generic")), mapOf(cam.entityId to cam)))
    }
}
