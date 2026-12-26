package xyz.draumaz.hearth.wear.tiles

import kotlin.math.abs
import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.draumaz.hearth.shared.HaEntityConfig
import xyz.draumaz.hearth.shared.WatchConfig

class ControlsGridTest {
    @Test fun buttonsFitRoundDisplays() {
        for (diameter in listOf(160, 180, 192, 216, 240)) {
            for (count in 1..6) {
                val grid = controlsGrid(count, diameter, diameter)
                assertEquals(count, grid.size)
                grid.forEachIndexed { index, slot ->
                    val label = "$count on $diameter dp, button $index"
                    assertTrue(label, hypot(slot.x, slot.y) + slot.size / 2 <= diameter / 2f - 1)
                    assertTrue(label, slot.target >= if (diameter >= 192) 48f else 40f)
                    for (other in grid.take(index)) {
                        val dx = abs(slot.x - other.x)
                        val dy = abs(slot.y - other.y)
                        assertTrue(label, hypot(dx, dy) >= (slot.size + other.size) / 2)
                        assertTrue(label, maxOf(dx, dy) >= (slot.target + other.target) / 2 + 1)
                    }
                }
            }
        }
    }

    @Test fun pixelWatchAndMissingDimensions() {
        assertEquals(controlsGrid(3, 192, 192), controlsGrid(3, 0, 0))
        val previous = listOf(96, 86, 58, 68, 55, 55)
        previous.forEachIndexed { index, size ->
            assertTrue(controlsGrid(index + 1, 192, 192).all { it.size > size })
        }
    }

    @Test fun selectionChangesNeedRedrawEvenWithIdenticalStates() {
        val buttons = (1..6).map { HaEntityConfig("light.$it", "Light $it") }
        val initial = WatchConfig(isHaConfigured = true, selectedEntities = buttons.take(2))
        assertTrue(initial.copy(selectedEntities = buttons).controlsChangedSince(initial))
        assertTrue(initial.copy(selectedEntities = buttons.take(2).reversed()).controlsChangedSince(initial))
        assertTrue(initial.copy(isHaConfigured = false).controlsChangedSince(initial))
        assertFalse(initial.copy(updatedAtEpochMs = 42, cameraName = "Door").controlsChangedSince(initial))
    }
}
