package xyz.draumaz.hearth.ha

import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import xyz.draumaz.hearth.ui.withAttr
import kotlin.math.roundToInt

/** The phone sliders and watch crown share the same zero and prediction behaviour. */
internal suspend fun HaRepository.setLevel(id: String, percent: Int, predict: Boolean): Result<Unit> {
    require(percent in 0..100)
    val light = id.startsWith("light.")
    require(light || id.startsWith("fan."))
    val off = percent == 0
    val prediction: (EntityState) -> EntityState = { entity ->
        val next = entity.copy(state = if (off) "off" else "on")
        when {
            !light -> next.withAttr("percentage", JsonPrimitive(percent))
            off -> next
            else -> next.withAttr("brightness", JsonPrimitive((percent * 2.55f).roundToInt()))
        }
    }
    val guess = prediction.takeIf { predict }
    return when {
        !light -> call("fan", "set_percentage", listOf(id), buildJsonObject { put("percentage", percent) }, guess)
        off -> call("light", "turn_off", listOf(id), predict = guess)
        else -> call("light", "turn_on", listOf(id), buildJsonObject { put("brightness_pct", percent) }, guess)
    }
}
