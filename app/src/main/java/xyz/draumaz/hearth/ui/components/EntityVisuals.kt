package xyz.draumaz.hearth.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsRun
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BatteryFull
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.DeviceThermostat
import androidx.compose.material.icons.rounded.DoorFront
import androidx.compose.material.icons.rounded.Garage
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Outlet
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.ToggleOn
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Toys
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.Window
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import xyz.draumaz.hearth.ha.EntityKind
import xyz.draumaz.hearth.ha.EntityState
import java.util.Locale
import kotlin.math.roundToInt

fun EntityState.icon(): ImageVector = when (domain) {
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
