package xyz.draumaz.hearth.ha

import androidx.compose.runtime.Immutable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** The ways a pan-tilt-zoom camera can be nudged. */
enum class PtzMove { Up, Down, Left, Right, ZoomIn, ZoomOut, Home }

/** One nudge: the Home Assistant service call that performs it. */
@Immutable
data class PtzCall(val domain: String, val service: String, val entityId: String, val data: JsonObject = JsonObject(emptyMap()))

@Immutable
data class Ptz(val moves: Map<PtzMove, PtzCall>) {
    operator fun get(move: PtzMove): PtzCall? = moves[move]
    val canPanTilt get() = PtzMove.Up in moves || PtzMove.Down in moves || PtzMove.Left in moves || PtzMove.Right in moves
    val canZoom get() = PtzMove.ZoomIn in moves || PtzMove.ZoomOut in moves
}

/**
 * Home Assistant has no camera PTZ service of its own; each integration offers it its own way.
 * In order of preference:
 * - button entities on the camera's device named for a direction (Reolink's "PTZ left",
 *   Tapo Control's "Move up", and most others that model PTZ as buttons);
 * - the ONVIF integration's `onvif.ptz` service;
 * - Tapo Control's `tapo_control.ptz` service.
 * Null when the camera can't be moved at all.
 */
fun ptzFor(cameraId: String, registry: Registry, entities: Map<String, EntityState>): Ptz? {
    val moves = LinkedHashMap<PtzMove, PtzCall>()

    registry.entityDevice[cameraId]?.let { device ->
        entities.values
            .filter { it.domain == "button" && registry.entityDevice[it.entityId] == device }
            .sortedBy { it.entityId }
            .forEach { button ->
                val move = classify(button.entityId.substringAfter('.') + " " + button.name) ?: return@forEach
                moves.putIfAbsent(move, PtzCall("button", "press", button.entityId))
            }
    }
    if (moves.isNotEmpty()) return Ptz(moves)

    val service = when (registry.entityPlatform[cameraId]) {
        "onvif" -> "onvif"
        "tapo_control" -> "tapo_control"
        else -> return null
    }
    fun move(key: String, value: String) = PtzCall(service, "ptz", cameraId, buildJsonObject { put(key, value) })
    moves[PtzMove.Up] = move("tilt", "UP")
    moves[PtzMove.Down] = move("tilt", "DOWN")
    moves[PtzMove.Left] = move("pan", "LEFT")
    moves[PtzMove.Right] = move("pan", "RIGHT")
    if (service == "onvif") {
        moves[PtzMove.ZoomIn] = move("zoom", "ZOOM_IN")
        moves[PtzMove.ZoomOut] = move("zoom", "ZOOM_OUT")
    }
    return Ptz(moves)
}

/** Which nudge a button's id and name describe, judged by whole words. */
internal fun classify(label: String): PtzMove? {
    val words = label.lowercase().split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }.toSet()
    if (words.any { it in NotPtz }) return null
    return when {
        "zoom" in words && "in" in words -> PtzMove.ZoomIn
        "zoom" in words && "out" in words -> PtzMove.ZoomOut
        "zoomin" in words -> PtzMove.ZoomIn
        "zoomout" in words -> PtzMove.ZoomOut
        "up" in words -> PtzMove.Up
        "down" in words -> PtzMove.Down
        "left" in words -> PtzMove.Left
        "right" in words -> PtzMove.Right
        "home" in words && words.any { it in PtzWords } -> PtzMove.Home
        else -> null
    }
}

private val PtzWords = setOf("ptz", "move", "pan", "tilt", "go", "position", "preset")

/** Buttons that mention a direction but don't move the camera. */
private val NotPtz = setOf("volume", "brightness", "speaker", "reboot", "restart", "update", "calibrate", "calibration", "focus")
