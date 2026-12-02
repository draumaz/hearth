package xyz.draumaz.hearth.controls

import android.app.PendingIntent
import android.content.Intent
import android.content.res.ColorStateList
import androidx.core.net.toUri
import android.os.Build
import android.os.SystemClock
import android.service.controls.Control
import android.service.controls.ControlsProviderService
import android.service.controls.DeviceTypes
import android.service.controls.actions.BooleanAction
import android.service.controls.actions.CommandAction
import android.service.controls.actions.ControlAction
import android.service.controls.actions.FloatAction
import android.service.controls.actions.ModeAction
import android.service.controls.templates.ControlButton
import android.service.controls.templates.ControlTemplate
import android.service.controls.templates.RangeTemplate
import android.service.controls.templates.StatelessTemplate
import android.service.controls.templates.TemperatureControlTemplate
import android.service.controls.templates.ToggleRangeTemplate
import android.service.controls.templates.ToggleTemplate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.jdk9.asPublisher
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import xyz.draumaz.hearth.HearthApp
import xyz.draumaz.hearth.MainActivity
import xyz.draumaz.hearth.ha.EntityKind
import xyz.draumaz.hearth.ha.EntityState
import xyz.draumaz.hearth.ha.HaConfig
import xyz.draumaz.hearth.ha.Registry
import xyz.draumaz.hearth.ha.isTransportFailure
import xyz.draumaz.hearth.ui.components.stateLabel
import xyz.draumaz.hearth.ui.withAttr
import java.util.concurrent.Flow.Publisher
import java.util.function.Consumer
import kotlin.math.roundToInt

/**
 * Hearth's devices in Android's device controls: the Quick Settings "Home" tile and the
 * power menu panel. Each control is one entity, grouped by Home Assistant's rooms. Lights and
 * fans toggle and slide, covers open and set position, locks lock, thermostats set temperature
 * and mode, media plays and sets volume, scenes run. A long press on any opens it in Hearth.
 *
 * Everything reads the same live state the app does: while the panel is open the service holds
 * the WebSocket session open, and actions take the same optimistic path, so a tile flips the
 * moment it's tapped.
 */
class HearthControlsService : ControlsProviderService() {
    private val app get() = application as HearthApp
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    /** Every controllable entity, for the "add controls" picker. */
    override fun createPublisherForAllAvailable(): Publisher<Control> = flow {
        if (app.ha.credentials.value == null) return@flow
        val release = app.ha.hold()
        try {
            val (entities, registry, config) = awaitSnapshot() ?: return@flow
            entities.values
                .filter { it.entityId !in registry.hidden && it.offeredAsControl() }
                .sortedWith(compareBy({ registry.areaOf(it.entityId)?.name ?: "~" }, { it.name.lowercase() }))
                .forEach { emit(stateless(it, registry, config)) }
        } finally {
            release()
        }
    }.asPublisher(scope.coroutineContext)

    /** The home page's favourites, suggested first when the user sets up the panel. */
    override fun createPublisherForSuggested(): Publisher<Control> = flow {
        if (app.ha.credentials.value == null) return@flow
        val pinned = app.settings.settings.first().pinned.orEmpty()
        val release = app.ha.hold()
        try {
            val (entities, registry, config) = awaitSnapshot() ?: return@flow
            pinned.mapNotNull { entities[it] }.filter { it.offeredAsControl() }
                .forEach { emit(stateless(it, registry, config)) }
        } finally {
            release()
        }
    }.asPublisher(scope.coroutineContext)

    /**
     * Live controls for [controlIds] while the panel shows them: each re-sent only when its
     * entity actually changes (snapshots keep unchanged entities as the same instance).
     */
    override fun createPublisherFor(controlIds: List<String>): Publisher<Control> {
        var release: (() -> Unit)? = null
        return flow {
            val last = HashMap<String, Any?>()
            app.ha.loaded.first { it }
            combine(app.ha.entities, app.ha.registry, app.ha.config) { e, r, c -> Triple(e, r, c) }
                .collect { (entities, registry, config) ->
                    for (id in controlIds) {
                        val entity = entities[id]
                        if (last.containsKey(id) && last[id] === entity) continue
                        last[id] = entity
                        emit(stateful(id, entity, registry, config))
                    }
                }
        }
            .onStart { release = app.ha.hold() }
            .onCompletion { release?.invoke() }
            .asPublisher(scope.coroutineContext)
    }

    override fun performControlAction(controlId: String, action: ControlAction, consumer: Consumer<Int>) {
        scope.launch {
            val release = app.ha.hold()
            try {
                val deadline = SystemClock.elapsedRealtime() + 10_000L
                var ok = false
                repeat(2) { attempt ->
                    val remaining = deadline - SystemClock.elapsedRealtime()
                    if (remaining <= 0 || !app.ha.awaitConnected(remaining)) return@repeat
                    val entity = app.ha.entities.value[controlId] ?: return@repeat
                    val result = perform(entity, action)
                    if (result.isSuccess) {
                        ok = true
                        return@repeat
                    }
                    if (attempt > 0 || !result.isTransportFailure()) return@repeat
                }
                consumer.accept(if (ok) ControlAction.RESPONSE_OK else ControlAction.RESPONSE_FAIL)
            } finally {
                release()
            }
        }
    }

    private suspend fun awaitSnapshot(): Triple<Map<String, EntityState>, Registry, HaConfig?>? {
        withTimeoutOrNull(12_000) { app.ha.loaded.first { it } } ?: return null
        // Rooms land just after states; worth a moment so the picker groups by room.
        withTimeoutOrNull(3_000) { app.ha.registry.first { it.areas.isNotEmpty() } }
        return Triple(app.ha.entities.value, app.ha.registry.value, app.ha.config.value)
    }

    // -----------------------------------------------------------------------------------------
    // Actions
    // -----------------------------------------------------------------------------------------

    private suspend fun perform(e: EntityState, action: ControlAction): Result<Unit> {
        val ha = app.ha
        val id = listOf(e.entityId)
        fun obj(block: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit) = buildJsonObject(block)
        return when (action) {
            is BooleanAction -> {
                val on = action.newState
                when (e.kind) {
                    EntityKind.Lock -> ha.call("lock", if (on) "lock" else "unlock", id, predict = { it.copy(state = if (on) "locking" else "unlocking") })
                    EntityKind.Cover -> ha.call("cover", if (on) "open_cover" else "close_cover", id, predict = { it.copy(state = if (on) "opening" else "closing") })
                    EntityKind.Media -> ha.call("media_player", if (on) "media_play" else "media_pause", id, predict = { it.copy(state = if (on) "playing" else "paused") })
                    else -> ha.call(e.domain, if (on) "turn_on" else "turn_off", id, predict = { it.copy(state = if (on) "on" else "off") })
                }
            }
            is FloatAction -> {
                val v = action.newValue
                val pct = v.roundToInt().coerceIn(0, 100)
                when (e.kind) {
                    EntityKind.Light ->
                        if (pct == 0) ha.call("light", "turn_off", id, predict = { it.copy(state = "off") })
                        else ha.call("light", "turn_on", id, obj { put("brightness_pct", pct) },
                            predict = { it.copy(state = "on").withAttr("brightness", JsonPrimitive((pct * 2.55f).roundToInt())) })
                    EntityKind.Fan -> ha.call("fan", "set_percentage", id, obj { put("percentage", pct) },
                        predict = { it.copy(state = if (pct == 0) "off" else "on").withAttr("percentage", JsonPrimitive(pct)) })
                    EntityKind.Cover -> ha.call("cover", "set_cover_position", id, obj { put("position", pct) },
                        predict = { it.withAttr("current_position", JsonPrimitive(pct)) })
                    EntityKind.Media -> ha.call("media_player", "volume_set", id, obj { put("volume_level", pct / 100f) },
                        predict = { it.withAttr("volume_level", JsonPrimitive(pct / 100f)) })
                    EntityKind.Climate -> ha.call(e.domain, "set_temperature", id, obj { put("temperature", v.toDouble()) },
                        predict = { it.withAttr("temperature", JsonPrimitive(v.toDouble())) })
                    else -> Result.failure(UnsupportedOperationException())
                }
            }
            is ModeAction -> {
                val mode = hvacFor(action.newMode, e.hvacModes) ?: return Result.failure(UnsupportedOperationException())
                ha.call("climate", "set_hvac_mode", id, obj { put("hvac_mode", mode) }, predict = { it.copy(state = mode) })
            }
            is CommandAction -> ha.call(e.domain, if (e.domain == "button" || e.domain == "input_button") "press" else "turn_on", id)
            else -> Result.failure(UnsupportedOperationException())
        }
    }

    // -----------------------------------------------------------------------------------------
    // Building controls
    // -----------------------------------------------------------------------------------------

    private fun EntityState.offeredAsControl(): Boolean =
        kind != EntityKind.Sensor && kind != EntityKind.Camera

    /** Long-pressing a control opens Hearth on that entity's controls. */
    private fun openIntent(entityId: String): PendingIntent {
        val intent = Intent(this, MainActivity::class.java)
            .setAction(Intent.ACTION_VIEW)
            .setData("hearth://entity/$entityId".toUri())
            .putExtra(MainActivity.EXTRA_ENTITY, entityId)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return PendingIntent.getActivity(this, entityId.hashCode(), intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun stateless(e: EntityState, registry: Registry, config: HaConfig?): Control =
        Control.StatelessBuilder(e.entityId, openIntent(e.entityId))
            .setTitle(e.name)
            .setSubtitle(subtitle(e))
            .setStructure(config?.locationName ?: "Home")
            .setZone(registry.areaOf(e.entityId)?.name ?: "Other")
            .setDeviceType(deviceType(e))
            .build()

    private fun stateful(id: String, e: EntityState?, registry: Registry, config: HaConfig?): Control {
        val builder = Control.StatefulBuilder(id, openIntent(id))
            .setStructure(config?.locationName ?: "Home")
            .setZone(registry.areaOf(id)?.name ?: "Other")
        if (e == null) {
            return builder.setTitle(id).setStatus(Control.STATUS_NOT_FOUND).setStatusText("Not found").build()
        }
        builder
            .setTitle(e.name)
            .setSubtitle(subtitle(e))
            .setDeviceType(deviceType(e))
            .setStatusText(e.stateLabel(config?.temperatureUnit ?: "°C"))
            .setStatus(if (e.state == "unavailable") Control.STATUS_DISABLED else Control.STATUS_OK)
            .setControlTemplate(template(e))
        // A coloured light lends the control its colour, as it does its tile.
        e.rgb?.takeIf { e.domain == "light" && e.isActive }?.let {
            builder.setCustomColor(ColorStateList.valueOf(0xFF000000.toInt() or it))
        }
        // Trivial things work from the lock screen (when the user allows it); doors and locks don't.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) builder.setAuthRequired(needsAuth(e))
        return builder.build()
    }

    private fun subtitle(e: EntityState): String = when (e.kind) {
        EntityKind.Activate -> when (e.domain) { "scene" -> "Scene"; "script" -> "Script"; else -> "Button" }
        else -> e.domain.replace('_', ' ').replaceFirstChar { it.uppercase() }
    }

    private fun needsAuth(e: EntityState): Boolean = when (e.kind) {
        EntityKind.Lock -> true
        EntityKind.Cover -> e.deviceClass in setOf("garage", "gate", "door")
        else -> false
    }

    private fun template(e: EntityState): ControlTemplate {
        val t = "${e.entityId}/t"
        val on = e.state == "on"
        return when (e.kind) {
            EntityKind.Light ->
                if (e.supportsBrightness) ToggleRangeTemplate(t, on, "Toggle", percentRange(e.entityId, if (on) (e.brightness ?: 1f) * 100 else 0f))
                else ToggleTemplate(t, ControlButton(on, "Toggle"))
            EntityKind.Fan ->
                if (e.supportsFanSpeed) ToggleRangeTemplate(t, on, "Toggle", percentRange(e.entityId, if (on) (e.percentage ?: 1f) * 100 else 0f))
                else ToggleTemplate(t, ControlButton(on, "Toggle"))
            EntityKind.Toggle -> ToggleTemplate(t, ControlButton(on, "Toggle"))
            EntityKind.Cover -> {
                val open = e.state == "open" || e.state == "opening"
                if (e.supportsPosition) ToggleRangeTemplate(t, open, if (open) "Close" else "Open", percentRange(e.entityId, (e.position ?: if (open) 1f else 0f) * 100))
                else ToggleTemplate(t, ControlButton(open, if (open) "Close" else "Open"))
            }
            EntityKind.Lock -> ToggleTemplate(t, ControlButton(e.state == "locked" || e.state == "locking", if (e.state == "locked") "Unlock" else "Lock"))
            EntityKind.Media -> {
                val playing = e.state == "playing"
                val vol = e.volume
                if (vol != null) ToggleRangeTemplate(t, playing, if (playing) "Pause" else "Play", percentRange(e.entityId, vol * 100))
                else ToggleTemplate(t, ControlButton(playing, if (playing) "Pause" else "Play"))
            }
            EntityKind.Climate -> climateTemplate(e, t)
            EntityKind.Activate -> StatelessTemplate(t)
            else -> ControlTemplate.getNoTemplateObject()
        }
    }

    private fun percentRange(id: String, value: Float) =
        RangeTemplate("$id/r", 0f, 100f, value.coerceIn(0f, 100f), 1f, "%.0f%%")

    private fun climateTemplate(e: EntityState, t: String): ControlTemplate {
        val min = e.minTemp.toFloat()
        val max = e.maxTemp.toFloat().coerceAtLeast(min + 1f)
        val target = e.targetTemperature?.toFloat()
        val inner = if (target != null) {
            RangeTemplate("${e.entityId}/r", min, max, target.coerceIn(min, max), e.tempStep.toFloat(), "%.1f°")
        } else {
            ControlTemplate.getNoTemplateObject()
        }
        var flags = 0
        e.hvacModes.forEach { m ->
            flags = flags or when (m) {
                "off" -> TemperatureControlTemplate.FLAG_MODE_OFF
                "heat" -> TemperatureControlTemplate.FLAG_MODE_HEAT
                "cool" -> TemperatureControlTemplate.FLAG_MODE_COOL
                "heat_cool", "auto" -> TemperatureControlTemplate.FLAG_MODE_HEAT_COOL
                else -> 0
            }
        }
        if (flags == 0) flags = TemperatureControlTemplate.FLAG_MODE_HEAT
        val mode = platformMode(e.state)
        val active = when (e.hvacAction) {
            "heating" -> TemperatureControlTemplate.MODE_HEAT
            "cooling" -> TemperatureControlTemplate.MODE_COOL
            null -> mode
            else -> TemperatureControlTemplate.MODE_OFF
        }
        return TemperatureControlTemplate(t, inner, mode, active, flags)
    }

    private fun platformMode(state: String) = when (state) {
        "off" -> TemperatureControlTemplate.MODE_OFF
        "heat" -> TemperatureControlTemplate.MODE_HEAT
        "cool" -> TemperatureControlTemplate.MODE_COOL
        "heat_cool", "auto" -> TemperatureControlTemplate.MODE_HEAT_COOL
        else -> TemperatureControlTemplate.MODE_UNKNOWN
    }

    /** The platform's mode as the Home Assistant hvac mode this thermostat actually offers. */
    private fun hvacFor(mode: Int, offered: List<String>): String? = when (mode) {
        TemperatureControlTemplate.MODE_OFF -> "off"
        TemperatureControlTemplate.MODE_HEAT -> "heat"
        TemperatureControlTemplate.MODE_COOL -> "cool"
        TemperatureControlTemplate.MODE_HEAT_COOL -> if ("heat_cool" in offered) "heat_cool" else "auto"
        else -> null
    }?.takeIf { it in offered }

    private fun deviceType(e: EntityState): Int = when (e.domain) {
        "light" -> DeviceTypes.TYPE_LIGHT
        "switch" -> if (e.deviceClass == "outlet") DeviceTypes.TYPE_OUTLET else DeviceTypes.TYPE_SWITCH
        "fan" -> DeviceTypes.TYPE_FAN
        "lock" -> DeviceTypes.TYPE_LOCK
        "climate" -> DeviceTypes.TYPE_THERMOSTAT
        "water_heater" -> DeviceTypes.TYPE_WATER_HEATER
        "humidifier" -> DeviceTypes.TYPE_HUMIDIFIER
        "valve" -> DeviceTypes.TYPE_VALVE
        "cover" -> when (e.deviceClass) {
            "garage" -> DeviceTypes.TYPE_GARAGE
            "gate" -> DeviceTypes.TYPE_GATE
            "door" -> DeviceTypes.TYPE_DOOR
            "window" -> DeviceTypes.TYPE_WINDOW
            "curtain" -> DeviceTypes.TYPE_CURTAIN
            "shutter" -> DeviceTypes.TYPE_SHUTTER
            "awning" -> DeviceTypes.TYPE_AWNING
            else -> DeviceTypes.TYPE_BLINDS
        }
        "media_player" -> if (e.deviceClass == "tv") DeviceTypes.TYPE_TV else DeviceTypes.TYPE_GENERIC_START_STOP
        "scene", "script", "button", "input_button" -> DeviceTypes.TYPE_ROUTINE
        else -> DeviceTypes.TYPE_GENERIC_ON_OFF
    }
}
