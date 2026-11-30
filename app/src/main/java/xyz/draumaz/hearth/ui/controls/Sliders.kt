package xyz.draumaz.hearth.ui.controls

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import xyz.draumaz.hearth.ui.components.BulbIcon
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
 * The big vertical slider in a control sheet, a fat pill that fills from the bottom. Drags are
 * relative (grab it anywhere and push), a tap jumps to where you touched. It ticks every 5%,
 * thuds at either end, and stretches like rubber when pulled past them, springing back on
 * release. [onValueChange]'s second argument is true for the value the finger lifts on.
 */
@Composable
fun PillSlider(
    value: Float,
    onValueChange: (Float, Boolean) -> Unit,
    fill: Color,
    track: Color,
    modifier: Modifier = Modifier,
    width: Dp = 128.dp,
    height: Dp = if (LocalCompactControls.current) 200.dp else 320.dp,
    icon: ImageVector? = null,
    iconTint: Color = Color.White,
    description: String = "",
    /** Draw [icon] as a light bulb that warms with the value. */
    bulb: Boolean = false,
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
    val onChange by rememberUpdatedState(onValueChange)

    Box(
        modifier
            .size(width, height)
            .graphicsLayer {
                val s = stretch.value
                transformOrigin = TransformOrigin(0.5f, if (s > 0) 1f else 0f)
                scaleY = 1f + abs(s)
                scaleX = 1f - abs(s) * 0.4f
            }
            .clip(RoundedCornerShape(width * 0.32f))
            .background(track)
            .drawBehind {
                val h = size.height * shown.coerceIn(0f, 1f)
                drawRect(fill, topLeft = Offset(0f, size.height - h), size = Size(size.width, h))
                // The grip line riding on the fill's top edge.
                if (h > 20.dp.toPx()) {
                    val gw = 36.dp.toPx()
                    drawRoundRect(
                        iconTint.copy(alpha = 0.55f),
                        topLeft = Offset((size.width - gw) / 2, size.height - h + 10.dp.toPx()),
                        size = Size(gw, 4.dp.toPx()),
                        cornerRadius = CornerRadius(2.dp.toPx()),
                    )
                }
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    held.dragging = true
                    var raw = held.value
                    var moved = 0f
                    var lastStep = (raw * 20).roundToInt()
                    val h = size.height.toFloat().coerceAtLeast(1f)
                    fun apply(v: Float) {
                        val clamped = v.coerceIn(0f, 1f)
                        if ((clamped == 0f || clamped == 1f) && clamped != held.value) haptics.thud()
                        val step = (clamped * 20).roundToInt()
                        if (step != lastStep) { lastStep = step; haptics.tick() }
                        held.value = clamped
                        onChange(clamped, false)
                    }
                    drag(down.id) { change ->
                        val dy = change.positionChange().y
                        moved += abs(dy)
                        raw -= dy / h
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
                    if (moved < viewConfiguration.touchSlop) {
                        // A tap: jump to the touched height.
                        apply(1f - down.position.y / h)
                    }
                    held.dragging = false
                    held.releasedAt = System.currentTimeMillis()
                    onChange(held.value, true)
                    scope.launch { stretch.animateTo(0f, ExpressiveSprings.jelly()) }
                }
            }
            .semantics {
                contentDescription = description
                progressBarRangeInfo = ProgressBarRangeInfo(held.value, 0f..1f, steps = 19)
                setProgress { v -> held.value = v; onChange(v, true); true }
            },
        contentAlignment = Alignment.BottomCenter,
    ) {
        if (icon != null && bulb) {
            BulbIcon(icon, level = { shown }, ink = if (shown > 0.12f) iconTint else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 22.dp).size(30.dp))
        } else if (icon != null) {
            Icon(icon, null, tint = if (shown > 0.12f) iconTint else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 22.dp).size(30.dp))
        }
    }
}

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
 * A number whose digits roll like an odometer when it changes: each character slides in from
 * below when the value goes up and from above when it goes down.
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
                    (slideInVertically(ExpressiveSprings.fastSpatial()) { it * dir } + fadeIn(ExpressiveSprings.fastEffects())) togetherWith
                        (slideOutVertically(ExpressiveSprings.fastSpatial()) { -it * dir } + fadeOut(ExpressiveSprings.fastEffects()))
                },
                label = "digit$i",
            ) { c -> Text(c.toString(), style = style, color = color) }
        }
    }
}
