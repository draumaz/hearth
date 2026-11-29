package xyz.draumaz.hearth.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.QuestionMark
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.Morph
import kotlinx.coroutines.launch
import xyz.draumaz.hearth.ha.EntityKind
import xyz.draumaz.hearth.ha.EntityState
import xyz.draumaz.hearth.ui.theme.HearthTheme
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

private enum class Gesture { Tap, LongPress, Drag, Cancel }

/**
 * A scrub across the whole range turns the badge this far: just over half a turn. Faster and
 * the nine lobes strobe into a blur, losing the sense of the wheel following the finger.
 */
private const val DegreesPerFullScrub = 200f

/** Caps the coast after a flick, in degrees per second, for the same reason. */
private const val MaxFlingDegrees = 720f

/**
 * A device on the home page or in a room. A tap does the obvious thing (toggle, run, lock),
 * a long press opens its controls, and on a dimmable light a sideways drag scrubs the
 * brightness right on the tile, the level filling it from the left like a dimmer slide.
 *
 * [entity] null means Home Assistant doesn't know [entityId] (yet): the tile holds its place,
 * greyed out.
 */
@Composable
fun EntityTile(
    entityId: String,
    entity: EntityState?,
    tempUnit: String,
    onTap: (EntityState) -> Boolean,
    onOpen: (EntityState) -> Unit,
    onScrub: ((EntityState, Float, Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    editing: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    val dark = HearthTheme.dark
    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()

    val active = entity?.isActive == true
    val unavailable = entity == null || entity.state == "unavailable"
    val colors = tileColors(entity, scheme, dark)
    val container by animateColorAsState(colors.container, ExpressiveSprings.defaultEffects(), label = "tileContainer")
    val content by animateColorAsState(colors.content, ExpressiveSprings.defaultEffects(), label = "tileContent")
    val badge by animateColorAsState(colors.badge, ExpressiveSprings.defaultEffects(), label = "tileBadge")
    val onBadge by animateColorAsState(colors.onBadge, ExpressiveSprings.defaultEffects(), label = "tileOnBadge")
    val corner by animateDpAsState(if (active) 32.dp else 24.dp, ExpressiveSprings.bouncy(), label = "tileCorner")
    val morph by animateFloatAsState(if (active) 1f else 0f, ExpressiveSprings.bouncy(), label = "badgeMorph")

    // The light's level, which a scrub overrides until Home Assistant catches up.
    val canScrub = onScrub != null && entity != null && !unavailable &&
        ((entity.kind == EntityKind.Light && entity.supportsBrightness) || (entity.kind == EntityKind.Fan && entity.supportsFanSpeed))
    val reported = when (entity?.kind) {
        EntityKind.Light -> if (entity.state == "on") entity.brightness ?: 1f else 0f
        EntityKind.Fan -> if (entity.state == "on") entity.percentage ?: 1f else 0f
        else -> 0f
    }
    var scrubbing by remember { mutableStateOf(false) }
    var scrubValue by remember { mutableFloatStateOf(0f) }
    var heldUntil by remember { mutableLongStateOf(0L) }
    LaunchedEffect(heldUntil) {
        val wait = heldUntil - System.currentTimeMillis()
        if (wait > 0) { kotlinx.coroutines.delay(wait); heldUntil = 0L }
    }
    val level by animateFloatAsState(
        if (scrubbing || System.currentTimeMillis() < heldUntil) scrubValue else reported,
        if (scrubbing) ExpressiveSprings.fastEffects() else ExpressiveSprings.defaultSpatial(),
        label = "tileLevel",
    )

    val squish = remember { Animatable(1f) }
    val kick = remember { Animatable(0f) }
    // How far a scrub has turned the badge, like a wheel under the finger (read in draw only).
    val scrubTurn = remember { mutableFloatStateOf(0f) }
    var pressed by remember { mutableStateOf(false) }
    val pressScale by animateFloatAsState(
        when {
            scrubbing -> 1.03f
            pressed -> 0.94f
            else -> 1f
        },
        ExpressiveSprings.fastSpatial(),
        label = "tilePress",
    )
    val blooms = remember { mutableStateListOf<Animatable<Float, *>>() }

    // Turning on blooms a ring out of the badge, whoever turned it on (this tile, another
    // phone, an automation).
    var wasActive by remember { mutableStateOf(active) }
    LaunchedEffect(active) {
        if (active && !wasActive) {
            val bloom = Animatable(0f)
            blooms += bloom
            launch {
                bloom.animateTo(1f, tween(520, easing = LinearEasing))
                blooms -= bloom
            }
        }
        wasActive = active
    }

    val spinSpeed = when {
        !active -> 0f
        entity?.kind == EntityKind.Fan -> 90f + 540f * (entity.percentage ?: 0.5f)
        entity?.kind == EntityKind.Light -> 14f
        entity?.kind == EntityKind.Climate -> if (entity.hvacAction == "heating" || entity.hvacAction == "cooling") 22f else 0f
        entity?.kind == EntityKind.Media -> if (entity.state == "playing") 30f else 0f
        else -> 0f
    }
    val spin by rememberSpin(spinSpeed, running = spinSpeed > 0f)

    // Editing: tiles shiver, each slightly out of step, as home-screen icons do.
    val wiggle = remember { mutableFloatStateOf(0f) }
    val wigglePhase = remember(entityId) { (entityId.hashCode() and 0xFF) / 40f }
    if (editing) {
        LaunchedEffect(Unit) {
            val start = androidx.compose.runtime.withFrameNanos { it }
            while (true) androidx.compose.runtime.withFrameNanos { wiggle.floatValue = (it - start) / 1e9f }
        }
    }

    val shapes = remember { Morph(MaterialShapes.Circle, MaterialShapes.Cookie9Sided) }
    val currentEntity by rememberUpdatedState(entity)
    val currentLevel by rememberUpdatedState(level)
    val label = entity?.stateLabel(tempUnit) ?: "Not found"

    fun bump(degrees: Float, squeeze: Float) = scope.launch {
        launch { kick.animateTo(kick.value + degrees, ExpressiveSprings.jelly()) }
        squish.snapTo(squeeze)
        squish.animateTo(1f, ExpressiveSprings.jelly())
    }

    fun tap() {
        val e = currentEntity ?: return
        if (e.state == "unavailable") { haptics.reject(); bump(0f, 0.97f); return }
        if (onTap(e)) {
            when (e.kind) {
                EntityKind.Activate -> { haptics.spin(); bump(360f, 0.9f) }
                EntityKind.Media -> { haptics.tap(); bump(0f, 0.92f) }
                else -> { haptics.toggle(!e.isActive); bump(if (e.isActive) -60f else 90f, 0.9f) }
            }
        } else {
            haptics.tap()
            onOpen(e)
        }
    }

    Box(
        modifier
            .graphicsLayer {
                val s = pressScale * squish.value
                scaleX = s; scaleY = s
                if (editing) rotationZ = sin((wiggle.floatValue * 2.2f + wigglePhase) * 6.283f) * 1.6f
                alpha = if (unavailable) 0.55f else 1f
            }
            .clip(RoundedCornerShape(corner))
            .background(container)
            .drawBehind {
                // The level fill: brightness or fan speed, left to right.
                if (canScrub && level > 0.001f) {
                    drawRoundRect(
                        badge.copy(alpha = if (scrubbing) 0.32f else 0.2f),
                        size = Size(size.width * level, size.height),
                        cornerRadius = CornerRadius(corner.toPx()),
                    )
                }
            }
            .then(
                if (editing) Modifier else Modifier.pointerInput(canScrub) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        pressed = true
                        var dx = 0f
                        var dy = 0f
                        val gesture = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: return@withTimeoutOrNull Gesture.Cancel
                                if (change.changedToUp()) return@withTimeoutOrNull Gesture.Tap
                                if (change.isConsumed) return@withTimeoutOrNull Gesture.Cancel
                                val d = change.positionChange()
                                dx += d.x; dy += d.y
                                val slop = viewConfiguration.touchSlop
                                if (canScrub && abs(dx) > slop && abs(dx) > abs(dy) * 1.2f) {
                                    change.consume()
                                    return@withTimeoutOrNull Gesture.Drag
                                }
                                if (abs(dy) > slop || abs(dx) > slop) return@withTimeoutOrNull Gesture.Cancel
                            }
                            @Suppress("UNREACHABLE_CODE") Gesture.Cancel
                        } ?: Gesture.LongPress

                        when (gesture) {
                            Gesture.Tap -> { pressed = false; tap() }
                            Gesture.Cancel -> pressed = false
                            Gesture.LongPress -> {
                                pressed = false
                                currentEntity?.let { e ->
                                    haptics.rise()
                                    bump(0f, 1.06f)
                                    onOpen(e)
                                }
                                // Swallow the rest of this touch.
                                do {
                                    val event = awaitPointerEvent()
                                    event.changes.forEach { it.consume() }
                                } while (event.changes.any { it.pressed })
                            }
                            Gesture.Drag -> {
                                pressed = false
                                val e = currentEntity ?: return@awaitEachGesture
                                scrubbing = true
                                scrubValue = currentLevel
                                var lastStep = (scrubValue * 20).roundToInt()
                                var raw = scrubValue
                                val width = size.width.toFloat().coerceAtLeast(1f)
                                // The badge turns with the value, not the finger: it spins as fast
                                // and in whichever direction the level is moving, and stops dead
                                // when pinned at 0% or 100%. Released, it keeps its momentum.
                                val turnTracker = androidx.compose.ui.input.pointer.util.VelocityTracker()
                                var turned = 0f
                                horizontalDrag(down.id) { change ->
                                    raw += change.positionChange().x / width
                                    val clamped = raw.coerceIn(0f, 1f)
                                    if ((clamped == 0f || clamped == 1f) && clamped != scrubValue) haptics.thud()
                                    raw = raw.coerceIn(-0.05f, 1.05f)
                                    turned += (clamped - scrubValue) * DegreesPerFullScrub
                                    scrubTurn.floatValue = turned
                                    turnTracker.addPosition(change.uptimeMillis, androidx.compose.ui.geometry.Offset(turned, 0f))
                                    scrubValue = clamped
                                    val step = (clamped * 20).roundToInt()
                                    if (step != lastStep) { lastStep = step; haptics.tick() }
                                    onScrub?.invoke(e, clamped, false)
                                    change.consume()
                                }
                                onScrub?.invoke(e, scrubValue, true)
                                heldUntil = System.currentTimeMillis() + 2500
                                scrubbing = false
                                // Hand the turn over to the kick and let it coast to a stop.
                                val fling = turnTracker.calculateVelocity().x.coerceIn(-MaxFlingDegrees, MaxFlingDegrees)
                                scope.launch {
                                    kick.snapTo(kick.value + scrubTurn.floatValue)
                                    scrubTurn.floatValue = 0f
                                    kick.animateDecay(fling, androidx.compose.animation.core.exponentialDecay(frictionMultiplier = 1.6f))
                                }
                                haptics.confirm()
                            }
                        }
                    }
                }
            )
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = entity?.name ?: entityId
                stateDescription = label
                onClick { tap(); true }
                onLongClick { currentEntity?.let(onOpen); true }
            }
            .heightIn(min = 84.dp)
            .padding(14.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                Modifier
                    .size(46.dp)
                    .drawBehind {
                        blooms.forEach { b ->
                            val p = b.value
                            val r = size.minDimension / 2f
                            drawCircle(
                                badge.copy(alpha = 0.5f * (1f - p)),
                                radius = r * (1f + 0.9f * (1f - (1f - p) * (1f - p))),
                                style = Stroke(width = r * 0.22f * (1f - p)),
                            )
                        }
                    }
                    .morphBackground(
                        color = { badge },
                        morph = { shapes },
                        progress = { morph },
                        rotation = { spin + kick.value + scrubTurn.floatValue },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                AnimatedContent(
                    targetState = entity?.icon() ?: Icons.Rounded.QuestionMark,
                    transitionSpec = {
                        (fadeIn(ExpressiveSprings.fastEffects()) + androidx.compose.animation.scaleIn(ExpressiveSprings.fastSpatial(), 0.6f)) togetherWith
                            (fadeOut(ExpressiveSprings.fastEffects()) + androidx.compose.animation.scaleOut(ExpressiveSprings.fastSpatial(), 0.6f))
                    },
                    label = "tileIcon",
                ) { icon ->
                    Icon(icon, null, tint = onBadge, modifier = Modifier.size(24.dp))
                }
            }
            Column(Modifier.fillMaxWidth()) {
                Text(
                    entity?.name ?: entityId,
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    color = content,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                AnimatedContent(
                    targetState = if (scrubbing) "${(scrubValue * 100).roundToInt()}%" else label,
                    transitionSpec = {
                        if (scrubbing) {
                            fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                        } else {
                            (slideInVertically(ExpressiveSprings.defaultSpatial()) { it / 2 } + fadeIn(ExpressiveSprings.defaultEffects())) togetherWith
                                (slideOutVertically(ExpressiveSprings.defaultSpatial()) { -it / 2 } + fadeOut(ExpressiveSprings.fastEffects()))
                        }
                    },
                    label = "tileState",
                ) { text ->
                    Text(
                        text,
                        style = if (scrubbing) MaterialTheme.typography.labelLargeEmphasized else MaterialTheme.typography.bodySmall,
                        color = content.copy(alpha = 0.78f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
