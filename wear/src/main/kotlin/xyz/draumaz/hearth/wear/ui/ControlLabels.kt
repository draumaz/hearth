package xyz.draumaz.hearth.wear.ui

import xyz.draumaz.hearth.shared.EntityActionRequest
import xyz.draumaz.hearth.shared.HaEntityConfig
import xyz.draumaz.hearth.shared.HaEntityState

internal fun controlLabel(entity: HaEntityConfig, state: HaEntityState?): String = when {
    state?.state == "unavailable" -> "Unavailable"
    entity.isMomentary -> when (entity.domain) {
        "scene" -> "Activate"
        "script" -> "Run"
        else -> "Press"
    }
    state == null -> "Waiting"
    state.isOn && state.levelPercent != null && state.levelPercent != 0 -> "${state.levelPercent}%"
    else -> state.state.replace('_', ' ').replaceFirstChar { it.uppercaseChar() }
}

// Scenes and buttons can legitimately report "unknown" until first activated.
internal fun HaEntityConfig.canRun(state: HaEntityState?): Boolean = when {
    state?.state == "unavailable" -> false
    isMomentary -> true
    state == null || state.isUnavailable -> false
    domain == "lock" -> state.state == "locked" || state.state == "unlocked" || state.state == "open"
    state.state in movingStates -> false
    else -> true
}

private val movingStates = setOf("opening", "closing", "locking", "unlocking")

internal fun HaEntityConfig.actionFor(shown: HaEntityState?) = EntityActionRequest(
    entityId, domain, shown?.state, shown?.lastUpdatedEpochMs?.takeIf { domain == "lock" },
)
