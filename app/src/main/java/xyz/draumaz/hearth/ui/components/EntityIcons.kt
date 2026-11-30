package xyz.draumaz.hearth.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import xyz.draumaz.hearth.ha.EntityKind
import xyz.draumaz.hearth.ha.EntityState
import kotlin.math.sqrt

/**
 * A light's bulb that warms with its [level] (0–1): a glow swells behind it and the glass turns
 * from [ink] to amber. The level is read in draw, so a slider dragging it costs no recomposition.
 * Size it with [modifier].
 */
@Composable
fun BulbIcon(icon: ImageVector, level: () -> Float, ink: Color, modifier: Modifier = Modifier) {
    val painter = rememberVectorPainter(icon)
    Box(
        modifier.drawBehind {
            val l = level().coerceIn(0f, 1f)
            if (l > 0f) {
                val radius = size.minDimension * (0.55f + 0.45f * l)
                drawCircle(
                    Brush.radialGradient(
                        0f to BulbGlow.copy(alpha = 0.9f * l),
                        1f to BulbGlow.copy(alpha = 0f),
                        center = center,
                        radius = radius,
                    ),
                    radius = radius,
                )
            }
            with(painter) { draw(size, colorFilter = ColorFilter.tint(lerp(ink, BulbAmber, sqrt(l)))) }
        },
    )
}

/**
 * A padlock that swings from its shackle whenever [entity] (a lock) locks or unlocks: one way to
 * lock, the other to unlock, settling like a weight on a hook. Apply with [lockSwing].
 */
@Composable
fun rememberLockSwing(entity: EntityState?): Animatable<Float, AnimationVector1D> {
    val swing = remember { Animatable(0f) }
    var wasLocked by remember { mutableStateOf(entity?.state == "locked") }
    LaunchedEffect(entity?.state) {
        if (entity?.kind != EntityKind.Lock) return@LaunchedEffect
        val locked = when (entity.state) {
            "locked" -> true
            "unlocked", "open" -> false
            else -> return@LaunchedEffect
        }
        if (locked != wasLocked) {
            wasLocked = locked
            swing.animateTo(0f, spring(dampingRatio = 0.22f, stiffness = 260f), initialVelocity = if (locked) -520f else 520f)
        }
    }
    return swing
}

/** Hangs the content from its top (the shackle) and turns it by [swing]'s angle. */
fun Modifier.lockSwing(swing: Animatable<Float, AnimationVector1D>): Modifier = graphicsLayer {
    rotationZ = swing.value
    transformOrigin = TransformOrigin(0.5f, 0.1f)
}

/** A lit bulb's glass, and the warm light it throws behind itself. */
private val BulbAmber = Color(0xFFFFB300)
private val BulbGlow = Color(0xFFFFF1B8)
