package xyz.draumaz.hearth.ha

import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.draumaz.hearth.ui.components.stateLabel

class ModelsTest {
    private fun state(json: String) =
        EntityState.fromJson(HaSocket.HaJson.parseToJsonElement(json) as JsonObject)!!

    @Test
    fun websocketUrlFollowsTheScheme() {
        assertEquals("ws://192.168.1.5:8123/api/websocket", HaSocket.websocketUrl("http://192.168.1.5:8123/"))
        assertEquals("wss://home.example.org/api/websocket", HaSocket.websocketUrl("https://home.example.org"))
        // A bare host is assumed to be plain http on the LAN.
        assertEquals("ws://homeassistant.local:8123/api/websocket", HaSocket.websocketUrl("homeassistant.local:8123"))
    }

    @Test
    fun parsesALightWithBrightnessAndColour() {
        val light = state(
            """{"entity_id":"light.desk","state":"on","last_changed":"2026-11-29T10:00:00+00:00",
               "last_updated":"2026-11-29T10:00:01+00:00",
               "attributes":{"friendly_name":"Desk lamp","brightness":128,"rgb_color":[255,128,0],
               "supported_color_modes":["color_temp","hs"]}}"""
        )
        assertEquals(EntityKind.Light, light.kind)
        assertEquals("Desk lamp", light.name)
        assertEquals(128 / 255f, light.brightness!!, 0.001f)
        assertEquals(0xFF8000, light.rgb)
        assertTrue(light.supportsBrightness && light.supportsColorTemp && light.supportsColor)
        assertTrue(light.isActive)
        assertEquals("On · 50%", light.stateLabel())
        assertEquals("2026-11-29T10:00:01+00:00", light.lastUpdated)
    }

    @Test
    fun anOnOffLightCantDim() {
        val light = state("""{"entity_id":"light.hall","state":"off","attributes":{"supported_color_modes":["onoff"]}}""")
        assertFalse(light.supportsBrightness)
        assertNull(light.brightness)
        assertEquals("Hall", light.name) // falls back to the object id
        assertEquals("Off", light.stateLabel())
    }

    @Test
    fun kindsDecideWhatATapDoes() {
        assertTrue(EntityKind.of("switch").tapActs)
        assertTrue(EntityKind.of("scene").tapActs)
        assertFalse(EntityKind.of("climate").tapActs)
        assertFalse(EntityKind.of("sensor").tapActs)
        assertEquals(EntityKind.Sensor, EntityKind.of("binary_sensor"))
    }

    @Test
    fun labelsReadNaturally() {
        assertEquals("Heat · 21.5°", state("""{"entity_id":"climate.lr","state":"heat","attributes":{"temperature":21.5}}""").stateLabel())
        assertEquals("21.3°C", state("""{"entity_id":"sensor.t","state":"21.3","attributes":{"unit_of_measurement":"°C"}}""").stateLabel())
        assertEquals("412 W", state("""{"entity_id":"sensor.p","state":"412","attributes":{"unit_of_measurement":"W"}}""").stateLabel())
        assertEquals("Open", state("""{"entity_id":"binary_sensor.door","state":"on","attributes":{"device_class":"door"}}""").stateLabel())
        assertEquals("Unavailable", state("""{"entity_id":"switch.x","state":"unavailable","attributes":{}}""").stateLabel())
    }
}
