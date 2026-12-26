package xyz.draumaz.hearth.wear.tiles

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.draumaz.hearth.shared.HaEntityConfig
import xyz.draumaz.hearth.shared.WatchConfig

class ControlGlyphsTest {
    @Test fun customChoiceWinsAndTriggersRedraw() {
        val old = HaEntityConfig("switch.patio", "Patio")
        val changed = old.copy(glyph = "fairy_lights")
        assertEquals("fairy_lights", changed.controlGlyph(false))
        assertEquals("fairy_lights", changed.controlGlyph(true))
        val before = WatchConfig(selectedEntities = listOf(old))
        assertTrue(before.copy(selectedEntities = listOf(changed)).controlsChangedSince(before))
    }

    @Test fun missingAndUnknownKeysFallBackToLiveLock() {
        val lock = HaEntityConfig("lock.front", "Front")
        assertEquals("lock", lock.controlGlyph(false))
        assertEquals("lock_open", lock.copy(glyph = "future").controlGlyph(true))
        assertEquals("key", lock.copy(glyph = "key").controlGlyph(true))
    }
}
