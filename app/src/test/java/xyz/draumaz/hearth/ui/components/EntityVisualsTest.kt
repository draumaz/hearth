package xyz.draumaz.hearth.ui.components

import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import xyz.draumaz.hearth.ha.EntityState
import xyz.draumaz.hearth.ha.HaSocket

class EntityVisualsTest {
    private fun entity(id: String, state: String = "off") =
        EntityState.fromJson(
            HaSocket.HaJson.parseToJsonElement("""{"entity_id":"$id","state":"$state","attributes":{}}""") as JsonObject,
        )!!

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
