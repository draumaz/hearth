package xyz.draumaz.hearth.ui.components

import android.graphics.ColorSpace
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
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
 * from [ink] to amber. On an HDR display, glass and glow climb above SDR white as it brightens
 * (from the first percent on Android 15+, past half on 14), so a bulb at 100% looks lit rather
 * than merely yellow. The level is read in draw, so a
 * slider dragging it costs no recomposition (only crossing the HDR threshold recomposes).
 * Size it with [modifier].
 */
@Composable
fun BulbIcon(icon: ImageVector, level: () -> Float, ink: Color, modifier: Modifier = Modifier) {
    val painter = rememberVectorPainter(icon)
    val headroom = rememberHdrHeadroom(legacyFrom = HdrFrom, level = level)
    val graded = LocalHdr.current.graded
    val glowPaint = remember { android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG) }
    val layerPaint = remember { Paint() }
    Box(
        modifier.drawBehind {
            val l = level().coerceIn(0f, 1f)
            // Graded, the display's headroom already follows the level, so use all it gives;
            // on Android 14 HDR is on from HdrFrom, so ramp into it from there.
            val ramp = if (graded) 1f else ((l - HdrFrom) / (1f - HdrFrom)).coerceIn(0f, 1f).let { it * it }
            val boost = 1f + (headroom.value - 1f) * ramp
            val hdr = boost > 1.001f
            if (l > 0f) {
                val radius = size.minDimension * (0.55f + 0.45f * l)
                if (hdr) {
                    // Compose's gradients go through 8-bit colours; the platform's take colour longs.
                    val core = BulbGlow.copy(alpha = 0.9f * l).brighter(boost)
                    glowPaint.shader = RadialGradient(
                        center.x, center.y, radius,
                        longArrayOf(core.pack(), core.copy(alpha = 0f).pack()),
                        floatArrayOf(0f, 1f),
                        Shader.TileMode.CLAMP,
                    )
                    drawIntoCanvas { it.nativeCanvas.drawCircle(center.x, center.y, radius, glowPaint) }
                } else {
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
            }
            val glass = lerp(ink, BulbAmber, sqrt(l))
            if (hdr) {
                // A tint filter is 8-bit too: draw the glyph, then fill it with the bright glass.
                drawIntoCanvas { canvas ->
                    canvas.saveLayer(size.toRect(), layerPaint)
                    with(painter) { draw(size) }
                    drawRect(glass.brighter(boost), blendMode = BlendMode.SrcIn)
                    canvas.restore()
                }
            } else {
                with(painter) { draw(size, colorFilter = ColorFilter.tint(glass)) }
            }
        },
    )
}

/** Packs into a platform colour long in linear extended sRGB, where [brighter] leaves colours. */
private fun Color.pack(): Long {
    val c = convert(ColorSpaces.LinearExtendedSrgb)
    return android.graphics.Color.pack(c.red, c.green, c.blue, c.alpha, ColorSpace.get(ColorSpace.Named.LINEAR_EXTENDED_SRGB))
}

/** On Android 14, the level a bulb starts glowing past SDR white from (its HDR is all or nothing). */
private const val HdrFrom = 0.5f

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
