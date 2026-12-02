package xyz.draumaz.hearth.ui.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class SunPathTest {
    @Test fun middayIsHalfwayAcrossTheDay() {
        // Up since 08:00, setting at 16:00, so noon is halfway; next rising is tomorrow's.
        val p = sunPath("above_horizon", "2026-12-03T08:00:00+00:00", "2026-12-02T16:00:00+00:00", Instant.parse("2026-12-02T12:00:00Z"))!!
        assertTrue(p.day)
        assertEquals(0.5f, p.progress, 0.001f)
        assertEquals(Instant.parse("2026-12-02T08:00:00Z"), p.start)
        assertEquals(Instant.parse("2026-12-02T16:00:00Z"), p.end)
    }

    @Test fun nightRunsFromLastSettingToNextRising() {
        val p = sunPath("below_horizon", "2026-12-03T08:00:00+00:00", "2026-12-03T16:00:00+00:00", Instant.parse("2026-12-03T00:00:00Z"))!!
        assertTrue(!p.day)
        assertEquals(Instant.parse("2026-12-02T16:00:00Z"), p.start)
        assertEquals(0.5f, p.progress, 0.001f)
    }

    @Test fun offsetsAreHonoured() {
        val p = sunPath("above_horizon", "2026-12-03T08:00:00+01:00", "2026-12-02T16:00:00+01:00", Instant.parse("2026-12-02T11:00:00Z"))!!
        assertEquals(0.5f, p.progress, 0.001f)
    }

    @Test fun unknownOrMissingGivesNothing() {
        assertNull(sunPath("unavailable", "2026-12-03T08:00:00+00:00", "2026-12-02T16:00:00+00:00", Instant.now()))
        assertNull(sunPath("above_horizon", null, "2026-12-02T16:00:00+00:00", Instant.now()))
        assertNull(sunPath("above_horizon", "garbage", "2026-12-02T16:00:00+00:00", Instant.now()))
    }
}
