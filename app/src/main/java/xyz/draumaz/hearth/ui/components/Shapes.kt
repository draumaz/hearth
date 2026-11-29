package xyz.draumaz.hearth.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.toPath
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.Morph
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin

/**
 * Fills the morph between two expressive shapes at [progress], turned by [rotation] degrees.
 * All three are read while drawing, so endless morphs and spins never recompose. From Lexeme.
 */
fun Modifier.morphBackground(
    color: () -> Color,
    morph: () -> Morph,
    progress: () -> Float = { 0f },
    rotation: () -> Float = { 0f },
): Modifier = drawWithCache {
    val path = Path()
    val matrix = Matrix()
    onDrawBehind {
        path.rewind()
        morph().toPath(progress(), path)
        matrix.reset()
        matrix.scale(size.width, size.height)
        path.transform(matrix)
        rotate(rotation()) { drawPath(path, color()) }
    }
}

/**
 * Hearth's mark: an expressive shape that keeps morphing through the shape set and slowly
 * turning, with [icon] riding on top. After Lexeme's hero: a tap gives a bouncy squish; holding
 * charges it (it swells, jiggles faster and spins up, ticking quicker and quicker) until it
 * pops with a ripple and a thud, once per hold.
 */
@Composable
fun HearthMark(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    size: Dp = 140.dp,
    container: Color = MaterialTheme.colorScheme.primaryContainer,
    content: Color = MaterialTheme.colorScheme.onPrimaryContainer,
    onPop: () -> Unit = {},
) {
    val shapes = remember {
        listOf(
            MaterialShapes.Cookie9Sided, MaterialShapes.Sunny, MaterialShapes.Flower,
            MaterialShapes.Cookie12Sided, MaterialShapes.SoftBurst, MaterialShapes.Clover4Leaf,
        )
    }
    val morphs = remember { shapes.indices.map { Morph(shapes[it], shapes[(it + 1) % shapes.size]) } }
    val loop = rememberInfiniteTransition(label = "mark")
    val phase by loop.animateFloat(
        0f, shapes.size.toFloat(),
        infiniteRepeatable(tween(shapes.size * 2400, easing = LinearEasing), RepeatMode.Restart),
        label = "phase",
    )
    val spin by rememberSpin(15f, pausable = false)
    val squish = remember { Animatable(1f) }
    val charge = remember { Animatable(0f) }
    val jiggle = remember { mutableFloatStateOf(0f) }
    val boost = remember { mutableFloatStateOf(0f) }
    val bursts = remember { mutableStateListOf<Animatable<Float, *>>() }
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()
    val ripple = MaterialTheme.colorScheme.primary

    fun pop() {
        haptics.thud()
        onPop()
        scope.launch {
            squish.snapTo(0.62f)
            squish.animateTo(1f, spring(dampingRatio = 0.32f, stiffness = 420f))
        }
        val burst = Animatable(0f)
        bursts += burst
        scope.launch {
            burst.animateTo(1f, tween(420, easing = LinearEasing))
            bursts -= burst
        }
    }

    Box(
        modifier
            .size(size)
            .drawWithContent {
                bursts.forEach { drawBurst(it.value, ripple) }
                drawContent()
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        var popped = false
                        val charging = scope.launch {
                            var last = withFrameNanos { it }
                            var held = 0f
                            var tick = 0f
                            while (!popped) {
                                val now = withFrameNanos { it }
                                val dt = (now - last) / 1_000_000f
                                last = now
                                held += dt
                                val c = (held / ChargeMs).coerceIn(0f, 1f)
                                charge.snapTo(c)
                                jiggle.floatValue += dt * (0.012f + 0.05f * c * c)
                                boost.floatValue += dt * 0.9f * c * c
                                tick += dt
                                if (tick > 150f - 100f * c) {
                                    tick = 0f
                                    haptics.tick()
                                }
                                if (c >= 1f) {
                                    pop()
                                    popped = true
                                    charge.snapTo(0f)
                                }
                            }
                        }
                        val released = tryAwaitRelease()
                        charging.cancel()
                        scope.launch { charge.animateTo(0f, spring(dampingRatio = 0.4f, stiffness = 600f)) }
                        if (released && !popped) {
                            haptics.confirm()
                            scope.launch {
                                squish.snapTo(0.78f)
                                squish.animateTo(1f, spring(dampingRatio = 0.3f, stiffness = 500f))
                            }
                        }
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val c = charge.value
                    val swell = squish.value * (1f + 0.16f * c)
                    val wobble = sin(jiggle.floatValue * 2f * PI.toFloat()) * 0.07f * c
                    scaleX = swell * (1f + wobble)
                    scaleY = swell * (1f - wobble)
                }
                .morphBackground(
                    color = { container },
                    morph = { morphs[phase.toInt().coerceIn(0, shapes.lastIndex)] },
                    progress = {
                        val index = phase.toInt().coerceIn(0, shapes.lastIndex)
                        FastOutSlowInEasing.transform(((phase - index - 0.6f) / 0.4f).coerceIn(0f, 1f))
                    },
                    rotation = { spin + boost.floatValue },
                )
        )
        Icon(
            icon, null,
            Modifier
                .size(size * 0.46f)
                .graphicsLayer {
                    val c = charge.value
                    val s = squish.value * (1f + 0.1f * c)
                    scaleX = s; scaleY = s
                    rotationZ = sin(jiggle.floatValue * 2f * PI.toFloat() + 1f) * 6f * c
                },
            tint = content,
        )
    }
}

private const val ChargeMs = 720f

private fun DrawScope.drawBurst(p: Float, color: Color) {
    if (p >= 1f) return
    val r = size.minDimension / 2f
    val eased = 1f - (1f - p).pow(3)
    drawCircle(
        color.copy(alpha = 0.55f * (1f - p)),
        radius = r * (0.85f + 0.55f * eased),
        style = Stroke(width = r * 0.12f * (1f - p)),
    )
}
