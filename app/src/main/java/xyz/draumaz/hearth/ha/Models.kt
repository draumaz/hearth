package xyz.draumaz.hearth.ha

import androidx.compose.runtime.Immutable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull

/**
 * One entity's state as Home Assistant reports it. Immutable, so a tile whose entity didn't
 * change between two state snapshots skips recomposition: the snapshot map keeps the same
 * instance, and data-class equality short-circuits on identity.
 */
@Immutable
data class EntityState(
    val entityId: String,
    val state: String,
    val attributes: JsonObject,
    val lastChanged: String = "",
    /** ISO-8601, so two from the same server compare correctly as strings. */
    val lastUpdated: String = "",
    /** Set on a state the app predicted itself, before Home Assistant confirms it. */
    val optimistic: Boolean = false,
) {
    val domain: String = entityId.substringBefore('.')
    val kind: EntityKind = EntityKind.of(domain)

    val name: String = attributes.string("friendly_name")?.takeIf { it.isNotBlank() }
        ?: entityId.substringAfter('.').replace('_', ' ').replaceFirstChar { it.uppercase() }

    val deviceClass: String? get() = attributes.string("device_class")
    val unit: String? get() = attributes.string("unit_of_measurement")
    val supportedFeatures: Int get() = attributes.int("supported_features") ?: 0

    val isUnavailable: Boolean get() = state == "unavailable" || state == "unknown"

    /** Whether the tile should glow: on, open, playing, heating, unlocked... */
    val isActive: Boolean
        get() = when (domain) {
            "cover" -> state == "open" || state == "opening" || state == "closing"
            "lock" -> state == "unlocked" || state == "open" || state == "unlocking" || state == "opening"
            "media_player" -> state == "playing" || state == "on"
            "climate" -> state != "off" && !isUnavailable
            "binary_sensor" -> state == "on"
            "vacuum" -> state == "cleaning" || state == "returning"
            "alarm_control_panel" -> state.startsWith("armed")
            else -> state == "on"
        }

    // --- light ---
    /** Brightness 0..1, or null when the light is off or can't dim. */
    val brightness: Float? get() = attributes.int("brightness")?.let { (it / 255f).coerceIn(0f, 1f) }
    val colorModes: List<String> get() = attributes.stringList("supported_color_modes")
    val supportsBrightness: Boolean get() = colorModes.any { it != "onoff" } || attributes.containsKey("brightness")
    val supportsColorTemp: Boolean get() = "color_temp" in colorModes
    val supportsColor: Boolean get() = colorModes.any { it in ColorModes }
    /** The light's current colour as 0xRRGGBB, when it has one. */
    val rgb: Int?
        get() = attributes.ints("rgb_color")?.takeIf { it.size == 3 }?.let { (r, g, b) ->
            (r.coerceIn(0, 255) shl 16) or (g.coerceIn(0, 255) shl 8) or b.coerceIn(0, 255)
        }
    val colorTempKelvin: Int? get() = attributes.int("color_temp_kelvin")
    val minKelvin: Int get() = attributes.int("min_color_temp_kelvin") ?: 2000
    val maxKelvin: Int get() = attributes.int("max_color_temp_kelvin") ?: 6500

    // --- fan ---
    val percentage: Float? get() = attributes.double("percentage")?.let { (it / 100.0).toFloat().coerceIn(0f, 1f) }
    val supportsFanSpeed: Boolean get() = supportedFeatures and 1 != 0 || attributes.containsKey("percentage")

    // --- cover ---
    val position: Float? get() = attributes.int("current_position")?.let { it / 100f }
    val supportsPosition: Boolean get() = supportedFeatures and 4 != 0
    val supportsStop: Boolean get() = supportedFeatures and 8 != 0

    // --- climate ---
    val currentTemperature: Double? get() = attributes.double("current_temperature")
    val targetTemperature: Double? get() = attributes.double("temperature")
    val minTemp: Double get() = attributes.double("min_temp") ?: 7.0
    val maxTemp: Double get() = attributes.double("max_temp") ?: 35.0
    val tempStep: Double get() = attributes.double("target_temp_step") ?: 0.5
    val hvacModes: List<String> get() = attributes.stringList("hvac_modes")
    val hvacAction: String? get() = attributes.string("hvac_action")

    // --- media ---
    val volume: Float? get() = attributes.double("volume_level")?.toFloat()
    val mediaTitle: String? get() = attributes.string("media_title")
    val mediaArtist: String? get() = attributes.string("media_artist")
    val entityPicture: String? get() = attributes.string("entity_picture")

    companion object {
        private val ColorModes = setOf("hs", "rgb", "rgbw", "rgbww", "xy")

        fun fromJson(obj: JsonObject): EntityState? {
            val id = obj.string("entity_id") ?: return null
            return EntityState(
                entityId = id,
                state = obj.string("state") ?: "unknown",
                attributes = (obj["attributes"] as? JsonObject) ?: JsonObject(emptyMap()),
                lastChanged = obj.string("last_changed") ?: "",
                lastUpdated = obj.string("last_updated") ?: obj.string("last_changed") ?: "",
            )
        }
    }
}

/** How a tile behaves: what a tap does and which controls its long press opens. */
enum class EntityKind {
    Light, Toggle, Fan, Cover, Lock, Climate, Media, Activate, Camera, Sensor;

    /** A tap does something (rather than opening the control sheet). */
    val tapActs: Boolean get() = this != Climate && this != Sensor && this != Camera

    companion object {
        fun of(domain: String): EntityKind = when (domain) {
            "light" -> Light
            "switch", "input_boolean", "siren", "humidifier", "automation", "group", "valve" -> Toggle
            "fan" -> Fan
            "cover" -> Cover
            "lock" -> Lock
            "climate", "water_heater" -> Climate
            "media_player" -> Media
            "scene", "script", "button", "input_button" -> Activate
            "camera" -> Camera
            else -> Sensor
        }
    }
}

/** A room, from the area registry. */
@Immutable
data class Area(val id: String, val name: String, val icon: String? = null)

/**
 * Which room each entity is in, and which entities are hidden or diagnostic (and so kept off
 * the device lists).
 */
@Immutable
data class Registry(
    val areas: List<Area> = emptyList(),
    val entityArea: Map<String, String> = emptyMap(),
    val hidden: Set<String> = emptySet(),
    /** Entity id → its device, and → the integration that provides it (e.g. "onvif"). */
    val entityDevice: Map<String, String> = emptyMap(),
    val entityPlatform: Map<String, String> = emptyMap(),
) {
    fun areaOf(entityId: String): Area? = entityArea[entityId]?.let { id -> areas.firstOrNull { it.id == id } }
}

@Immutable
data class HaConfig(
    val locationName: String,
    val version: String,
    val temperatureUnit: String = "°C",
)

sealed interface ConnectionState {
    data object Idle : ConnectionState
    data object Connecting : ConnectionState
    data object Connected : ConnectionState
    data class Failed(val message: String, val authFailed: Boolean, val retryInSec: Int?) : ConnectionState
}

// --- small JSON helpers, tolerant of whatever shape the attribute actually has ---

internal fun JsonObject.string(key: String): String? =
    (this[key] as? JsonPrimitive)?.takeIf { it.isString || it.content != "null" }?.content

internal fun JsonObject.int(key: String): Int? =
    (this[key] as? JsonPrimitive)?.let { it.intOrNull ?: it.doubleOrNull?.toInt() }

internal fun JsonObject.double(key: String): Double? = (this[key] as? JsonPrimitive)?.doubleOrNull

internal fun JsonObject.bool(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull

internal fun JsonObject.stringList(key: String): List<String> =
    (this[key] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.content } ?: emptyList()

internal fun JsonObject.ints(key: String): List<Int>? =
    (this[key] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.let { p -> p.intOrNull ?: p.doubleOrNull?.toInt() } }

internal val JsonElement.objOrNull: JsonObject? get() = this as? JsonObject
internal val JsonElement.arrOrEmpty: List<JsonElement> get() = (this as? JsonArray) ?: emptyList()
