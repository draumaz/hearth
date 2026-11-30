package xyz.draumaz.hearth.ui.home

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material.icons.rounded.ZoomOut
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import xyz.draumaz.hearth.ha.Ptz
import xyz.draumaz.hearth.ha.PtzMove
import xyz.draumaz.hearth.ui.components.ExpressiveSprings
import xyz.draumaz.hearth.ui.components.glass
import xyz.draumaz.hearth.ui.components.rememberHaptics
import xyz.draumaz.hearth.ui.components.rememberSpin

/**
 * Pan/tilt/zoom for the full-screen camera, as Lexeme's and Nickel's glass scallop grown into a
 * dial: a frosted 12-sided cookie turning slowly under four arrows, with two smaller 9-sided
 * scallops for zoom. Every nudge kicks the glass round the way the camera turns (left spins it
 * back, right forward; up and down give it a nod), and the dial leans that way too. Holding an
 * arrow keeps nudging.
 */
@Composable
fun PtzPad(ptz: Ptz, onMove: (PtzMove) -> Unit, modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme
    val lean = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    val dialKick = remember { Animatable(0f) }
    val dialNod = remember { Animatable(1f) }
    val zoomKick = remember { Animatable(0f) }
    val zoomPulse = remember { Animatable(1f) }
    val idle by rememberSpin(10f)

    val nudge: (PtzMove) -> Unit = { move ->
        onMove(move)
        val d = 7f
        val toward = when (move) {
            PtzMove.Up -> Offset(0f, -d)
            PtzMove.Down -> Offset(0f, d)
            PtzMove.Left -> Offset(-d, 0f)
            PtzMove.Right -> Offset(d, 0f)
            else -> Offset.Zero
        }
        scope.launch {
            lean.animateTo(toward, ExpressiveSprings.fastSpatial())
            lean.animateTo(Offset.Zero, ExpressiveSprings.jelly())
        }
        when (move) {
            PtzMove.Left, PtzMove.Right, PtzMove.Up, PtzMove.Down, PtzMove.Home -> scope.launch {
                val turn = when (move) {
                    PtzMove.Left -> -45f
                    PtzMove.Right -> 45f
                    PtzMove.Up -> -15f
                    PtzMove.Down -> 15f
                    else -> 120f
                }
                dialKick.animateTo(dialKick.value + turn, KickSpring)
            }.also {
                if (move == PtzMove.Up || move == PtzMove.Down) scope.launch {
                    dialNod.animateTo(0.93f, ExpressiveSprings.fastSpatial())
                    dialNod.animateTo(1f, ExpressiveSprings.jelly())
                }
            }
            PtzMove.ZoomIn, PtzMove.ZoomOut -> {
                val zoomIn = move == PtzMove.ZoomIn
                scope.launch { zoomKick.animateTo(zoomKick.value + if (zoomIn) 60f else -60f, KickSpring) }
                scope.launch {
                    zoomPulse.animateTo(if (zoomIn) 1.08f else 0.92f, ExpressiveSprings.fastSpatial())
                    zoomPulse.animateTo(1f, ExpressiveSprings.jelly())
                }
            }
        }
    }

    Row(
        modifier
            // The full-screen viewer zooms on a double-tap and pinches/drags anywhere, so two quick
            // nudges would also zoom the picture. Swallow every touch on the pad and a margin
            // around it; the buttons inside have already seen them (children go first).
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) awaitPointerEvent().changes.forEach { it.consume() }
                }
            }
            .padding(PadMargin),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (ptz.canPanTilt) {
            Box(
                Modifier
                    .size(DialSize)
                    .graphicsLayer {
                        translationX = lean.value.x * density
                        translationY = lean.value.y * density
                    },
            ) {
                GlassScallop(
                    MaterialShapes.Cookie12Sided.toShape(),
                    rotation = { idle + dialKick.value },
                    scale = { dialNod.value },
                    tint = colors.primaryContainer,
                    modifier = Modifier.matchParentSize(),
                )
                val ink = colors.onPrimaryContainer
                PadButton(ptz, PtzMove.Up, Icons.Rounded.KeyboardArrowUp, "Tilt up", nudge, ink, Modifier.align(Alignment.TopCenter).padding(top = 12.dp))
                PadButton(ptz, PtzMove.Down, Icons.Rounded.KeyboardArrowDown, "Tilt down", nudge, ink, Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp))
                PadButton(ptz, PtzMove.Left, Icons.Rounded.KeyboardArrowLeft, "Pan left", nudge, ink, Modifier.align(Alignment.CenterStart).padding(start = 12.dp))
                PadButton(ptz, PtzMove.Right, Icons.Rounded.KeyboardArrowRight, "Pan right", nudge, ink, Modifier.align(Alignment.CenterEnd).padding(end = 12.dp))
                if (ptz[PtzMove.Home] != null) {
                    PadButton(ptz, PtzMove.Home, Icons.Rounded.CenterFocusStrong, "Home position", nudge, ink, Modifier.align(Alignment.Center), repeat = false)
                }
            }
        }
        if (ptz.canZoom) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                for ((move, icon, label, sign) in listOf(
                    Quad(PtzMove.ZoomIn, Icons.Rounded.ZoomIn, "Zoom in", 1f),
                    Quad(PtzMove.ZoomOut, Icons.Rounded.ZoomOut, "Zoom out", -1f),
                )) {
                    Box(Modifier.size(ZoomSize), contentAlignment = Alignment.Center) {
                        GlassScallop(
                            MaterialShapes.Cookie9Sided.toShape(),
                            // The pair counter-rotate, like meshed gears.
                            rotation = { sign * (idle * 1.6f + zoomKick.value) },
                            scale = { zoomPulse.value },
                            tint = colors.secondaryContainer,
                            modifier = Modifier.matchParentSize(),
                        )
                        PadButton(ptz, move, icon, label, nudge, colors.onSecondaryContainer)
                    }
                }
            }
        }
    }
}

/** Frosted glass in a scallop that turns (read in draw only) while its contents stay upright. */
@Composable
private fun GlassScallop(shape: Shape, rotation: () -> Float, scale: () -> Float, tint: Color, modifier: Modifier = Modifier) {
    Box(
        modifier
            .graphicsLayer {
                rotationZ = rotation()
                scaleX = scale()
                scaleY = scale()
            }
            .glass(shape, tint = tint.copy(alpha = GlassTint), fallback = tint.copy(alpha = 0.88f)),
    )
}

private data class Quad(val move: PtzMove, val icon: ImageVector, val label: String, val sign: Float)

/** Lexeme's search-scallop kick: a loose, low spring that overshoots and settles. */
private val KickSpring = spring<Float>(dampingRatio = 0.45f, stiffness = Spring.StiffnessLow)

/** Lexeme's 80dp scallop, grown to hold four arrows with room to thumb them. */
private val DialSize = 200.dp
private val ZoomSize = 76.dp

/** How far past the glass touches are kept from the picture behind. */
internal val PadMargin = 12.dp

/** Nickel's add-button tint strength, so the glass holds its own over a bright picture. */
private const val GlassTint = 0.5f

@Composable
private fun PadButton(
    ptz: Ptz,
    move: PtzMove,
    icon: ImageVector,
    label: String,
    onMove: (PtzMove) -> Unit,
    ink: Color,
    modifier: Modifier = Modifier,
    repeat: Boolean = true,
) {
    val enabled = ptz[move] != null
    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()
    val fire by rememberUpdatedState(onMove)
    var pressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (pressed) 0.84f else 1f, ExpressiveSprings.fastSpatial(), label = "ptzPress")
    Box(
        modifier
            .size(52.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale; alpha = if (enabled) 1f else 0.3f }
            .background(if (pressed) ink.copy(alpha = 0.14f) else Color.Transparent, CircleShape)
            .then(
                if (!enabled) Modifier else Modifier.pointerInput(repeat) {
                    // Press nudges at once; holding keeps nudging until let go.
                    awaitEachGesture {
                        awaitFirstDown()
                        pressed = true
                        haptics.tick()
                        fire(move)
                        val repeater = if (!repeat) null else scope.launch {
                            delay(450)
                            while (true) {
                                haptics.tick()
                                fire(move)
                                delay(350)
                            }
                        }
                        waitForUpOrCancellation()
                        repeater?.cancel()
                        pressed = false
                    }
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, label, tint = ink, modifier = Modifier.size(30.dp))
    }
}

