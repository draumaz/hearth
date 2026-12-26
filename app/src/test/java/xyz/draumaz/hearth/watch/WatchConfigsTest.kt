package xyz.draumaz.hearth.watch

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Test
import xyz.draumaz.hearth.data.Settings
import xyz.draumaz.hearth.ha.EntityState

class WatchConfigsTest {
    @Test fun chosenGlyphOverridesDefaultAndSurvivesReconnect() {
        val ids = listOf("switch.lamp", "switch.power", "cover.car", "lock.front")
        val settings = Settings(watchEntities = ids, entityIcons = mapOf(ids.first() to "lamp"))
        val entities = ids.associateWith { id ->
            EntityState(id, "off", buildJsonObject {
                put("device_class", if (id.startsWith("cover.")) "garage" else "outlet")
            })
        }
        val live = watchConfigOf(true, settings, entities)
        assertEquals(listOf("lamp", "outlet", "garage", null), live.selectedEntities.map { it.glyph })
        assertEquals("lamp", watchConfigOf(true, settings, emptyMap()).selectedEntities.first().glyph)
        val reset = watchConfigOf(true, settings.copy(entityIcons = emptyMap()), entities)
        assertEquals("outlet", reset.selectedEntities.first().glyph)
    }

    @Test fun onlyAdjustableDevicesReportLevels() {
        val light = EntityState("light.a", "on", buildJsonObject { put("brightness", 128) })
        assertEquals(50, light.watchState().levelPercent)
        assertEquals(0, light.copy(state = "off").watchLevel())
        assertEquals(null, light.copy(state = "unavailable").watchLevel())
        assertEquals(null, light.copy(entityId = "switch.a").watchLevel())
        assertEquals(null, light.copy(attributes = buildJsonObject {}).watchLevel())
        val fan = EntityState("fan.b", "on", buildJsonObject {
            put("percentage", 33)
            put("percentage_step", 33.333)
        })
        assertEquals(33, fan.watchState().levelPercent)
        assertEquals(3, fan.watchState().levelSteps)
        assertEquals(0, fan.copy(state = "off", attributes = buildJsonObject { put("supported_features", 1) }).watchLevel())
    }
}
