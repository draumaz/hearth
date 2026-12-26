package xyz.draumaz.hearth.ui.controls

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationEndReason
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import xyz.draumaz.hearth.ui.components.BulbIcon
import xyz.draumaz.hearth.ui.components.DoorIcon
import xyz.draumaz.hearth.ui.components.isDoor
import xyz.draumaz.hearth.ui.components.ExpressiveSprings
import xyz.draumaz.hearth.ui.components.rememberHaptics

/**
 * Holds a control's own value while the finger is on it (and for a moment after), so Home
 * Assistant's confirmations of mid-drag values don't yank it backwards; then follows [external].
 */
@Composable
fun rememberHeldValue(external: Float): HeldValue {
    val held = remember { HeldValue(external) }
    LaunchedEffect(external, held.releasedAt, held.dragging) {
        if (held.dragging) return@LaunchedEffect
        val wait = held.releasedAt + 1800 - System.currentTimeMillis()
        if (wait > 0) delay(wait)
        held.value = external
    }
    return held
}

class HeldValue(initial: Float) {
    var value by mutableFloatStateOf(initial)
    var dragging by mutableStateOf(false)
    var releasedAt by mutableLongStateOf(0L)
}

/**
 * The big slider in a control sheet: wide across the sheet and vertically tall, filling from the
 * bottom up. Drags are relative (grab it anywhere and push up or down), a tap jumps to where you
 * touched. It ticks every 5%, knocks hard at either end (off and full), and stretches like rubber when pulled past
 * them, springing back on release. A flick carries on and glides to a stop (or bumps into an end);
 * a scrub that comes to rest before lifting stays exactly where it was left. [onValueChange]'s
 * second argument is true for the value it settles on.
 */
/**
 * The height of a sheet's one big control (the light's slider, a switch's toggle, a lock's
 * button), shared so they all stand as tall as each other. Shrinks smoothly when
 * [LocalMaxBigControlHeight] reports a short window (e.g. landscape or compact screens),
 * accounting for any [extraHeight] of additional sections below the primary control.
 */
@Composable
fun bigControlHeight(extraHeight: Dp = 0.dp): Dp {
    val preferred = if (LocalCompactControls.current) 240.dp else 300.dp
    val cap = LocalMaxBigControlHeight.current
    return if (cap == Dp.Unspecified) preferred else (cap - extraHeight).coerceIn(120.dp, preferred)
}

@Composable
fun PillSlider(
    value: Float,
    onValueChange: (Float, Boolean) -> Unit,
    fill: Color,
    track: Color,
    modifier: Modifier = Modifier,
    height: Dp = bigControlHeight(),
    icon: ImageVector? = null,
    iconTint: Color = Color.White,
    description: String = "",
    /** Draw [icon] as a light bulb that warms with the value. */
    bulb: Boolean = false,
    doorOpen: Boolean = false,
) {
    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()
    val held = rememberHeldValue(value)
    val shown by animateFloatAsState(
        held.value,
        if (held.dragging) ExpressiveSprings.fastEffects() else ExpressiveSprings.defaultSpatial(),
        label = "pillValue",
    )
    val stretch = remember { Animatable(0f) } // signed: >0 pulled past the top, <0 past the bottom
    val glide = remember { arrayOfNulls<Job>(1) }
    val onChange by rememberUpdatedState(onValueChange)
    val corner = if (LocalCompactControls.current) 32.dp else 36.dp

    Box(
        modifier
            .fillMaxWidth()
            .height(height)
            .graphicsLayer {
                val s = stretch.value
                // Anchored at the edge it's pulled away from: bottom when stretched up, top when down.
                transformOrigin = TransformOrigin(0.5f, if (s > 0) 1f else 0f)
                scaleY = 1f + abs(s) * 0.35f
                scaleX = 1f - abs(s) * 0.18f
            }
            .clip(RoundedCornerShape(corner))
            .background(track)
            .drawBehind {
                val fillH = size.height * shown.coerceIn(0f, 1f)
                val top = size.height - fillH
                drawRect(fill, topLeft = Offset(0f, top), size = Size(size.width, fillH))
                // Horizontal grip bar riding just under the fill's top edge, once it clears the icon.
                if (fillH > 72.dp.toPx()) {
                    val gw = 44.dp.toPx().coerceAtMost(size.width * 0.25f)
                    drawRoundRect(
                        iconTint.copy(alpha = 0.55f),
                        topLeft = Offset((size.width - gw) / 2f, top + 12.dp.toPx()),
                        size = Size(gw, 4.dp.toPx()),
                        cornerRadius = CornerRadius(2.dp.toPx()),
                    )
                }
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    // A touch catches a glide where it is.
                    glide[0]?.cancel()
                    held.dragging = true
                    var raw = held.value
                    var moved = 0f
                    var lastStep = (raw * 20).roundToInt()
                    val h = size.height.toFloat().coerceAtLeast(1f)
                    val tracker = VelocityTracker().apply { addPosition(down.uptimeMillis, down.position) }
                    fun apply(v: Float) {
                        val clamped = v.coerceIn(0f, 1f)
                        val step = (clamped * 20).roundToInt()
                        // An end of the travel is off or full: its own heavy effect, not a tick
                        // on top (a tick fired with it would blunt it).
                        if ((clamped == 0f || clamped == 1f) && clamped != held.value) { lastStep = step; haptics.extreme(clamped == 1f) }
                        else if (step != lastStep) { lastStep = step; haptics.tick() }
                        held.value = clamped
                        onChange(clamped, false)
                    }
                    fun settle() {
                        held.dragging = false
                        held.releasedAt = System.currentTimeMillis()
                        onChange(held.value, true)
                    }
                    drag(down.id) { change ->
                        tracker.addPosition(change.uptimeMillis, change.position)
                        val dy = change.positionChange().y
                        moved += abs(dy)
                        raw += -dy / h
                        apply(raw)
                        val over = when {
                            raw > 1f -> (raw - 1f)
                            raw < 0f -> raw
                            else -> 0f
                        }
                        // Rubber band: resistance grows the further it's pulled.
                        scope.launch { stretch.snapTo((over / (1f + abs(over) * 6f)) * 0.35f) }
                        change.consume()
                    }
                    scope.launch { stretch.animateTo(0f, ExpressiveSprings.jelly()) }
                    if (moved < viewConfiguration.touchSlop) {
                        // A tap: jump to the touched height.
                        apply(1f - down.position.y / h)
                        settle()
                        return@awaitEachGesture
                    }
                    // Fractions of the track per second (positive = upward); ~0 if the finger paused.
                    val velocity = -tracker.calculateVelocity().y / h
                    val from = held.value
                    val outward = (velocity > 0 && from >= 1f) || (velocity < 0 && from <= 0f)
                    if (abs(velocity) * h < GlideMinVelocity.toPx() || outward) {
                        settle()
                        return@awaitEachGesture
                    }
                    glide[0] = scope.launch {
                        val anim = Animatable(from).apply { updateBounds(0f, 1f) }
                        // Caught by a new touch, this is cancelled and doesn't settle: that touch carries on.
                        val result = anim.animateDecay(velocity, exponentialDecay(GlideFriction)) { apply(value) }
                        if (result.endReason == AnimationEndReason.BoundReached) {
                            // Ran into an end: a little bump of the rubber, as if it hit a stop.
                            launch {
                                stretch.snapTo(if (velocity > 0) 0.04f else -0.04f)
                                stretch.animateTo(0f, ExpressiveSprings.jelly())
                            }
                        }
                        settle()
                    }
                }
            }
            .semantics {
                contentDescription = description
                progressBarRangeInfo = ProgressBarRangeInfo(held.value, 0f..1f, steps = 19)
                setProgress { v -> held.value = v; onChange(v, true); true }
            },
        contentAlignment = Alignment.BottomCenter,
    ) {
        val iconModifier = Modifier.padding(bottom = 24.dp).size(32.dp)
        if (icon != null) {
            val tint = if (shown > 0.14f) iconTint else MaterialTheme.colorScheme.onSurfaceVariant
            when {
                icon.isDoor -> DoorIcon(doorOpen, tint, iconModifier)
                bulb -> BulbIcon(icon, level = { shown }, ink = tint, modifier = iconModifier)
                else -> Icon(icon, null, tint = tint, modifier = iconModifier)
            }
        }
    }
}

/** Slower than this at release, a drag is a scrub and stays put. */
private val GlideMinVelocity = 400.dp

/** How quickly a glide slows: higher stops sooner. A brisk flick crosses about the whole track. */
private const val GlideFriction = 1.6f

/**
 * A horizontal slider over a gradient (colour temperature), with a round thumb that swells
 * while held. Same haptic vocabulary as the pill.
 */
@Composable
fun GradientSlider(
    value: Float,
    onValueChange: (Float, Boolean) -> Unit,
    brush: Brush,
    modifier: Modifier = Modifier,
    description: String = "",
) {
    val haptics = rememberHaptics()
    val held = rememberHeldValue(value)
    val shown by animateFloatAsState(held.value, if (held.dragging) ExpressiveSprings.fastEffects() else ExpressiveSprings.defaultSpatial(), label = "gradValue")
    val thumbScale by animateFloatAsState(if (held.dragging) 1.25f else 1f, ExpressiveSprings.fastSpatial(), label = "thumb")
    val onChange by rememberUpdatedState(onValueChange)
    val thumbColor = MaterialTheme.colorScheme.surface
    Box(
        modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(CircleShape)
            .background(brush)
            .drawBehind {
                val r = size.height * 0.34f
                val x = r + 6.dp.toPx() + (size.width - 2 * (r + 6.dp.toPx())) * shown
                drawCircle(Color.Black.copy(alpha = 0.18f), r * thumbScale + 2.dp.toPx(), Offset(x, size.height / 2 + 1.dp.toPx()))
                drawCircle(thumbColor, r * thumbScale, Offset(x, size.height / 2))
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    held.dragging = true
                    var lastStep = (held.value * 20).roundToInt()
                    fun at(x: Float) {
                        val v = (x / size.width).coerceIn(0f, 1f)
                        if ((v == 0f || v == 1f) && v != held.value) haptics.thud()
                        val step = (v * 20).roundToInt()
                        if (step != lastStep) { lastStep = step; haptics.tick() }
                        held.value = v
                        onChange(v, false)
                    }
                    at(down.position.x)
                    drag(down.id) { change -> at(change.position.x); change.consume() }
                    held.dragging = false
                    held.releasedAt = System.currentTimeMillis()
                    onChange(held.value, true)
                }
            }
            .semantics {
                contentDescription = description
                progressBarRangeInfo = ProgressBarRangeInfo(held.value, 0f..1f)
                setProgress { v -> held.value = v; onChange(v, true); true }
            }
    )
}

/**
 * A number whose changed digits slide vertically, the way the big slider's fill moves: up from
 * below as the value rises, down from above as it falls. They travel only part of a digit's height
 * on springs that don't overshoot, and cross-fade, so a fast drag reads as a shimmer, not a spin.
 * Unchanged digits stay still.
 */
@Composable
fun RollingNumber(text: String, style: TextStyle, color: Color, modifier: Modifier = Modifier) {
    var previous by remember { mutableStateOf(text) }
    val up = remember(text) { (text.filter { it.isDigit() || it == '.' }.toDoubleOrNull() ?: 0.0) >= (previous.filter { it.isDigit() || it == '.' }.toDoubleOrNull() ?: 0.0) }
    LaunchedEffect(text) { previous = text }
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        text.forEachIndexed { i, ch ->
            AnimatedContent(
                targetState = ch,
                transitionSpec = {
                    val dir = if (up) 1 else -1
                    (slideInVertically(DigitSlide) { dir * it * 2 / 5 } + fadeIn(DigitFade)) togetherWith
                        (slideOutVertically(DigitSlide) { -dir * it * 2 / 5 } + fadeOut(ExpressiveSprings.defaultEffects())) using
                        SizeTransform(clip = false) { _, _ -> DigitWidth }
                },
                label = "digit$i",
            ) { c -> Text(c.toString(), style = style, color = color) }
        }
    }
}

/** Critically damped and unhurried: digits settle without bouncing. */
private val DigitSlide = spring(dampingRatio = 1f, stiffness = 420f, visibilityThreshold = IntOffset.VisibilityThreshold)
private val DigitWidth = spring(dampingRatio = 1f, stiffness = 420f, visibilityThreshold = IntSize.VisibilityThreshold)
private val DigitFade = spring<Float>(dampingRatio = 1f, stiffness = 700f)
