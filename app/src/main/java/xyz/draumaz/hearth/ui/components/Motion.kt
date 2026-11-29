package xyz.draumaz.hearth.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.flow.first
import kotlin.coroutines.coroutineContext

/**
 * The M3 Expressive spring tokens, as Sustenance uses them, plus two bouncier ones for the
 * playful bits (shape morphs, squish-and-release).
 */
object ExpressiveSprings {
    fun <T> fastSpatial(visibilityThreshold: T? = null) = spring(0.6f, 800f, visibilityThreshold)
    fun <T> defaultSpatial(visibilityThreshold: T? = null) = spring(0.8f, 380f, visibilityThreshold)
    fun <T> slowSpatial(visibilityThreshold: T? = null) = spring(0.8f, 200f, visibilityThreshold)
    fun <T> defaultEffects(visibilityThreshold: T? = null) = spring(1f, 1600f, visibilityThreshold)
    fun <T> fastEffects(visibilityThreshold: T? = null) = spring(1f, 3800f, visibilityThreshold)
    fun <T> bouncy(visibilityThreshold: T? = null) =
        spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMediumLow, visibilityThreshold)
    /** For squish-and-release: underdamped enough to wobble once past rest. */
    fun <T> jelly(visibilityThreshold: T? = null) = spring(0.38f, 520f, visibilityThreshold)
}

/**
 * Squishes the component while it's held and springs it back on release, overshooting a
 * little. Read in the draw phase only.
 */
@Composable
fun Modifier.pressScale(interactionSource: InteractionSource, pressed: Float = 0.92f): Modifier {
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        if (isPressed) pressed else 1f,
        ExpressiveSprings.fastSpatial(),
        label = "pressScale",
    )
    return graphicsLayer { scaleX = scale; scaleY = scale }
}

/**
 * True while a list is scrolling. Idle spins hold still meanwhile, as in Lexeme: each would
 * otherwise redraw every frame, and the scroll needs that frame time more than a badge does.
 */
val LocalSpinPaused = staticCompositionLocalOf<State<Boolean>> { mutableStateOf(false) }

/** False when the user turned ambient motion off in settings. */
val LocalAmbientMotion = staticCompositionLocalOf { true }

/**
 * An endless turn, in degrees, at [degreesPerSecond] (negative turns the other way). Changes of
 * speed ease in, so a fan stepped from 30% to 90% visibly winds up rather than jumping.
 *
 * Adapted from Lexeme's rememberSpin: it stops with weight (thrown on past its stopping point
 * into an underdamped spring, like a wheel slammed to a halt) when [running] goes false or a
 * scroll pauses it, requests no frames at all while stopped, and honours the system animation
 * scale (with animations off it never turns).
 */
@Composable
fun rememberSpin(degreesPerSecond: Float, running: Boolean = true, pausable: Boolean = true): State<Float> {
    val paused = LocalSpinPaused.current
    val ambient = LocalAmbientMotion.current
    val angle = remember { mutableFloatStateOf(0f) }
    val target by rememberUpdatedState(degreesPerSecond)
    val turned = remember { booleanArrayOf(false) }
    val active = running && ambient
    LaunchedEffect(active, pausable, paused) {
        val scale = coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
        if (scale <= 0f) return@LaunchedEffect
        if (!active) {
            if (turned[0]) slamToStop(angle, if (target < 0) -1f else 1f)
            turned[0] = false
            return@LaunchedEffect
        }
        var speed = 0f
        var last = -1L
        while (true) {
            if (pausable && paused.value) {
                if (turned[0]) slamToStop(angle, if (target < 0) -1f else 1f)
                turned[0] = false
                speed = 0f
                snapshotFlow { paused.value }.first { !it }
                last = -1L
            }
            withFrameNanos { now ->
                if (last >= 0) {
                    val dt = (now - last) / 1_000_000_000f / scale
                    // First-order ease toward the target speed: about 0.5 s to wind up.
                    speed += (target - speed) * (1f - kotlin.math.exp(-dt * 5f))
                    angle.floatValue = (angle.floatValue + speed * dt) % 360f
                    turned[0] = true
                }
                last = now
            }
        }
    }
    return angle
}

private suspend fun slamToStop(angle: MutableFloatState, direction: Float) {
    val slam = Animatable(angle.floatValue)
    slam.animateTo(
        angle.floatValue + direction * 14f,
        spring(dampingRatio = 0.32f, stiffness = Spring.StiffnessMediumLow),
        initialVelocity = direction * 420f,
    ) { angle.floatValue = value % 360f }
}
