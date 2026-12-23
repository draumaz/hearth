package xyz.draumaz.hearth.ui

import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import xyz.draumaz.hearth.HearthApp
import xyz.draumaz.hearth.data.Settings
import xyz.draumaz.hearth.ha.EntityKind
import xyz.draumaz.hearth.ha.EntityState
import xyz.draumaz.hearth.ha.HaRepository
import xyz.draumaz.hearth.ha.Ptz
import xyz.draumaz.hearth.ha.PtzCall
import xyz.draumaz.hearth.ha.TokenQrParser
import xyz.draumaz.hearth.tiles.EntityTileService
import xyz.draumaz.hearth.ha.ptzFor
import kotlin.math.roundToInt

/** A snackbar's worth of news, with an optional action (usually Undo). */
class UiMessage(val text: String, val actionLabel: String? = null, val action: (() -> Unit)? = null)

class HearthViewModel(private val app: HearthApp) : ViewModel() {
    private val ha: HaRepository = app.ha
    private val store = app.settings

    val credentials = ha.credentials
    val connection = ha.connection
    val entities = ha.entities
    val registry = ha.registry
    val config = ha.config
    val loaded = ha.loaded
    val settings: StateFlow<Settings?> = store.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** An entity something outside the app (a device control or Quick Settings tile) asked to open. */
    private val _openRequest = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
    val openRequest: StateFlow<String?> = _openRequest

    fun requestOpen(entityId: String) { _openRequest.value = entityId }
    fun consumeOpenRequest() { _openRequest.value = null }

    /** Quick Settings asked to show Home behind an incoming modal (e.g. an unbound tile's picker). */
    private val _homeRequest = kotlinx.coroutines.flow.MutableStateFlow(false)
    val homeRequest: StateFlow<Boolean> = _homeRequest

    fun consumeHomeRequest() { _homeRequest.value = false }

    /** A Quick Settings tile slot whose entity picker should show. */
    private val _tilePick = kotlinx.coroutines.flow.MutableStateFlow<Int?>(null)
    val tilePick: StateFlow<Int?> = _tilePick

    fun pickTile(slot: Int?) { _tilePick.value = slot }

    /** A Quick Settings tile long-pressed (or tapped unbound): its entity, or its picker. */
    fun openTile(slot: Int) = viewModelScope.launch {
        if (slot !in 1..EntityTileService.SlotCount) return@launch
        val id = store.settings.first().qsTiles[slot]
        if (id == null) {
            _homeRequest.value = true
            _openRequest.value = null
            _tilePick.value = slot
        } else {
            _tilePick.value = null
            requestOpen(id)
        }
    }

    fun setQsTile(slot: Int, id: String?) = viewModelScope.launch {
        store.setQsTile(slot, id)
        EntityTileService.refresh(app, slot)
    }

    private val _messages = MutableSharedFlow<UiMessage>(extraBufferCapacity = 4)
    val messages = _messages.asSharedFlow()

    init {
        // First run: fill the home page with a sensible handful rather than leaving it empty.
        viewModelScope.launch {
            combine(settings, loaded, registry) { s, l, r -> Triple(s, l, r) }
                .filter { (s, l, _) -> s != null && s.pinned == null && l }
                .first()
            delay(1200) // give the registry a moment to land, so the picks spread over rooms
            if (settings.value?.pinned == null) store.setPinned(defaultPins())
        }
    }

    private fun defaultPins(): List<String> {
        val hidden = registry.value.hidden
        val priority = listOf("light", "climate", "lock", "cover", "fan", "media_player", "switch", "scene")
        return entities.value.values
            .filter { it.entityId !in hidden && it.domain in priority && !it.isUnavailable }
            .sortedWith(compareBy({ priority.indexOf(it.domain) }, { it.name.lowercase() }))
            .take(10)
            .map { it.entityId }
    }

    // ---------------------------------------------------------------------------------------
    // Taps
    // ---------------------------------------------------------------------------------------

    /** What a plain tap does. Returns whether it acted (otherwise the caller opens controls). */
    fun tap(e: EntityState): Boolean {
        if (!e.kind.tapActs || e.state == "unavailable") return false
        when (e.kind) {
            EntityKind.Light, EntityKind.Toggle, EntityKind.Fan ->
                call(e.domain, "toggle", e) { it.copy(state = if (it.state == "on") "off" else "on") }
            EntityKind.Cover -> call("cover", "toggle", e) {
                it.copy(state = if (it.state == "open" || it.state == "opening") "closing" else "opening")
            }
            EntityKind.Lock -> toggleLock(e)
            EntityKind.Media -> call("media_player", "media_play_pause", e) {
                it.copy(state = if (it.state == "playing") "paused" else "playing")
            }
            EntityKind.Activate -> activate(e)
            else -> return false
        }
        return true
    }

    fun setOn(e: EntityState, on: Boolean) =
        call(e.domain, if (on) "turn_on" else "turn_off", e) { it.copy(state = if (on) "on" else "off") }

    fun toggleLock(e: EntityState) {
        val unlock = e.state == "locked"
        call("lock", if (unlock) "unlock" else "lock", e) { it.copy(state = if (unlock) "unlocking" else "locking") }
    }

    /** A camera's pan/tilt/zoom controls, if its integration offers any (see [ptzFor]). */
    fun ptz(cameraId: String): Ptz? = ptzFor(cameraId, ha.registry.value, ha.entities.value)

    fun nudge(call: PtzCall) {
        viewModelScope.launch { report(ha.call(call.domain, call.service, listOf(call.entityId), call.data)) }
    }

    fun activate(e: EntityState) {
        val service = when (e.domain) {
            "button", "input_button" -> "press"
            else -> "turn_on"
        }
        call(e.domain, service, e)
    }

    // ---------------------------------------------------------------------------------------
    // Continuous controls. Sliders call these as they move; each entity's calls run one at a
    // time, and only the newest waiting value is sent, so a fast drag never queues up a backlog.
    // ---------------------------------------------------------------------------------------

    /**
     * Levels being dragged right now (brightness, fan speed) by entity id, from any slider or
     * scrub, so every view of the entity (the tile behind a sheet, its glow) follows the finger
     * frame by frame instead of stepping with each throttled call Home Assistant confirms.
     * Kept a moment past the finger lifting, until the final call's prediction takes over.
     */
    val dragLevels = androidx.compose.runtime.mutableStateMapOf<String, Float>()
    private val dragRelease = HashMap<String, Job>()

    /**
     * Each camera's last picture, kept across screen changes so returning to a card or opening
     * full screen holds the previous frame until a fresh one arrives instead of flashing a spinner.
     */
    val cameraFrames = mutableStateMapOf<String, ImageBitmap>()

    private fun holdLevel(id: String, value: Float, final: Boolean) {
        dragRelease.remove(id)?.cancel()
        dragLevels[id] = value
        if (final) dragRelease[id] = viewModelScope.launch { delay(600); dragLevels.remove(id) }
    }

    fun setBrightness(e: EntityState, value: Float, final: Boolean) {
        holdLevel(e.entityId, value, final)
        val pct = (value * 100).roundToInt().coerceIn(0, 100)
        live("${e.entityId}/brightness", final) {
            if (pct == 0) ha.call("light", "turn_off", listOf(e.entityId), predict = predictIf(final) { it.copy(state = "off") })
            else ha.call(
                "light", "turn_on", listOf(e.entityId), buildJsonObject { put("brightness_pct", pct) },
                predict = predictIf(final) { it.copy(state = "on").withAttr("brightness", JsonPrimitive((pct * 2.55f).roundToInt())) },
            )
        }
    }

    fun setColorTemp(e: EntityState, kelvin: Int, final: Boolean) = live("${e.entityId}/ct", final) {
        ha.call("light", "turn_on", listOf(e.entityId), buildJsonObject { put("color_temp_kelvin", kelvin) },
            predict = predictIf(final) { it.copy(state = "on").withAttr("color_temp_kelvin", JsonPrimitive(kelvin)) })
    }

    fun setColor(e: EntityState, rgb: Int) = live("${e.entityId}/rgb", true) {
        val list = JsonArray(listOf(rgb shr 16 and 0xFF, rgb shr 8 and 0xFF, rgb and 0xFF).map(::JsonPrimitive))
        ha.call("light", "turn_on", listOf(e.entityId), buildJsonObject { put("rgb_color", list) },
            predict = { it.copy(state = "on").withAttr("rgb_color", list) })
    }

    fun setFanSpeed(e: EntityState, value: Float, final: Boolean) {
        holdLevel(e.entityId, value, final)
        val pct = (value * 100).roundToInt().coerceIn(0, 100)
        live("${e.entityId}/fan", final) {
            ha.call("fan", "set_percentage", listOf(e.entityId), buildJsonObject { put("percentage", pct) },
                predict = predictIf(final) { it.copy(state = if (pct == 0) "off" else "on").withAttr("percentage", JsonPrimitive(pct)) })
        }
    }

    fun setCoverPosition(e: EntityState, value: Float, final: Boolean) {
        val pct = (value * 100).roundToInt().coerceIn(0, 100)
        live("${e.entityId}/position", final) {
            ha.call("cover", "set_cover_position", listOf(e.entityId), buildJsonObject { put("position", pct) },
                predict = predictIf(final) { it.withAttr("current_position", JsonPrimitive(pct)) })
        }
    }

    fun coverCommand(e: EntityState, service: String) = call("cover", service, e) {
        when (service) {
            "open_cover" -> it.copy(state = "opening")
            "close_cover" -> it.copy(state = "closing")
            else -> null
        }
    }

    fun setVolume(e: EntityState, value: Float, final: Boolean) = live("${e.entityId}/volume", final) {
        ha.call("media_player", "volume_set", listOf(e.entityId), buildJsonObject { put("volume_level", value.coerceIn(0f, 1f)) },
            predict = predictIf(final) { it.withAttr("volume_level", JsonPrimitive(value)) })
    }

    fun mediaCommand(e: EntityState, service: String) = call("media_player", service, e)

    private val climateJobs = HashMap<String, Job>()

    /** Taps on + and − land here; the last one wins after a short pause, so five taps are one call. */
    fun setTargetTemperature(e: EntityState, value: Double) {
        climateJobs[e.entityId]?.cancel()
        climateJobs[e.entityId] = viewModelScope.launch {
            delay(700)
            report(ha.call(e.domain, "set_temperature", listOf(e.entityId), buildJsonObject { put("temperature", value) },
                predict = { it.withAttr("temperature", JsonPrimitive(value)) }))
        }
    }

    fun setHvacMode(e: EntityState, mode: String) =
        call("climate", "set_hvac_mode", e, buildJsonObject { put("hvac_mode", mode) }) { it.copy(state = mode) }

    /** Every light that's on, off, with an Undo that turns exactly those back on. */
    fun allLightsOff() {
        val on = entities.value.values.filter { it.domain == "light" && it.state == "on" && it.entityId !in registry.value.hidden }
        if (on.isEmpty()) return
        val ids = on.map { it.entityId }
        viewModelScope.launch {
            val r = ha.call("light", "turn_off", ids, predict = { it.copy(state = "off") })
            if (r.isSuccess) {
                _messages.emit(UiMessage("Turned off ${ids.size} light${if (ids.size == 1) "" else "s"}", "Undo") {
                    viewModelScope.launch { ha.call("light", "turn_on", ids, predict = { it.copy(state = "on") }) }
                })
            } else report(r)
        }
    }

    private fun call(
        domain: String, service: String, e: EntityState, data: JsonObject = JsonObject(emptyMap()),
        predict: ((EntityState) -> EntityState?)? = null,
    ) {
        viewModelScope.launch { report(ha.call(domain, service, listOf(e.entityId), data, predict)) }
    }

    private class LiveCall(val final: Boolean, val block: suspend () -> Result<Unit>)
    private val liveFlows = HashMap<String, MutableSharedFlow<LiveCall>>()

    private fun live(key: String, final: Boolean, block: suspend () -> Result<Unit>) {
        val flow = liveFlows.getOrPut(key) {
            MutableSharedFlow<LiveCall>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST).also { f ->
                // Errors from mid-drag values are noise; only the value the finger lifted on reports.
                viewModelScope.launch { f.collect { c -> val r = c.block(); if (c.final) report(r) } }
            }
        }
        flow.tryEmit(LiveCall(final, block))
    }

    private fun predictIf(final: Boolean, p: (EntityState) -> EntityState?) = if (final) p else null

    private suspend fun report(r: Result<Unit>) {
        r.exceptionOrNull()?.let { _messages.emit(UiMessage(it.message ?: "Home Assistant couldn't do that")) }
    }

    // ---------------------------------------------------------------------------------------
    // Home page arrangement and settings
    // ---------------------------------------------------------------------------------------

    fun isPinned(id: String) = settings.value?.pinned?.contains(id) == true

    fun togglePin(id: String) = viewModelScope.launch {
        val current = settings.value?.pinned.orEmpty()
        store.setPinned(if (id in current) current - id else current + id)
    }

    fun setPinned(ids: List<String>) = viewModelScope.launch { store.setPinned(ids) }
    fun setTileSpan(id: String, span: xyz.draumaz.hearth.data.TileSpan?) = viewModelScope.launch { store.setTileSpan(id, span) }
    fun setEntityIcon(id: String, glyph: String?) = viewModelScope.launch {
        store.setEntityIcon(id, glyph)
        settings.value?.qsTiles.orEmpty().forEach { (slot, entityId) ->
            if (entityId == id) EntityTileService.refresh(app, slot)
        }
    }
    fun setCameras(ids: List<String>?) = viewModelScope.launch { store.setCameras(ids) }
    fun setCameraName(id: String, name: String?) = viewModelScope.launch { store.setCameraName(id, name) }
    fun setWatchEntities(ids: List<String>?) = viewModelScope.launch { store.setWatchEntities(ids) }
    fun setWatchCamera(id: String?) = viewModelScope.launch { store.setWatchCamera(id) }
    fun setWidgetEntities(ids: List<String>?) = viewModelScope.launch { store.setWidgetEntities(ids) }
    fun setWidgetCamera(id: String?) = viewModelScope.launch { store.setWidgetCamera(id) }
    fun setWatchCameraRefresh(sec: Int) = viewModelScope.launch { store.setWatchCameraRefresh(sec) }
    fun setWatchCameraQuality(preset: String) = viewModelScope.launch { store.setWatchCameraQuality(preset) }
    fun setCameraRefresh(sec: Int) = viewModelScope.launch { store.setCameraRefresh(sec) }
    fun setAmbientMotion(on: Boolean) = viewModelScope.launch { store.setAmbientMotion(on) }
    fun setSunArc(on: Boolean) = viewModelScope.launch { store.setSunArc(on) }
    fun setDevicesByType(on: Boolean) = viewModelScope.launch { store.setDevicesByType(on) }
    fun setSectionCollapsed(key: String, collapsed: Boolean) = viewModelScope.launch { store.setSectionCollapsed(key, collapsed) }
    fun setDynamicColor(on: Boolean) = viewModelScope.launch { store.setDynamicColor(on) }

    // ---------------------------------------------------------------------------------------
    // Connection
    // ---------------------------------------------------------------------------------------

    suspend fun test(url: String, token: String) = ha.test(url, token)
    fun signIn(url: String, token: String) = ha.signIn(url, token)
    fun retry() = ha.retryNow()
    fun signOut() = viewModelScope.launch {
        ha.signOut()
        store.clear()
        cameraFrames.clear()
    }

    fun parseQr(raw: String) = TokenQrParser.parse(raw)

    suspend fun cameraSnapshot(id: String, width: Int) = ha.cameraSnapshot(id, width)
    fun cameraStream(id: String, width: Int) = ha.cameraStream(id, width)
    suspend fun picture(path: String, width: Int) = ha.picture(path, width)

    companion object {
        fun factory(app: HearthApp) = viewModelFactory { initializer { HearthViewModel(app) } }
    }
}

/** This entity under the nickname the user gave it, if any (cameras, for now). */
fun EntityState.nicknamed(settings: Settings?): EntityState =
    settings?.cameraNames?.get(entityId)?.let { withAttr("friendly_name", JsonPrimitive(it)) } ?: this

fun EntityState.withAttr(key: String, value: JsonElement): EntityState =
    copy(attributes = JsonObject(attributes + (key to value)))
