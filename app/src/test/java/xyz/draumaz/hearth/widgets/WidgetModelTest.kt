package xyz.draumaz.hearth.widgets

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.draumaz.hearth.data.Settings

class WidgetModelTest {
    @Test fun squareFourIsTwoByTwo() = assertEquals(listOf(2, 2), widgetGrid(4, 200f, 200f).rows)

    @Test fun wideStripKeepsOneRow() = assertEquals(listOf(6), widgetGrid(6, 400f, 60f).rows)

    @Test fun fiveSharesFullerRowsFirst() {
        val g = widgetGrid(5, 300f, 200f)
        assertEquals(listOf(3, 2), g.rows)
        assertEquals(3, g.columns)
    }

    @Test fun tallColumnStacks() = assertEquals(listOf(1, 1, 1), widgetGrid(3, 60f, 300f).rows)

    @Test fun twoStaggerOnlyWithHeightToSpare() {
        assertTrue(widgetGrid(2, 200f, 150f).stagger)
        assertFalse(widgetGrid(2, 300f, 100f).stagger)
        assertFalse(widgetGrid(3, 200f, 200f).stagger)
    }

    @Test fun nothingToLayOut() = assertEquals(0, widgetGrid(0, 100f, 100f).columns)

    @Test fun defaultsToControllableFavourites() {
        val s = Settings(pinned = listOf("sensor.temp", "light.a", "switch.b", "camera.c"))
        assertEquals(listOf("light.a", "switch.b"), widgetEntityIds(s))
        assertEquals(listOf("fan.x"), widgetEntityIds(s.copy(widgetEntities = listOf("fan.x"))))
    }

    @Test fun cameraFallsBackToHomeCameras() {
        assertEquals("camera.front", widgetCameraId(Settings(cameras = listOf("camera.front")), emptyMap()))
        assertEquals("camera.back", widgetCameraId(Settings(cameras = listOf("camera.front"), widgetCamera = "camera.back"), emptyMap()))
        assertNull(widgetCameraId(Settings(), emptyMap()))
    }
}
