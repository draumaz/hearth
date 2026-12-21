package xyz.draumaz.hearth.ui.components

import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import xyz.draumaz.hearth.ha.EntityState
import xyz.draumaz.hearth.ha.HaSocket

class EntityVisualsTest {
    private fun entity(id: String, state: String = "off", attrs: String = "{}") =
        EntityState.fromJson(
            HaSocket.HaJson.parseToJsonElement("""{"entity_id":"$id","state":"$state","attributes":$attrs}""") as JsonObject,
        )!!

    @Test
    fun compactStateLabelDropsRedundantPrefixes() {
        val lamp = entity("light.lamp", "on", """{"brightness":255}""")
        assertEquals("On · 100%", lamp.stateLabel())
        assertEquals("100%", lamp.compactStateLabel())

        val lampOff = entity("light.lamp", "off")
        assertEquals("Off", lampOff.compactStateLabel())

        val fan = entity("fan.desk", "on", """{"percentage":60}""")
        assertEquals("On · 60%", fan.stateLabel())
        assertEquals("60%", fan.compactStateLabel())

        val blind = entity("cover.blind", "open", """{"current_position":45}""")
        assertEquals("Open · 45%", blind.stateLabel())
        assertEquals("45%", blind.compactStateLabel())

        val climate = entity("climate.room", "heat", """{"hvac_action":"heating","temperature":21.5}""")
        assertEquals("Heating · 21.5°", climate.stateLabel())
        assertEquals("21.5°", climate.compactStateLabel())

        val media = entity("media_player.speaker", "playing", """{"media_title":"Track"}""")
        assertEquals("Playing · Track", media.stateLabel())
        assertEquals("Track", media.compactStateLabel())
    }

    @Test
    fun glyphKeysAreUnique() {
        val keys = EntityGlyphs.map { it.key }
        assertEquals(keys.size, keys.toSet().size)
    }

    @Test
    fun customGlyphOverridesDefaultAndFallsBackWhenUnknown() {
        val light = entity("light.desk", "on")
        val lamp = entityGlyphIcon("lamp")!!
        assertNotEquals(light.defaultIcon(), lamp)
        assertEquals(lamp, light.icon("lamp"))
        assertEquals(lamp, light.icon(mapOf("light.desk" to "lamp")))
        assertEquals(light.defaultIcon(), light.icon(null as String?))
        assertEquals(light.defaultIcon(), light.icon("nonexistent_glyph"))
        assertNull(entityGlyphIcon("nonexistent_glyph"))
    }
}
