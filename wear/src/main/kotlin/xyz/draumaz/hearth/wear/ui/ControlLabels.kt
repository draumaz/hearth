package xyz.draumaz.hearth.wear.ui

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
    else -> state.state.replace('_', ' ').replaceFirstChar { it.uppercaseChar() }
}

// Scenes and buttons can legitimately report "unknown" until first activated.
internal fun HaEntityConfig.canRun(state: HaEntityState?): Boolean = when {
    state?.state == "unavailable" -> false
    isMomentary -> true
    state == null || state.isUnavailable -> false
    state.state in movingStates -> false
    else -> true
}

private val movingStates = setOf("opening", "closing", "locking", "unlocking")
