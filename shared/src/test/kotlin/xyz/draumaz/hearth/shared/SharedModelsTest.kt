package xyz.draumaz.hearth.shared

import kotlinx.serialization.encodeToString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SharedModelsTest {

    @Test
    fun levelMessagesKeepLegacyTogglesSeparate() {
        val old = """{"entityId":"light.desk","state":"off"}"""
        assertEquals(null, WatchJson.decodeFromString<HaEntityState>(old).levelPercent)
        val fan = HaEntityState("fan.desk", "on", levelPercent = 33, levelSteps = 3)
        assertEquals(fan, WatchJson.decodeFromString<HaEntityState>(WatchJson.encodeToString(fan)))
        val request = LevelRequest(fan.entityId, 0)
        assertEquals(request, WatchJson.decodeFromString<LevelRequest>(WatchJson.encodeToString(request)))
        assertFalse(DataLayerPaths.CMD_SET_LEVEL == DataLayerPaths.CMD_ENTITY_ACTION)
    }

    @Test
    fun watchConfigRoundTripSerialization() {
        val original = WatchConfig(
            isHaConfigured = true,
            selectedEntities = listOf(
                HaEntityConfig("light.living_room", "Living Room", glyph = "lamp"),
                HaEntityConfig("button.garage_door", "Garage"),
            ),
            cameraEntityId = "camera.front_door",
            cameraName = "Front Door",
            cameraRefreshIntervalSec = 3,
            cameraQuality = CameraQualityPreset.FAST,
            updatedAtEpochMs = 1_700_000_000_000L,
        )

        val encoded = WatchJson.encodeToString(original)
        val decoded = WatchJson.decodeFromString<WatchConfig>(encoded)

        assertEquals(original, decoded)
        assertFalse(decoded.selectedEntities[0].isMomentary)
        assertTrue(decoded.selectedEntities[1].isMomentary)
    }

    @Test
    fun legacyConfigWithoutGlyphStillDecodes() {
        val old = """{"entityId":"light.desk","label":"Desk"}"""
        assertEquals(HaEntityConfig("light.desk", "Desk"), WatchJson.decodeFromString<HaEntityConfig>(old))
    }

    @Test
    fun serviceMapperResolvesDomainsCorrectly() {
        assertEquals(
            HaServiceMapper.ServiceCall("homeassistant", "turn_on"),
            HaServiceMapper.resolveAction(EntityActionRequest("switch.porch", "switch", "off")),
        )
        assertEquals(
            HaServiceMapper.ServiceCall("homeassistant", "turn_off"),
            HaServiceMapper.resolveAction(EntityActionRequest("light.lamp", "light", "on")),
        )
        assertEquals(
            HaServiceMapper.ServiceCall("homeassistant", "toggle"),
            HaServiceMapper.resolveAction(EntityActionRequest("switch.porch", "switch", null)),
        )
        assertEquals(
            HaServiceMapper.ServiceCall("button", "press"),
            HaServiceMapper.resolveAction(EntityActionRequest("button.reboot", "button", null)),
        )
        assertEquals(
            HaServiceMapper.ServiceCall("script", "turn_on"),
            HaServiceMapper.resolveAction(EntityActionRequest("script.goodnight", "script", null)),
        )
        assertEquals(
            HaServiceMapper.ServiceCall("scene", "turn_on"),
            HaServiceMapper.resolveAction(EntityActionRequest("scene.movie", "scene", null)),
        )
        assertEquals(
            HaServiceMapper.ServiceCall("lock", "unlock"),
            HaServiceMapper.resolveAction(EntityActionRequest("lock.front", "lock", "locked")),
        )
        assertEquals(
            HaServiceMapper.ServiceCall("lock", "lock"),
            HaServiceMapper.resolveAction(EntityActionRequest("lock.front", "lock", "unlocked")),
        )
        assertEquals(
            HaServiceMapper.ServiceCall("cover", "close_cover"),
            HaServiceMapper.resolveAction(EntityActionRequest("cover.blinds", "cover", "open")),
        )
    }
}
