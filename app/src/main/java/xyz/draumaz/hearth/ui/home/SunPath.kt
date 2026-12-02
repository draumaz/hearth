package xyz.draumaz.hearth.ui.home

import java.time.Duration
import java.time.Instant
import java.time.OffsetDateTime

/**
 * Where the sun is in its day, or the night in its night: [progress] (0–1) from [start] to
 * [end], which are sunrise and sunset by day and sunset and sunrise by night.
 */
data class SunPath(val day: Boolean, val progress: Float, val start: Instant, val end: Instant)

/**
 * Works out [SunPath] from Home Assistant's `sun.sun`: its state and its next rising and
 * setting. While the sun is up its next rising is tomorrow's, so today's is taken as a day
 * before that (and likewise last night's setting); a minute or two out, which a glance at a
 * dotted arc won't show.
 */
fun sunPath(state: String?, nextRising: String?, nextSetting: String?, now: Instant): SunPath? {
    val rise = nextRising?.let(::parseInstant) ?: return null
    val set = nextSetting?.let(::parseInstant) ?: return null
    val day = when (state) {
        "above_horizon" -> true
        "below_horizon" -> false
        else -> return null
    }
    val start = if (day) rise.minus(Duration.ofDays(1)) else set.minus(Duration.ofDays(1))
    val end = if (day) set else rise
    val span = Duration.between(start, end).toMillis().toFloat()
    if (span <= 0f) return null
    val progress = (Duration.between(start, now).toMillis() / span).coerceIn(0f, 1f)
    return SunPath(day, progress, start, end)
}

private fun parseInstant(text: String): Instant? = try {
    OffsetDateTime.parse(text).toInstant()
} catch (_: Exception) {
    null
}
