package xyz.draumaz.hearth.wear.tiles

import xyz.draumaz.hearth.shared.HaEntityConfig
import xyz.draumaz.hearth.wear.R

// Keep the phone picker keys. Android drawable resources let the tile host animate
// the tint on a tap, which it cannot do with inline bitmap data.
internal val controlGlyphs = mapOf(
    "ac" to R.drawable.ic_ha_ac,
    "air" to R.drawable.ic_ha_air,
    "bath" to R.drawable.ic_ha_bath,
    "battery" to R.drawable.ic_ha_battery,
    "bed" to R.drawable.ic_ha_bed,
    "blinds" to R.drawable.ic_ha_blinds,
    "bolt" to R.drawable.ic_ha_bolt,
    "camera" to R.drawable.ic_ha_camera,
    "car" to R.drawable.ic_ha_car,
    "ceiling" to R.drawable.ic_ha_ceiling,
    "chair" to R.drawable.ic_ha_chair,
    "cloud" to R.drawable.ic_ha_cloud,
    "coffee" to R.drawable.ic_ha_coffee,
    "computer" to R.drawable.ic_ha_computer,
    "desk" to R.drawable.ic_ha_desk,
    "door" to R.drawable.ic_ha_door,
    "doorbell" to R.drawable.ic_ha_doorbell,
    "fairy_lights" to R.drawable.ic_ha_fairy_lights,
    "fan" to R.drawable.ic_ha_fan,
    "flame" to R.drawable.ic_ha_flame,
    "garage" to R.drawable.ic_ha_garage,
    "highlight" to R.drawable.ic_ha_highlight,
    "home" to R.drawable.ic_ha_home,
    "incandescent" to R.drawable.ic_ha_incandescent,
    "key" to R.drawable.ic_ha_key,
    "kitchen" to R.drawable.ic_ha_kitchen,
    "lamp" to R.drawable.ic_ha_lamp,
    "light_bar" to R.drawable.ic_ha_light_bar,
    "lightbulb" to R.drawable.ic_ha_light,
    "lock" to R.drawable.ic_ha_lock_closed,
    "lock_open" to R.drawable.ic_ha_lock_open,
    "motion" to R.drawable.ic_ha_motion,
    "music" to R.drawable.ic_ha_music,
    "nightlight" to R.drawable.ic_ha_nightlight,
    "outlet" to R.drawable.ic_ha_outlet,
    "person" to R.drawable.ic_ha_person,
    "pets" to R.drawable.ic_ha_pets,
    "play" to R.drawable.ic_ha_script,
    "plug" to R.drawable.ic_ha_plug,
    "power" to R.drawable.ic_ha_switch,
    "rocket" to R.drawable.ic_ha_rocket,
    "router" to R.drawable.ic_ha_router,
    "sensor" to R.drawable.ic_ha_sensor,
    "shield" to R.drawable.ic_ha_shield,
    "sofa" to R.drawable.ic_ha_sofa,
    "sparkles" to R.drawable.ic_ha_scene,
    "speaker" to R.drawable.ic_ha_speaker,
    "star" to R.drawable.ic_ha_star,
    "sun" to R.drawable.ic_ha_sun,
    "thermostat" to R.drawable.ic_ha_thermostat,
    "timer" to R.drawable.ic_ha_timer,
    "toggle" to R.drawable.ic_ha_toggle,
    "touch" to R.drawable.ic_ha_button,
    "tungsten" to R.drawable.ic_ha_tungsten,
    "tv" to R.drawable.ic_ha_tv,
    "vacuum" to R.drawable.ic_ha_vacuum,
    "water" to R.drawable.ic_ha_water,
    "wifi" to R.drawable.ic_ha_wifi,
    "window" to R.drawable.ic_ha_cover,
    "yard" to R.drawable.ic_ha_yard,
)

internal fun HaEntityConfig.controlGlyph(active: Boolean): String =
    glyph?.takeIf { it in controlGlyphs } ?: when (domain) {
        "light" -> "lightbulb"
        "input_boolean" -> "toggle"
        "fan" -> "fan"
        "lock" -> if (active) "lock_open" else "lock"
        "cover" -> "window"
        "script" -> "play"
        "scene" -> "sparkles"
        "button", "input_button" -> "touch"
        else -> "power"
    }
