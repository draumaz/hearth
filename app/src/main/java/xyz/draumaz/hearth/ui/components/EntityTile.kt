package xyz.draumaz.hearth.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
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
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CornerSize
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
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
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
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.Morph
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.launch
import xyz.draumaz.hearth.ha.EntityKind
import xyz.draumaz.hearth.ha.EntityState
import xyz.draumaz.hearth.ui.theme.HearthTheme

private enum class Gesture { Tap, LongPress, Drag, Cancel }

/**
 * A tile's outline at [roundness] (1 = a full pill, its ends half the tile's height). The radius
 * never passes half of [rowHeight], an ordinary tile's height, so a tile resized taller keeps
 * the same corners on a longer body instead of swelling into a circle.
 */
// (CornerSize(Float) is pixels, not percent, and the Int percent overload can't animate smoothly.)
private fun tileShape(roundness: Float, rowHeight: Dp) = RoundedCornerShape(object : CornerSize {
    override fun toPx(shapeSize: Size, density: Density) = tileCorner(shapeSize, roundness, with(density) { rowHeight.toPx() })
})

private fun tileCorner(size: Size, roundness: Float, rowHeightPx: Float) =
    minOf(size.minDimension, rowHeightPx) / 2f * roundness.coerceIn(0f, 1f)

/**
 * A scrub across the whole range turns the badge this far: just over half a turn. Faster and
 * the nine lobes strobe into a blur, losing the sense of the wheel following the finger.
 */
/** How close (as a fraction of the range) a scrub must come to a quarter mark to stick to it. */
private const val DetentPull = 0.025f

/** How far past the badge's edge a tap still counts as hitting it: about a fingertip. */
private val BadgeHitSlop = 12.dp

/** The badge's box in the tile's touch coordinates, from [tile, badge] as last placed. */
private fun Array<LayoutCoordinates?>.badgeBounds(): Rect {
    val tile = this[0]?.takeIf { it.isAttached } ?: return Rect.Zero
    val badge = this[1]?.takeIf { it.isAttached } ?: return Rect.Zero
    return tile.localBoundingBoxOf(badge, clipBounds = false)
}

private const val DegreesPerFullScrub = 200f

/** Caps the coast after a flick, in degrees per second, for the same reason. */
private const val MaxFlingDegrees = 720f

/**
 * A device on the home page or in a room. A tap on the icon badge does the obvious thing
 * (toggle, run, lock); a tap anywhere else, or a long press, opens its controls, and on a dimmable light a sideways drag scrubs the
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
    selected: Boolean = false,
    minHeight: Dp = 84.dp,
    liveLevel: Float? = null,
    layout: TileLayout = TileLayout.Row,
    roomy: Boolean = false,
    customGlyph: String? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val dark = HearthTheme.dark
    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()

    val unavailable = entity == null || entity.state == "unavailable"
    // The light's level, which a scrub overrides until Home Assistant catches up.
    val canScrub = onScrub != null && entity != null && !unavailable &&
        ((entity.kind == EntityKind.Light && entity.supportsBrightness) || (entity.kind == EntityKind.Fan && entity.supportsFanSpeed))
    // A level being dragged elsewhere (the controls sheet) wins over what HA last reported.
    val reported = if (liveLevel != null && canScrub) liveLevel else when (entity?.kind) {
        // A guessed "on" with no level yet (a light not seen on since the app started) stays
        // dark until Home Assistant says how bright, rather than flashing full.
        EntityKind.Light -> if (entity.state == "on") entity.brightness ?: (if (entity.optimistic) 0f else 1f) else 0f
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
    // While a scrub (or its hold) is in charge, the tile looks the way the finger says: lit as
    // soon as it leaves 0 %, dark the moment it reaches it, without waiting for the light to
    // report back. Taps and everything else still go by the real state.
    val held = scrubbing || System.currentTimeMillis() < heldUntil
    val active = when {
        held -> scrubValue > 0f
        liveLevel != null && canScrub -> liveLevel > 0f
        else -> entity?.isActive == true
    }
    val shown = entity?.takeIf { it.isActive != active }?.copy(state = if (active) "on" else "off") ?: entity
    val colors = tileColors(shown, scheme, dark)
    val container by animateColorAsState(colors.container, ExpressiveSprings.defaultEffects(), label = "tileContainer")
    val content by animateColorAsState(colors.content, ExpressiveSprings.defaultEffects(), label = "tileContent")
    val badge by animateColorAsState(colors.badge, ExpressiveSprings.defaultEffects(), label = "tileBadge")
    val onBadge by animateColorAsState(colors.onBadge, ExpressiveSprings.defaultEffects(), label = "tileOnBadge")
    val morph by animateFloatAsState(if (active) 1f else 0f, ExpressiveSprings.bouncy(), label = "badgeMorph")

    val level by animateFloatAsState(
        if (held) scrubValue else reported,
        if (scrubbing || liveLevel != null) ExpressiveSprings.fastEffects() else ExpressiveSprings.defaultSpatial(),
        label = "tileLevel",
    )

    val glyph = entity?.icon(customGlyph) ?: Icons.Rounded.QuestionMark
    val squish = remember { Animatable(1f) }
    val kick = remember { Animatable(0f) }
    // How far a scrub has turned the badge, like a wheel under the finger (read in draw only).
    val scrubTurn = remember { mutableFloatStateOf(0f) }
    var pressed by remember { mutableStateOf(false) }
    // M3E's big shapes: a tile is a full pill while off, squares up a little when on (as an
    // expressive toggle button does when selected), and further under the finger, springing
    // back round on release. Pressed and scrubbing it's at its squarest, so the level fill
    // reads as a dimmer slide. A fraction of fully round; read only in the layer and in draw.
    val roundness = animateFloatAsState(
        when {
            scrubbing -> 0.5f
            pressed && !glyph.isDoor -> 0.38f
            active -> 0.7f
            else -> 1f
        },
        if (pressed || scrubbing) ExpressiveSprings.fastSpatial() else ExpressiveSprings.bouncy(),
        label = "tileRoundness",
    )
    val border = selectionBorder(selected, content)
    val pressScale by animateFloatAsState(
        when {
            scrubbing -> 1.03f
            pressed && !glyph.isDoor -> 0.94f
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
                // Removed however it ends: flicking through off and back on (a scrub past 0%)
                // restarts this effect mid-bloom, and a ring left behind would stay frozen there.
                try {
                    bloom.animateTo(1f, tween(520, easing = LinearEasing))
                } finally {
                    blooms -= bloom
                }
            }
        }
        wasActive = active
    }

    val swing = rememberLockSwing(if (glyph.isDoor) null else entity)

    val spinSpeed = when {
        !active -> 0f
        entity?.kind == EntityKind.Fan -> 90f + 540f * (entity.percentage ?: 0.5f)
        entity?.kind == EntityKind.Light -> 14f
        entity?.kind == EntityKind.Climate -> if (entity.hvacAction == "heating" || entity.hvacAction == "cooling") 22f else 0f
        entity?.kind == EntityKind.Media -> if (entity.state == "playing") 30f else 0f
        else -> 0f
    }
    val spin by rememberSpin(spinSpeed, running = spinSpeed > 0f)

    // Editing: tiles shiver gently, each slightly out of step, fading smoothly in and out.
    val wiggle = remember { mutableFloatStateOf(0f) }
    val wigglePhase = remember(entityId) { (entityId.hashCode() and 0xFF) / 40f }
    val wiggleStrength by animateFloatAsState(
        if (editing) 1f else 0f,
        ExpressiveSprings.defaultEffects(),
        label = "wiggleStrength",
    )
    if (editing || wiggleStrength > 0.001f) {
        LaunchedEffect(Unit) {
            val start = androidx.compose.runtime.withFrameNanos { it }
            while (true) androidx.compose.runtime.withFrameNanos { wiggle.floatValue = (it - start) / 1e9f }
        }
    }

    val shapes = remember { Morph(MaterialShapes.Circle, MaterialShapes.Cookie9Sided) }
    val currentEntity by rememberUpdatedState(entity)
    val currentLevel by rememberUpdatedState(level)
    val label = entity?.stateLabel(tempUnit) ?: "Not found"
    val compactLabel = entity?.compactStateLabel(tempUnit) ?: label
    val textMeasurer = rememberTextMeasurer()

    fun bump(degrees: Float, squeeze: Float) = scope.launch {
        launch { kick.animateTo(kick.value + degrees, ExpressiveSprings.jelly()) }
        squish.snapTo(squeeze)
        squish.animateTo(1f, ExpressiveSprings.jelly())
    }

    // Where the badge sits within the tile, so a tap can tell the icon from the rest.
    val placed = remember { arrayOfNulls<LayoutCoordinates>(2) } // [tile, badge]
    val badgeSlop = with(LocalDensity.current) { BadgeHitSlop.toPx() }

    fun open() {
        val e = currentEntity ?: return
        haptics.tap()
        onOpen(e)
    }

    fun tap() {
        val e = currentEntity ?: return
        if (e.state == "unavailable") { haptics.reject(); bump(0f, 0.97f); return }
        if (onTap(e)) {
            fun tapMotion(degrees: Float, squeeze: Float) {
                if (!glyph.isDoor) bump(degrees, squeeze)
            }
            when (e.kind) {
                EntityKind.Activate -> { haptics.spin(); tapMotion(360f, 0.9f) }
                EntityKind.Media -> { haptics.tap(); tapMotion(0f, 0.92f) }
                else -> { haptics.power(!e.isActive); tapMotion(if (e.isActive) -60f else 90f, 0.9f) }
            }
        } else {
            haptics.tap()
            onOpen(e)
        }
    }

    // A lit light glows past its tile, in its own colour, as strongly as it's bright. Drawn
    // before the layer, which clips to the tile's shape; blurred natively, since Compose has no
    // blur for a shape's edge (BlurMaskFilter is hardware-accelerated from Android 9).
    val isLight = entity?.kind == EntityKind.Light
    val glowPaint = remember { android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG) }
    val glowBlur = remember { floatArrayOf(-1f) } // the radius glowPaint's filter was made for
    val glowMax = (if (dark) 0.5f else 0.38f) * GlowScale
    Box(
        modifier
            .drawBehind {
                if (!isLight || level < 0.01f) return@drawBehind
                val blur = kotlin.math.round((14.dp + 12.dp * level).toPx()) // whole pixels, so a fade remakes the filter less often
                if (glowBlur[0] != blur) {
                    glowPaint.maskFilter = android.graphics.BlurMaskFilter(blur, android.graphics.BlurMaskFilter.Blur.NORMAL)
                    glowBlur[0] = blur
                }
                glowPaint.color = badge.copy(alpha = glowMax * level).toArgb()
                val inset = 4.dp.toPx() // tucked in, so the glow rises from under the tile
                val r = tileCorner(size, roundness.value, minHeight.toPx())
                drawContext.canvas.nativeCanvas.drawRoundRect(
                    inset, inset + 2.dp.toPx(), size.width - inset, size.height - inset + 2.dp.toPx(),
                    r, r, glowPaint,
                )
            }
            .graphicsLayer {
                val s = pressScale * squish.value
                scaleX = s; scaleY = s
                if (wiggleStrength > 0.001f) {
                    // Cap corner displacement (~1.5dp) so wide tiles stay as calm as narrow ones.
                    val maxDeg = (1.5.dp.toPx() / (size.width / 2f).coerceAtLeast(1f) * (180f / Math.PI.toFloat())).coerceAtMost(1.3f)
                    rotationZ = sin((wiggle.floatValue * 1.9f + wigglePhase) * 6.283f) * maxDeg * wiggleStrength
                }
                alpha = if (unavailable) 0.55f else 1f
                shape = tileShape(roundness.value, minHeight)
                clip = true
            }
            .background(container)
            .drawWithContent {
                // The level fill: brightness or fan speed, left to right. Straight-edged, its
                // leading end following the tile's round cap, like liquid in a pill.
                if (canScrub && level > 0.001f) {
                    drawRect(
                        badge.copy(alpha = if (scrubbing) 0.32f else 0.2f),
                        size = Size(size.width * level, size.height),
                    )
                }
                drawContent()
                // Outlines the tile whose controls are open in the pane beside (wide windows).
                // Twice the width, as the layer's clip shaves off the outer half.
                if (border != null) {
                    drawOutline(
                        tileShape(roundness.value, minHeight).createOutline(size, layoutDirection, this),
                        border.brush,
                        style = Stroke(border.width.toPx() * 2),
                    )
                }
            }
            .onPlaced { placed[0] = it }
            .then(
                if (editing) Modifier else Modifier.pointerInput(canScrub, glyph.isDoor) {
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
                            Gesture.Tap -> {
                                pressed = false
                                if (placed.badgeBounds().inflate(badgeSlop).contains(down.position)) tap() else open()
                            }
                            Gesture.Cancel -> pressed = false
                            Gesture.LongPress -> {
                                pressed = false
                                currentEntity?.let { e ->
                                    haptics.press()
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
                                var raw = scrubValue
                                var lastRaw = scrubValue
                                var lastStep = (scrubValue * 20).roundToInt()
                                val width = size.width.toFloat().coerceAtLeast(1f)
                                // The badge turns with the finger's level (smoothly, even though
                                // the value itself snaps): it spins as fast and in whichever
                                // direction the level is moving, and stops dead when pinned at 0%
                                // or 100%. Released, it keeps its momentum.
                                val turnTracker = androidx.compose.ui.input.pointer.util.VelocityTracker()
                                var turned = 0f
                                horizontalDrag(down.id) { change ->
                                    raw += change.positionChange().x / width
                                    val clamped = raw.coerceIn(0f, 1f)
                                    raw = raw.coerceIn(-0.05f, 1.05f)
                                    turned += (clamped - lastRaw) * DegreesPerFullScrub
                                    lastRaw = clamped
                                    scrubTurn.floatValue = turned
                                    turnTracker.addPosition(change.uptimeMillis, androidx.compose.ui.geometry.Offset(turned, 0f))
                                    // 1% steps, with a detent at each quarter: near 25, 50 or 75%
                                    // the value sticks to the mark and lands with a firm click, so
                                    // it's easy to stop there. Light ticks every 5% between.
                                    val quarter = (clamped * 4).roundToInt() / 4f
                                    val value = if (abs(clamped - quarter) < DetentPull) quarter
                                    else (clamped * 100).roundToInt() / 100f
                                    if (value != scrubValue) {
                                        val step = (value * 20).roundToInt()
                                        when {
                                            value == quarter && (value == 0f || value == 1f) -> haptics.extreme(value == 1f)
                                            value == quarter -> haptics.notch()
                                            step != lastStep -> haptics.tick()
                                        }
                                        lastStep = step
                                        scrubValue = value
                                        onScrub?.invoke(e, value, false)
                                    }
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
                onClick { open(); true }
                onLongClick { currentEntity?.let(onOpen); true }
                if (entity?.kind?.tapActs == true) {
                    customActions = listOf(CustomAccessibilityAction(if (entity.kind == EntityKind.Activate) "Run" else "Toggle") { tap(); true })
                }
            }
            .heightIn(min = minHeight)
            .then(
                when (layout) {
                    // A little more room at the ends than top and bottom, so the badge sits
                    // concentric in the round cap and the text stays clear of the far one.
                    TileLayout.Row -> Modifier.padding(start = 18.dp, end = 20.dp, top = 14.dp, bottom = 14.dp)
                    TileLayout.Stacked -> Modifier.padding(18.dp)
                    TileLayout.Compact -> Modifier
                }
            ),
        contentAlignment = if (layout == TileLayout.Compact) Alignment.Center else Alignment.CenterStart,
    ) {
        val badgeSize = when {
            !roomy || layout == TileLayout.Compact -> 46.dp
            layout == TileLayout.Stacked -> 72.dp
            else -> 60.dp
        }
        val glyphSize = badgeSize * .52f
        val badgeView = @Composable {
            Box(
                Modifier
                    .size(badgeSize)
                    .onPlaced { placed[1] = it }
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
                    targetState = glyph,
                    transitionSpec = {
                        (fadeIn(ExpressiveSprings.fastEffects()) + androidx.compose.animation.scaleIn(ExpressiveSprings.fastSpatial(), 0.6f)) togetherWith
                            (fadeOut(ExpressiveSprings.fastEffects()) + androidx.compose.animation.scaleOut(ExpressiveSprings.fastSpatial(), 0.6f))
                    },
                    label = "tileIcon",
                ) { icon ->
                    if (icon.isDoor) {
                        DoorIcon(shown?.doorOpen == true, onBadge, Modifier.size(glyphSize))
                    } else if (entity?.kind == EntityKind.Light) {
                        BulbIcon(icon, level = { level }, ink = onBadge, modifier = Modifier.size(glyphSize))
                    } else {
                        Icon(
                            icon, null, tint = onBadge,
                            modifier = Modifier.size(glyphSize).lockSwing(swing),
                        )
                    }
                }
            }
        }
        val textView = @Composable {
            Column(Modifier.fillMaxWidth()) {
                Text(
                    entity?.name ?: entityId,
                    style = if (roomy) MaterialTheme.typography.titleMediumEmphasized else MaterialTheme.typography.titleSmallEmphasized,
                    color = content,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val stateStyle = MaterialTheme.typography.bodySmall
                val fullWidth = remember(label, stateStyle, textMeasurer) {
                    if (compactLabel == label) 0 else textMeasurer.measure(label, style = stateStyle, maxLines = 1).size.width
                }
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val shownLabel = if (compactLabel != label && fullWidth > constraints.maxWidth) compactLabel else label
                    AnimatedContent(
                        targetState = if (scrubbing) "${(scrubValue * 100).roundToInt()}%" else shownLabel,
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
                            style = if (scrubbing) MaterialTheme.typography.labelLargeEmphasized else stateStyle,
                            color = content.copy(alpha = 0.78f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        when (layout) {
            TileLayout.Row -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                badgeView(); textView()
            }
            // Badge up top, name along the bottom, as a tall card reads.
            TileLayout.Stacked -> Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
                badgeView(); textView()
            }
            TileLayout.Compact -> badgeView()
        }
    }
}

/**
 * Scales every glow (a lit light's tile, the camera card's) at every level, in both themes, so
 * they stay in proportion to each other when tuned.
 */
const val GlowScale = 0.75f

/**
 * How a tile arranges itself for the room it's given: [Row], badge beside the name (the usual);
 * [Stacked], badge above the name, for a tall tile; [Compact], the badge alone, for a tile too
 * narrow for words (its name is still read out, and shown in its controls).
 */
enum class TileLayout { Row, Stacked, Compact }
