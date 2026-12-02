package xyz.draumaz.hearth.ha

import xyz.draumaz.hearth.shared.EntityActionRequest
import xyz.draumaz.hearth.shared.HaServiceMapper

/**
 * What a one-tap button (the watch's controls tile, the home screen controls widget) does to
 * [entityId]: the shared mapper's service for its state, read from the live session rather than
 * the button's (possibly stale) [knownState], with the outcome shown optimistically.
 */
suspend fun HaRepository.quickAction(entityId: String, knownState: String?): Result<Unit> {
    val live = entities.value[entityId]
    val request = EntityActionRequest(entityId = entityId, currentState = live?.state ?: knownState)
    val call = HaServiceMapper.resolveAction(request)
    val predicted = predictedState(call.service)?.takeIf { request.domain != "button" }
    return call(
        call.domain, call.service, listOf(entityId),
        predict = predicted?.let { s -> { e -> e.copy(state = s) } },
    )
}

/** The state a quick action's [service] should leave its entity in, as far as it can be guessed. */
fun predictedState(service: String): String? = when (service) {
    "turn_on" -> "on"
    "turn_off" -> "off"
    "lock" -> "locking"
    "unlock" -> "unlocking"
    "open_cover" -> "opening"
    "close_cover" -> "closing"
    else -> null
}
