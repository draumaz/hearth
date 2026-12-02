package xyz.draumaz.hearth.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.VideocamOff
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import xyz.draumaz.hearth.ha.EntityState
import xyz.draumaz.hearth.ui.HearthViewModel
import xyz.draumaz.hearth.ui.components.ExpressiveSprings
import xyz.draumaz.hearth.ui.components.rememberHaptics
import kotlin.math.absoluteValue

/** The shared-element scope the camera card morphs into its full-screen view through. */
val LocalSharedScope = staticCompositionLocalOf<SharedTransitionScope?> { null }

/** Bouncy bounds for the card-to-full-screen morph, so it lands with a little give. */
val CameraBounds = BoundsTransform { _, _ ->
    spring(dampingRatio = 0.78f, stiffness = 380f, visibilityThreshold = Rect.VisibilityThreshold)
}

fun cameraKey(id: String) = "camera/$id"

/**
 * Whether the screen is resumed. Cameras only fetch frames while it is: a phone in a pocket
 * on the home page shouldn't keep pulling JPEGs.
 */
@Composable
private fun rememberResumed(): Boolean {
    val state by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsStateWithLifecycle()
    return state.isAtLeast(Lifecycle.State.RESUMED)
}

/**
 * The home page's big view: one card per camera, swiped through. The current card refreshes
 * its still every [refreshSec]; its neighbours keep their last frame and sit back, slightly
 * smaller and dimmer, until swiped to. [fill] makes it as tall as it's given (the pane beside the
 * favourites on a wide window), cropping the picture rather than leaving space below.
 */
@Composable
fun CameraHero(
    cameras: List<EntityState>,
    vm: HearthViewModel,
    refreshSec: Int,
    expandedId: String?,
    onExpand: (String) -> Unit,
    onLongPress: (String) -> Unit,
    modifier: Modifier = Modifier,
    fill: Boolean = false,
) {
    val pager = rememberPagerState { cameras.size }
    val haptics = rememberHaptics()
    LaunchedEffect(pager) {
        var last = pager.currentPage
        androidx.compose.runtime.snapshotFlow { pager.currentPage }.collect { if (it != last) { last = it; haptics.tick() } }
    }
    Column(modifier) {
        HorizontalPager(
            state = pager,
            // Filling a pane, the card is the pane: no peek at the neighbours on either side.
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = if (fill) 0.dp else 20.dp),
            modifier = if (fill) Modifier.weight(1f) else Modifier,
            pageSpacing = 12.dp,
            key = { cameras[it].entityId },
        ) { page ->
            val camera = cameras[page]
            Box(
                Modifier
                    .then(if (fill) Modifier.fillMaxSize() else Modifier.fillMaxWidth().aspectRatio(16f / 10f))
                    .graphicsLayer {
                        val off = (pager.currentPage - page + pager.currentPageOffsetFraction).absoluteValue.coerceIn(0f, 1f)
                        val s = lerp(1f, 0.9f, off)
                        scaleX = s; scaleY = s
                        alpha = lerp(1f, 0.6f, off)
                    }
            ) {
                CameraPage(
                    camera = camera,
                    vm = vm,
                    visible = expandedId != camera.entityId,
                    live = pager.currentPage == page && expandedId == null,
                    refreshSec = refreshSec,
                    onClick = { haptics.tap(); onExpand(camera.entityId) },
                    onLongPress = { haptics.press(); onLongPress(camera.entityId) },
                )
            }
        }
        if (cameras.size > 1) {
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                repeat(cameras.size) { i ->
                    val selected = pager.currentPage == i
                    val w by animateDpAsState(if (selected) 22.dp else 7.dp, ExpressiveSprings.bouncy(), label = "dot")
                    Box(
                        Modifier
                            .padding(horizontal = 3.dp)
                            .size(w, 7.dp)
                            .clip(CircleShape)
                            .background(if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant)
                    )
                }
            }
        }
    }
}

/** Out of the Column's scope, so this is the plain AnimatedVisibility rather than ColumnScope's. */
@Composable
private fun CameraPage(
    camera: EntityState,
    vm: HearthViewModel,
    visible: Boolean,
    live: Boolean,
    refreshSec: Int,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(ExpressiveSprings.defaultEffects()),
        exit = fadeOut(ExpressiveSprings.fastEffects()),
    ) {
        CameraCard(camera, vm, live, refreshSec, onClick, onLongPress, Modifier.sharedCamera(camera.entityId, this))
    }
}

@Composable
fun Modifier.sharedCamera(id: String, visibility: AnimatedVisibilityScope): Modifier {
    val shared = LocalSharedScope.current ?: return this
    return with(shared) {
        this@sharedCamera.sharedBounds(
            rememberSharedContentState(cameraKey(id)),
            animatedVisibilityScope = visibility,
            boundsTransform = CameraBounds,
            resizeMode = SharedTransitionScope.ResizeMode.RemeasureToBounds,
        )
    }
}

@Composable
private fun CameraCard(
    camera: EntityState,
    vm: HearthViewModel,
    live: Boolean,
    refreshSec: Int,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val resumed = rememberResumed()
    var frame by remember(camera.entityId) { mutableStateOf<ImageBitmap?>(null) }
    var failed by remember(camera.entityId) { mutableStateOf(false) }
    // Counts fresh frames, so the live dot can blink as each one lands.
    var frames by remember(camera.entityId) { mutableIntStateOf(0) }
    val widthPx = with(LocalDensity.current) { 720.dp.roundToPx() }

    LaunchedEffect(camera.entityId, live && resumed, refreshSec) {
        // A neighbouring page fetches one frame so it isn't blank when swiped to, then idles.
        if (!(live && resumed)) {
            if (frame == null) vm.cameraSnapshot(camera.entityId, widthPx)?.let { frame = it }
            return@LaunchedEffect
        }
        while (true) {
            val next = vm.cameraSnapshot(camera.entityId, widthPx)
            if (next != null) { frame = next; failed = false; frames++ } else if (frame == null) failed = true
            delay(refreshSec * 1000L)
        }
    }

    Box(
        modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(32.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .pointerInput(Unit) { detectTapGestures(onTap = { onClick() }, onLongPress = { onLongPress() }) },
    ) {
        // The first picture fades in over the placeholder; later ones simply replace it, as a
        // video's next frame would. (A crossfade dims both halfway through: a blink each refresh.)
        val appear by animateFloatAsState(if (frame != null) 1f else 0f, tween(260), label = "frameAppear")
        frame?.let { bmp ->
            Image(bmp, camera.name, Modifier.fillMaxSize().graphicsLayer { alpha = appear }, contentScale = ContentScale.Crop)
        }
        when {
            frame == null && failed -> Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Rounded.VideocamOff, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(36.dp))
                Text("No picture", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            frame == null -> LoadingIndicator(Modifier.align(Alignment.Center))
        }
        // Scrim and caption.
        Box(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .height(80.dp)
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f))))
        )
        Text(
            camera.name,
            style = MaterialTheme.typography.titleMediumEmphasized,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.BottomStart).padding(start = 20.dp, bottom = 16.dp, end = 20.dp),
        )
        if (frame != null) LivePill(live && resumed, frames, Modifier.align(Alignment.TopStart).padding(14.dp))
    }
}

/**
 * "LIVE" with a red dot that blinks as each fresh frame lands ([frames] counts them), so the
 * card shows it's refreshing without the picture itself flickering; "PAUSED" otherwise.
 */
@Composable
private fun LivePill(live: Boolean, frames: Int, modifier: Modifier = Modifier) {
    val blink = remember { Animatable(1f) }
    LaunchedEffect(frames) {
        if (frames <= 1) return@LaunchedEffect // the first frame is news enough
        blink.snapTo(0.15f)
        blink.animateTo(1f, tween(420))
    }
    Surface(modifier, shape = CircleShape, color = Color.Black.copy(alpha = 0.45f)) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(8.dp)
                    .graphicsLayer {
                        alpha = if (live) blink.value else 0.6f
                        // A little swell as it relights, like an LED catching.
                        val s = if (live) 1f + 0.25f * (1f - blink.value) * blink.value * 4f else 1f
                        scaleX = s; scaleY = s
                    }
                    .background(if (live) Color(0xFFFF4D4D) else Color.White, CircleShape)
            )
            Spacer(Modifier.width(6.dp))
            Text(if (live) "LIVE" else "PAUSED", style = MaterialTheme.typography.labelSmall, color = Color.White)
        }
    }
}

/**
 * A camera filling the screen, streaming MJPEG from Home Assistant's proxy (falling back to a
 * still a second when the camera has no stream). Pinch to zoom, double-tap to zoom in or back
 * out; the zoom springs home when you let go below 1×.
 */
@Composable
fun CameraFullscreen(
    camera: EntityState,
    vm: HearthViewModel,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val resumed = rememberResumed()
    var frame by remember { mutableStateOf<ImageBitmap?>(null) }
    var streaming by remember { mutableStateOf(true) }
    val widthPx = with(LocalDensity.current) { 1600.dp.roundToPx() }.coerceAtMost(1920)
    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()
    val registry by vm.registry.collectAsStateWithLifecycle()
    val ptz = remember(camera.entityId, registry) { vm.ptz(camera.entityId) }

    LaunchedEffect(camera.entityId, resumed) {
        if (!resumed) return@LaunchedEffect
        if (frame == null) vm.cameraSnapshot(camera.entityId, widthPx)?.let { frame = it }
        try {
            vm.cameraStream(camera.entityId, widthPx).collect { frame = it; streaming = true }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            // No stream: poll stills instead.
        }
        streaming = false
        while (true) {
            vm.cameraSnapshot(camera.entityId, widthPx)?.let { frame = it }
            delay(1000)
        }
    }

    var zoom by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    val zoomAnim = remember { androidx.compose.animation.core.Animatable(1f) }
    val transform = rememberTransformableState { z, p, _ ->
        zoom = (zoom * z).coerceIn(0.8f, 5f)
        if (zoom > 1.01f) pan += p
    }
    LaunchedEffect(transform.isTransformInProgress) {
        if (!transform.isTransformInProgress && zoom < 1f) {
            zoomAnim.snapTo(zoom)
            launch { zoomAnim.animateTo(1f, ExpressiveSprings.jelly()) { zoom = value } }
            pan = Offset.Zero
        }
    }

    // Swipe down to dismiss (at 1× only; zoomed in, a drag pans). The view follows the finger,
    // shrinks and rounds off while the home page fades in behind it; let go far enough (or
    // flick) and it morphs back into its card from wherever it is.
    val density = LocalDensity.current
    val dismissDistance = with(density) { 140.dp.toPx() }
    val dismiss = remember { androidx.compose.animation.core.Animatable(0f) }
    var closing by remember { mutableStateOf(false) }
    val progress = { (dismiss.value / with(density) { 400.dp.toPx() }).coerceIn(0f, 1f) }
    var armed by remember { mutableStateOf(false) }

    // Predictive back: the system's back swipe shrinks the view toward the side it came from and
    // lets Home show through, as Material's predictive back does; let go to commit, and it morphs
    // into its card from there (layout-based, like the swipe down), or springs back if cancelled.
    val back = remember { androidx.compose.animation.core.Animatable(0f) }
    var backFromLeft by remember { mutableStateOf(true) }
    var backLift by remember { mutableFloatStateOf(0f) }
    androidx.activity.compose.PredictiveBackHandler(enabled = !closing) { events ->
        var startY = Float.NaN
        try {
            events.collect { e ->
                backFromLeft = e.swipeEdge == androidx.activity.BackEventCompat.EDGE_LEFT
                if (startY.isNaN()) startY = e.touchY
                // A little of the finger's rise or fall, so the view feels held, not scripted.
                backLift = (e.touchY - startY) * 0.12f
                back.snapTo(e.progress)
            }
            closing = true
            onClose()
        } catch (e: CancellationException) {
            scope.launch {
                launch { back.animateTo(0f, ExpressiveSprings.jelly()) }
                androidx.compose.animation.core.Animatable(backLift).animateTo(0f, ExpressiveSprings.jelly()) { backLift = value }
            }
            throw e
        }
    }
    val backEdgeShift = with(density) { 24.dp.toPx() }

    // The scrim stays put (and outside the shared bounds) so the home page shows through as it fades.
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = (1f - progress() - 0.45f * back.value).coerceIn(0f, 1f) }
            .background(Color.Black)
    )
    Box(
        Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = {
                    haptics.tap()
                    scope.launch {
                        val target = if (zoom > 1.2f) 1f else 2.5f
                        zoomAnim.snapTo(zoom)
                        if (target == 1f) pan = Offset.Zero
                        zoomAnim.animateTo(target, ExpressiveSprings.bouncy()) { zoom = value }
                    }
                })
            }
            .pointerInput(Unit) {
                // On the unmoving outer box, so touch positions don't slide along with the view.
                val tracker = androidx.compose.ui.input.pointer.util.VelocityTracker()
                detectVerticalDragGestures(
                    onDragStart = { tracker.resetTracking(); armed = false },
                    onVerticalDrag = { change, dy ->
                        if (zoom > 1.01f || closing) return@detectVerticalDragGestures
                        change.consume()
                        tracker.addPosition(change.uptimeMillis, change.position)
                        // Upward pulls meet resistance; downward ones follow the finger.
                        val next = dismiss.value + if (dismiss.value + dy < 0f) dy * 0.25f else dy
                        scope.launch { dismiss.snapTo(next.coerceAtLeast(-dismissDistance * 0.3f)) }
                        val nowArmed = next > dismissDistance
                        if (nowArmed != armed) { armed = nowArmed; haptics.tick() }
                    },
                    onDragEnd = {
                        val flung = tracker.calculateVelocity().y > 1800f
                        if ((armed || flung) && dismiss.value > 0f) {
                            closing = true
                            haptics.confirm()
                            onClose()
                        } else {
                            scope.launch { dismiss.animateTo(0f, ExpressiveSprings.jelly()) }
                        }
                    },
                    onDragCancel = { scope.launch { dismiss.animateTo(0f, ExpressiveSprings.jelly()) } },
                )
            }
            .transformable(transform, canPan = { zoom > 1.01f }),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                // Moved and shrunk in layout, not just drawing, so the shared-bounds morph back to
                // the card starts from where the view visibly is.
                .layout { measurable, constraints ->
                    val p = progress()
                    val b = back.value
                    val s = 1f - 0.22f * p - 0.12f * b
                    val w = (constraints.maxWidth * s).toInt()
                    val h = (constraints.maxHeight * s).toInt()
                    val placeable = measurable.measure(androidx.compose.ui.unit.Constraints.fixed(w, h))
                    // Drifts away from the edge the back swipe started at.
                    val x = (if (backFromLeft) 1f else -1f) * backEdgeShift * b
                    layout(constraints.maxWidth, constraints.maxHeight) {
                        placeable.place(
                            (constraints.maxWidth - w) / 2 + x.toInt(),
                            (constraints.maxHeight - h) / 2 + dismiss.value.coerceAtLeast(0f).toInt() + (backLift * b).toInt(),
                        )
                    }
                }
                .then(modifier)
                .graphicsLayer {
                    // Upward resistance reads as a slight lift rather than a move.
                    translationY = dismiss.value.coerceAtMost(0f)
                    clip = true
                    shape = RoundedCornerShape((36.dp * (progress() * 3f + back.value * 2f)).coerceAtMost(36.dp))
                }
                .background(Color.Black),
        ) {
            frame?.let { bmp ->
                Image(
                    bmp, camera.name,
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer { scaleX = zoom; scaleY = zoom; translationX = pan.x; translationY = pan.y },
                    contentScale = ContentScale.Fit,
                )
            } ?: LoadingIndicator(Modifier.align(Alignment.Center), color = Color.White)

            Row(
                Modifier
                    .fillMaxWidth()
                    .graphicsLayer { alpha = 1f - (progress() * 4f + back.value * 3f).coerceAtMost(1f) }
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(camera.name, style = MaterialTheme.typography.titleLargeEmphasized, color = Color.White)
                    Text(if (streaming) "Live stream" else "Refreshing every second", style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.7f))
                }
                FilledTonalIconButton(onClick = { haptics.tap(); onClose() }, shapes = IconButtonDefaults.shapes()) {
                    Icon(Icons.Rounded.Close, "Close")
                }
            }

            // Pan/tilt/zoom, when the camera's integration offers it, under the picture.
            ptz?.let {
                PtzPad(
                    it,
                    onMove = { move -> it[move]?.let(vm::nudge) },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .graphicsLayer { alpha = 1f - (progress() * 4f + back.value * 3f).coerceAtMost(1f) }
                        .windowInsetsPadding(WindowInsets.safeDrawing)
                        // The pad adds its own touch margin.
                        .padding(bottom = 32.dp - PadMargin),
                )
            }
        }
    }
}
