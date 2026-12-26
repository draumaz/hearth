package xyz.draumaz.hearth.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsRun
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BatteryFull
import androidx.compose.material.icons.rounded.Bathtub
import androidx.compose.material.icons.rounded.Bed
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Blinds
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Chair
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Coffee
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.Desk
import androidx.compose.material.icons.rounded.DeviceThermostat
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.DoorFront
import androidx.compose.material.icons.rounded.Doorbell
import androidx.compose.material.icons.rounded.ElectricalServices
import androidx.compose.material.icons.rounded.Fluorescent
import androidx.compose.material.icons.rounded.Garage
import androidx.compose.material.icons.rounded.Highlight
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Kitchen
import androidx.compose.material.icons.rounded.Light
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Outlet
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Pets
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.ToggleOn
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Toys
import androidx.compose.material.icons.rounded.Tungsten
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material.icons.rounded.WbIncandescent
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.Weekend
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.Window
import androidx.compose.material.icons.rounded.Yard
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp
import xyz.draumaz.hearth.ha.EntityKind
import xyz.draumaz.hearth.ha.EntityState
import java.util.Locale
import kotlin.math.roundToInt

/** A curated glyph the user can assign to an entity on Home (and its Quick Settings tile). */
data class EntityGlyph(val key: String, val label: String, val icon: ImageVector, val category: String)

private val TableLamp = ImageVector.Builder("TableLamp", 24.dp, 24.dp, 24f, 24f).apply {
    addPath(pathData = addPathNodes("M7,3 H17 Q18,3 18.4,4 L21.5,12 Q22,13.5 20.4,13.5 H3.6 Q2,13.5 2.5,12 L5.6,4 Q6,3 7,3 Z"), fill = SolidColor(Color.Black))
    addPath(pathData = addPathNodes("M10.8,13 H13.2 V19 H16 Q17.5,19 17.5,21 Q17.5,22 16.5,22 H7.5 Q6.5,22 6.5,21 Q6.5,19 8,19 H10.8 Z M16.4,13 H17.6 V16 A1.2,1.2 0,1 1,16.4 16 Z"), fill = SolidColor(Color.Black))
}.build()

// Same strand as the tile's qs_fairy_on, available through the normal icon picker.
private val FairyLights = ImageVector.Builder("FairyLights", 24.dp, 24.dp, 24f, 24f).apply {
    addPath(
        pathData = addPathNodes("M1,4 Q12,13 23,4 M3,5.5 V9 M7.5,7.7 V13 M12,8.5 V11 M16.5,7.7 V13 M21,5.5 V9"),
        stroke = SolidColor(Color.Black), strokeLineWidth = 1.65f, strokeLineCap = StrokeCap.Round,
    )
    for ((x, y) in listOf(1f to 11, 5.5f to 15, 10f to 13, 14.5f to 15, 19f to 11)) {
        addPath(
            pathData = addPathNodes("M$x,$y a2,2.6 0,1 0,4 0 a2,2.6 0,1 0,-4 0"),
            fill = SolidColor(Color.Black),
        )
    }
}.build()

val EntityGlyphs: List<EntityGlyph> = listOf(
    // Lights & ambience
    EntityGlyph("lightbulb", "Bulb", Icons.Rounded.Lightbulb, "Lights"),
    EntityGlyph("ceiling", "Ceiling", Icons.Rounded.Light, "Lights"),
    EntityGlyph("lamp", "Lamp", TableLamp, "Lights"),
    EntityGlyph("fairy_lights", "Fairy lights", FairyLights, "Lights"),
    EntityGlyph("light_bar", "Light bar", Icons.Rounded.Fluorescent, "Lights"),
    EntityGlyph("tungsten", "Spotlight", Icons.Rounded.Tungsten, "Lights"),
    EntityGlyph("incandescent", "Filament", Icons.Rounded.WbIncandescent, "Lights"),
    EntityGlyph("highlight", "Sconce", Icons.Rounded.Highlight, "Lights"),
    EntityGlyph("sun", "Daylight", Icons.Rounded.WbSunny, "Lights"),
    EntityGlyph("nightlight", "Nightlight", Icons.Rounded.Bedtime, "Lights"),
    EntityGlyph("sparkles", "Ambience", Icons.Rounded.AutoAwesome, "Lights"),
    EntityGlyph("flame", "Candle", Icons.Rounded.LocalFireDepartment, "Lights"),
    // Power & switches
    EntityGlyph("power", "Power", Icons.Rounded.PowerSettingsNew, "Power"),
    EntityGlyph("outlet", "Outlet", Icons.Rounded.Outlet, "Power"),
    EntityGlyph("plug", "Plug", Icons.Rounded.ElectricalServices, "Power"),
    EntityGlyph("bolt", "Energy", Icons.Rounded.Bolt, "Power"),
    EntityGlyph("toggle", "Switch", Icons.Rounded.ToggleOn, "Power"),
    EntityGlyph("battery", "Battery", Icons.Rounded.BatteryFull, "Power"),
    EntityGlyph("timer", "Timer", Icons.Rounded.Timer, "Power"),
    // Climate & air
    EntityGlyph("fan", "Fan", Icons.Rounded.Toys, "Climate"),
    EntityGlyph("air", "Air", Icons.Rounded.Air, "Climate"),
    EntityGlyph("ac", "Cooling", Icons.Rounded.AcUnit, "Climate"),
    EntityGlyph("thermostat", "Thermostat", Icons.Rounded.Thermostat, "Climate"),
    EntityGlyph("water", "Humidifier", Icons.Rounded.WaterDrop, "Climate"),
    EntityGlyph("cloud", "Weather", Icons.Rounded.Cloud, "Climate"),
    // Security & access
    EntityGlyph("lock", "Lock", Icons.Rounded.Lock, "Security"),
    EntityGlyph("lock_open", "Unlocked", Icons.Rounded.LockOpen, "Security"),
    EntityGlyph("key", "Key", Icons.Rounded.Key, "Security"),
    EntityGlyph("door", "Door", Icons.Rounded.DoorFront, "Security"),
    EntityGlyph("doorbell", "Doorbell", Icons.Rounded.Doorbell, "Security"),
    EntityGlyph("garage", "Garage", Icons.Rounded.Garage, "Security"),
    EntityGlyph("window", "Window", Icons.Rounded.Window, "Security"),
    EntityGlyph("blinds", "Blinds", Icons.Rounded.Blinds, "Security"),
    EntityGlyph("shield", "Alarm", Icons.Rounded.Shield, "Security"),
    EntityGlyph("camera", "Camera", Icons.Rounded.Videocam, "Security"),
    EntityGlyph("motion", "Motion", Icons.AutoMirrored.Rounded.DirectionsRun, "Security"),
    EntityGlyph("sensor", "Sensor", Icons.Rounded.Sensors, "Security"),
    // Media & tech
    EntityGlyph("tv", "TV", Icons.Rounded.Tv, "Media"),
    EntityGlyph("speaker", "Speaker", Icons.Rounded.Speaker, "Media"),
    EntityGlyph("music", "Music", Icons.Rounded.MusicNote, "Media"),
    EntityGlyph("computer", "Computer", Icons.Rounded.Computer, "Media"),
    EntityGlyph("router", "Router", Icons.Rounded.Router, "Media"),
    EntityGlyph("wifi", "Wi-Fi", Icons.Rounded.Wifi, "Media"),
    // Rooms & home
    EntityGlyph("home", "Home", Icons.Rounded.Home, "Rooms"),
    EntityGlyph("sofa", "Living room", Icons.Rounded.Weekend, "Rooms"),
    EntityGlyph("chair", "Chair", Icons.Rounded.Chair, "Rooms"),
    EntityGlyph("bed", "Bedroom", Icons.Rounded.Bed, "Rooms"),
    EntityGlyph("desk", "Desk", Icons.Rounded.Desk, "Rooms"),
    EntityGlyph("kitchen", "Kitchen", Icons.Rounded.Kitchen, "Rooms"),
    EntityGlyph("coffee", "Coffee", Icons.Rounded.Coffee, "Rooms"),
    EntityGlyph("bath", "Bathroom", Icons.Rounded.Bathtub, "Rooms"),
    EntityGlyph("vacuum", "Vacuum", Icons.Rounded.CleaningServices, "Rooms"),
    EntityGlyph("yard", "Garden", Icons.Rounded.Yard, "Rooms"),
    EntityGlyph("car", "Car", Icons.Rounded.DirectionsCar, "Rooms"),
    EntityGlyph("pets", "Pets", Icons.Rounded.Pets, "Rooms"),
    EntityGlyph("person", "Person", Icons.Rounded.Person, "Rooms"),
    // Actions
    EntityGlyph("play", "Run", Icons.Rounded.PlayCircle, "Actions"),
    EntityGlyph("touch", "Button", Icons.Rounded.TouchApp, "Actions"),
    EntityGlyph("star", "Favourite", Icons.Rounded.Star, "Actions"),
    EntityGlyph("rocket", "Boost", Icons.Rounded.RocketLaunch, "Actions"),
)

private val EntityGlyphByKey: Map<String, ImageVector> = EntityGlyphs.associate { it.key to it.icon }

fun entityGlyphIcon(key: String): ImageVector? = EntityGlyphByKey[key]

fun EntityState.icon(customGlyph: String? = null): ImageVector =
    customGlyph?.let(::entityGlyphIcon) ?: defaultIcon()

fun EntityState.icon(customGlyphs: Map<String, String>?): ImageVector =
    icon(customGlyphs?.get(entityId))

fun EntityState.defaultIcon(): ImageVector = when (domain) {
    "light" -> Icons.Rounded.Lightbulb
    "switch" -> if (deviceClass == "outlet") Icons.Rounded.Outlet else Icons.Rounded.PowerSettingsNew
    "input_boolean", "automation", "group" -> Icons.Rounded.ToggleOn
    "fan" -> Icons.Rounded.Toys
    "cover" -> if (deviceClass == "garage") Icons.Rounded.Garage else if (deviceClass == "door") Icons.Rounded.DoorFront else Icons.Rounded.Window
    "lock" -> if (state == "locked") Icons.Rounded.Lock else Icons.Rounded.LockOpen
    "climate", "water_heater" -> when (hvacAction ?: state) {
        "heating", "heat" -> Icons.Rounded.LocalFireDepartment
        "cooling", "cool" -> Icons.Rounded.AcUnit
        else -> Icons.Rounded.Thermostat
    }
    "media_player" -> if (deviceClass == "tv") Icons.Rounded.Tv else Icons.Rounded.Speaker
    "scene" -> Icons.Rounded.AutoAwesome
    "script" -> Icons.Rounded.PlayCircle
    "button", "input_button" -> Icons.Rounded.TouchApp
    "camera" -> Icons.Rounded.Videocam
    "vacuum" -> Icons.Rounded.CleaningServices
    "person", "device_tracker" -> Icons.Rounded.Person
    "weather" -> if (state == "sunny" || state == "clear-night") Icons.Rounded.WbSunny else Icons.Rounded.Cloud
    "alarm_control_panel" -> Icons.Rounded.Shield
    "sun" -> Icons.Rounded.WbSunny
    else -> when (deviceClass) {
        "temperature" -> Icons.Rounded.DeviceThermostat
        "humidity", "moisture" -> Icons.Rounded.WaterDrop
        "battery" -> Icons.Rounded.BatteryFull
        "power", "energy", "voltage", "current" -> Icons.Rounded.Bolt
        "illuminance" -> Icons.Rounded.LightMode
        "motion", "occupancy", "presence" -> Icons.AutoMirrored.Rounded.DirectionsRun
        "door", "garage_door" -> Icons.Rounded.DoorFront
        "window" -> Icons.Rounded.Window
        else -> Icons.Rounded.Sensors
    }
}

/** The short line under a tile's name: "On · 64%", "Heating · 21.5°", "Locked"... */
fun EntityState.stateLabel(tempUnit: String = "°C"): String {
    if (state == "unavailable") return "Unavailable"
    if (state == "unknown" && kind != EntityKind.Activate) return "Unknown"
    return when (kind) {
        EntityKind.Light -> if (state == "on") brightness?.let { "On · ${(it * 100).roundToInt()}%" } ?: "On" else "Off"
        EntityKind.Fan -> if (state == "on") percentage?.let { "On · ${(it * 100).roundToInt()}%" } ?: "On" else "Off"
        EntityKind.Toggle -> pretty(state)
        EntityKind.Cover -> when (state) {
            "open" -> position?.let { if (it in 0.01f..0.99f) "Open · ${(it * 100).roundToInt()}%" else null } ?: "Open"
            else -> pretty(state)
        }
        EntityKind.Lock -> pretty(state)
        EntityKind.Climate -> {
            val mode = hvacAction?.let(::pretty) ?: pretty(state)
            val target = targetTemperature?.let { " · ${formatNumber(it)}°" } ?: ""
            if (state == "off") "Off" + (currentTemperature?.let { " · ${formatNumber(it)}°" } ?: "") else mode + target
        }
        EntityKind.Media -> when (state) {
            "playing", "paused" -> listOfNotNull(pretty(state), mediaTitle).joinToString(" · ")
            else -> pretty(state)
        }
        EntityKind.Activate -> when (domain) {
            "scene" -> "Scene"
            "script" -> if (state == "on") "Running" else "Script"
            else -> "Press"
        }
        EntityKind.Camera -> pretty(state)
        EntityKind.Sensor -> sensorValue(tempUnit)
    }
}

/**
 * Trimmed form of [stateLabel] for narrow tiles where the full label would truncate: drops
 * redundant prefixes ("On · ", "Open · ", "Heating · ", "Playing · ") when a value follows.
 */
fun EntityState.compactStateLabel(tempUnit: String = "°C"): String {
    if (state == "unavailable" || (state == "unknown" && kind != EntityKind.Activate)) return stateLabel(tempUnit)
    return when (kind) {
        EntityKind.Light -> if (state == "on") brightness?.let { "${(it * 100).roundToInt()}%" } ?: "On" else "Off"
        EntityKind.Fan -> if (state == "on") percentage?.let { "${(it * 100).roundToInt()}%" } ?: "On" else "Off"
        EntityKind.Cover -> if (state == "open") position?.let { if (it in 0.01f..0.99f) "${(it * 100).roundToInt()}%" else null } ?: "Open" else pretty(state)
        EntityKind.Climate -> if (state == "off") "Off" else targetTemperature?.let { "${formatNumber(it)}°" } ?: stateLabel(tempUnit)
        EntityKind.Media -> if (state == "playing" || state == "paused") mediaTitle ?: pretty(state) else pretty(state)
        EntityKind.Sensor -> if (domain == "weather") {
            val t = currentTemperature ?: attributes["temperature"]?.toString()?.toDoubleOrNull()
            t?.let { "${formatNumber(it)}$tempUnit" } ?: pretty(state)
        } else sensorValue(tempUnit)
        else -> stateLabel(tempUnit)
    }
}

fun EntityState.sensorValue(tempUnit: String = "°C"): String {
    val number = state.toDoubleOrNull()
    if (domain == "binary_sensor") {
        return when (deviceClass) {
            "door", "window", "garage_door", "opening" -> if (state == "on") "Open" else "Closed"
            "motion", "occupancy", "presence" -> if (state == "on") "Detected" else "Clear"
            "moisture" -> if (state == "on") "Wet" else "Dry"
            "connectivity" -> if (state == "on") "Connected" else "Disconnected"
            "lock" -> if (state == "on") "Unlocked" else "Locked"
            else -> if (state == "on") "On" else "Off"
        }
    }
    if (domain == "weather") {
        val t = currentTemperature ?: attributes["temperature"]?.toString()?.toDoubleOrNull()
        return pretty(state) + (t?.let { " · ${formatNumber(it)}$tempUnit" } ?: "")
    }
    return if (number != null) formatNumber(number) + (unit?.let { if (it.startsWith("°") || it == "%") it else " $it" } ?: "")
    else pretty(state)
}

fun formatNumber(v: Double): String =
    if (v == v.roundToInt().toDouble()) v.roundToInt().toString() else String.format(Locale.getDefault(), "%.1f", v)

fun pretty(raw: String): String = raw.replace('_', ' ').replaceFirstChar { it.titlecase(Locale.getDefault()) }

/** A tile's container and content colours. */
data class TileColors(val container: Color, val content: Color, val badge: Color, val onBadge: Color)

/**
 * Off tiles sit quietly in the surface; active ones light up. A coloured light lends the tile
 * its own colour, pulled toward the theme so a saturated RGB strip doesn't shout over the
 * rest of the page; everything else uses the theme's containers.
 */
fun tileColors(entity: EntityState?, scheme: ColorScheme, dark: Boolean): TileColors {
    if (entity == null || !entity.isActive) {
        return TileColors(scheme.surfaceContainerHigh, scheme.onSurface, scheme.surfaceContainerHighest, scheme.onSurfaceVariant)
    }
    val lightColor = entity.rgb?.takeIf { entity.domain == "light" }?.let { Color(0xFF000000 or it.toLong()) }
    if (lightColor != null) {
        val container = if (dark) lerp(scheme.primaryContainer, lightColor, 0.42f) else lerp(scheme.primaryContainer, lightColor, 0.48f).let { lerp(it, Color.White, 0.25f) }
        val content = if (container.luminance() > 0.45f) Color(0xFF1F1A17) else Color(0xFFFFF8F4)
        val badge = if (dark) lerp(lightColor, Color.White, 0.15f) else lerp(lightColor, scheme.primary, 0.25f)
        val onBadge = if (badge.luminance() > 0.5f) Color(0xFF1F1A17) else Color.White
        return TileColors(container, content, badge, onBadge)
    }
    return when (entity.kind) {
        EntityKind.Lock -> TileColors(scheme.errorContainer, scheme.onErrorContainer, scheme.error, scheme.onError)
        EntityKind.Climate, EntityKind.Media -> TileColors(scheme.tertiaryContainer, scheme.onTertiaryContainer, scheme.tertiary, scheme.onTertiary)
        else -> TileColors(scheme.primaryContainer, scheme.onPrimaryContainer, scheme.primary, scheme.onPrimary)
    }
}
