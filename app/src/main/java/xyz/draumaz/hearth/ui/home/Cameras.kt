package xyz.draumaz.hearth.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.core.graphics.scale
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
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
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
import xyz.draumaz.hearth.ui.theme.HearthTheme
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import kotlin.math.roundToInt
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
 * favourites on a wide window), with a live thumbnail strip below when multiple cameras are selected.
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
    maxCardHeight: Dp = Dp.Unspecified,
) {
    val pager = rememberPagerState { cameras.size }
    val haptics = rememberHaptics()
    LaunchedEffect(pager) {
        var last = pager.currentPage
        androidx.compose.runtime.snapshotFlow { pager.currentPage }.collect { if (it != last) { last = it; haptics.tick() } }
    }
    // Each card's latest picture, measured; the one in front lights the glow behind the pager.
    val tones = remember { androidx.compose.runtime.mutableStateMapOf<String, FrameTone>() }
    val front = cameras.getOrNull(pager.currentPage)?.entityId
    val tone = front?.takeIf { it != expandedId }?.let { tones[it] }
    val dark = HearthTheme.dark
    // Eased, so a brighter or differently coloured picture (or the next camera) glides in.
    val glowColor by androidx.compose.animation.animateColorAsState(tone?.color ?: Color.Black, tween(900), label = "camGlowColor")
    val glowStrength by androidx.compose.animation.core.animateFloatAsState(tone?.strength ?: 0f, tween(900), label = "camGlowStrength")
    val glowPaint = remember { android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG) }
    val side = if (fill) 0.dp else 20.dp
    val scope = rememberCoroutineScope()
    Column(modifier) {
        HorizontalPager(
            state = pager,
            // Filling a pane, the card is the pane: no peek at the neighbours on either side.
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = side),
            modifier = (if (fill) Modifier.weight(1f) else Modifier)
                // The card's glow, like a lit light's tile: its picture's colour, as strong as
                // the picture is bright. Drawn here, outside the pager's clip, behind the card.
                .drawBehind {
                    val a = glowStrength * (if (dark) 0.55f else 0.4f) * xyz.draumaz.hearth.ui.components.GlowScale
                    if (a < 0.005f) return@drawBehind
                    val blur = 30.dp.toPx()
                    if (glowPaint.maskFilter == null) {
                        glowPaint.maskFilter = android.graphics.BlurMaskFilter(blur, android.graphics.BlurMaskFilter.Blur.NORMAL)
                    }
                    glowPaint.color = glowColor.copy(alpha = a).toArgb()
                    val inset = side.toPx() + 8.dp.toPx()
                    val r = 32.dp.toPx()
                    drawContext.canvas.nativeCanvas.drawRoundRect(
                        inset, 8.dp.toPx() + 4.dp.toPx(), size.width - inset, size.height - 8.dp.toPx() + 4.dp.toPx(),
                        r, r, glowPaint,
                    )
                },
            pageSpacing = 12.dp,
            key = { cameras[it].entityId },
        ) { page ->
            val camera = cameras[page]
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .then(
                        if (fill) Modifier.fillMaxSize()
                        else Modifier.fillMaxWidth().layout { measurable, constraints ->
                            val w = constraints.maxWidth
                            val natural = (w / (16f / 10f)).roundToInt()
                            val h = if (maxCardHeight != Dp.Unspecified) natural.coerceAtMost(maxCardHeight.roundToPx()) else natural
                            val placeable = measurable.measure(Constraints.fixed(w, h))
                            layout(w, h) { placeable.place(0, 0) }
                        }
                    )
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
                    pane = fill,
                    onTone = { tones[camera.entityId] = it },
                    visible = expandedId != camera.entityId,
                    live = pager.currentPage == page && expandedId == null,
                    refreshSec = refreshSec,
                    onClick = { haptics.tap(); onExpand(camera.entityId) },
                    onLongPress = { haptics.press(); onLongPress(camera.entityId) },
                )
            }
        }
        if (fill && cameras.size > 1) {
            CameraStrip(cameras, pager.currentPage, vm, refreshSec, expandedId == null) { page ->
                scope.launch { pager.animateScrollToPage(page) }
            }
        } else if (cameras.size > 1) {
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

@Composable
private fun CameraStrip(
    cameras: List<EntityState>, selected: Int, vm: HearthViewModel,
    refreshSec: Int, active: Boolean, select: (Int) -> Unit,
) {
    val list = rememberLazyListState()
    val resumed = rememberResumed()
    val accent = MaterialTheme.colorScheme.primary
    LaunchedEffect(selected, cameras.size) {
        val layout = list.layoutInfo
        if (layout.visibleItemsInfo.none {
                it.index == selected && it.offset >= 0 && it.offset + it.size <= layout.viewportEndOffset
            }) list.animateScrollToItem(selected.coerceIn(cameras.indices))
    }
    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        val gap = 12.dp
        val width = ((maxWidth + gap) / cameras.size - gap).coerceIn(120.dp, 180.dp)
        LazyRow(
            state = list, modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(gap, Alignment.CenterHorizontally),
        ) {
            items(cameras.size, key = { cameras[it].entityId }) { index ->
                val camera = cameras[index]
                val id = camera.entityId
                val current = index == selected
                // Only visible neighbours poll. Keep these small stills out of the hero cache.
                var preview by remember(id) { mutableStateOf<ImageBitmap?>(null) }
                val hero = vm.cameraFrames[id]
                LaunchedEffect(id, current, resumed, active, refreshSec) {
                    if (!active || !resumed || current) return@LaunchedEffect
                    while (true) {
                        vm.cameraSnapshot(id, 360)?.let { preview = it }
                        delay(refreshSec.coerceAtLeast(5) * 1000L)
                    }
                }
                val shape = if (current) RoundedCornerShape(32.dp, 12.dp, 32.dp, 12.dp) else RoundedCornerShape(20.dp)
                Column(
                    Modifier.width(width).clip(shape)
                        .background(if (current) accent else MaterialTheme.colorScheme.surfaceContainerHigh)
                        .selectable(current, onClick = { select(index) })
                        .padding(3.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(Modifier.fillMaxWidth().height(78.dp).clip(shape), contentAlignment = Alignment.Center) {
                        val image = if (current) hero ?: preview else preview ?: hero
                        if (image != null) Image(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        else Icon(Icons.Rounded.VideocamOff, null)
                    }
                    Text(camera.name, style = MaterialTheme.typography.labelMedium,
                        color = if (current) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(8.dp))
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
    onTone: (FrameTone) -> Unit,
    pane: Boolean,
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
        CameraCard(camera, vm, live, refreshSec, onClick, onLongPress, Modifier.sharedCamera(camera.entityId, this), onTone, pane)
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
    onTone: (FrameTone) -> Unit,
    pane: Boolean,
) {
    val resumed = rememberResumed()
    val frame = vm.cameraFrames[camera.entityId]
    // Measure each new picture off the main thread, for the glow behind the card.
    LaunchedEffect(frame) {
        val f = frame ?: return@LaunchedEffect
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { toneOf(f) }?.let(onTone)
    }
    var failed by remember(camera.entityId) { mutableStateOf(false) }
    // Counts fresh frames, so the live dot can blink as each one lands.
    var frames by remember(camera.entityId) { mutableIntStateOf(0) }
    val widthPx = with(LocalDensity.current) { 720.dp.roundToPx() }

    LaunchedEffect(camera.entityId, live && resumed, refreshSec) {
        // A neighbouring page fetches one frame so it isn't blank when swiped to, then idles.
        if (!(live && resumed)) {
            if (!pane && resumed && vm.cameraFrames[camera.entityId] == null) {
                vm.cameraSnapshot(camera.entityId, widthPx)?.let { vm.cameraFrames[camera.entityId] = it }
            }
            return@LaunchedEffect
        }
        while (true) {
            val next = vm.cameraSnapshot(camera.entityId, widthPx)
            if (next != null) {
                vm.cameraFrames[camera.entityId] = next
                failed = false
                frames++
            } else if (vm.cameraFrames[camera.entityId] == null) {
                failed = true
            }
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
private fun LivePill(
    live: Boolean,
    frames: Int,
    modifier: Modifier = Modifier,
    label: String = if (live) "LIVE" else "PAUSED",
) {
    val blink = remember { Animatable(1f) }
    LaunchedEffect(frames) {
        if (frames <= 1) return@LaunchedEffect // the first frame is news enough
        // Eases out (no snap to dark, which read as a glitch) and springs back, overshooting a
        // touch so the dot pops a little as it relights; a new frame mid-blink picks up from
        // wherever the dot is.
        blink.animateTo(0.2f, tween(170, easing = androidx.compose.animation.core.FastOutLinearInEasing))
        blink.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = 320f))
    }
    val labelStyle = MaterialTheme.typography.labelSmall
    // Half the capitals' height (about 0.72 em in most sans faces): the dot centres on the
    // letters themselves, not on their line box, whose room for descenders "LIVE" never uses.
    val capHalf = with(LocalDensity.current) { (labelStyle.fontSize.toPx() * 0.36f).roundToInt() }
    Surface(modifier, shape = CircleShape, color = Color.Black.copy(alpha = 0.45f)) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 5.dp)) {
            Box(
                Modifier
                    .alignBy { it.measuredHeight / 2 + capHalf }
                    .size(8.dp)
                    .graphicsLayer {
                        alpha = if (live) blink.value.coerceIn(0f, 1f) else 0.6f
                        // Shrinks a little as it dims; the spring's overshoot swells it past full
                        // size as it relights, like an LED catching.
                        val s = if (live) 0.7f + 0.3f * blink.value else 1f
                        scaleX = s; scaleY = s
                    }
                    .background(if (live) Color(0xFFFF4D4D) else Color.White, CircleShape)
            )
            Spacer(Modifier.width(6.dp))
            Text(label, style = labelStyle, color = Color.White, modifier = Modifier.alignByBaseline())
        }
    }
}

/** The Quick Settings card keeps its own frames so a previous visit never looks live. */
@Composable
internal fun CameraPreview(camera: EntityState, vm: HearthViewModel, maxHeight: Dp) {
    val resumed = rememberResumed()
    BoxWithConstraints(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Color.Black),
        contentAlignment = Alignment.Center,
    ) {
        val width = constraints.maxWidth.coerceIn(1, 1280)
        val height = minOf(maxWidth * 9 / 16, maxHeight)
        var frame by remember(camera.entityId, resumed) { mutableStateOf<CameraFrame<ImageBitmap>?>(null) }
        LaunchedEffect(camera.entityId, resumed, width) {
            if (resumed) vm.cameraFeed(camera.entityId, width, initialStill = true).collect { frame = it }
        }
        Box(Modifier.fillMaxWidth().height(height), contentAlignment = Alignment.Center) {
            val current = frame
            val image = current?.image
            when {
                !resumed -> Unit
                current == null -> LoadingIndicator()
                image == null -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Rounded.VideocamOff, null, tint = Color.White)
                    Text("No picture · Retrying…", color = Color.White, style = MaterialTheme.typography.labelLarge)
                }
                else -> {
                    Image(image, camera.name, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                    val label = when (current.mode) {
                        FeedMode.Still -> "CONNECTING"
                        FeedMode.Live -> "LIVE"
                        FeedMode.Refreshing -> "1s REFRESH"
                    }
                    LivePill(current.mode == FeedMode.Live, 0, Modifier.align(Alignment.TopStart).padding(12.dp), label)
                }
            }
        }
    }
}

/**
 * A camera filling the screen, streaming MJPEG from Home Assistant's proxy (falling back to a
 * still a second when the camera has no stream). Pinch to zoom, double-tap to zoom in or back
 * out; the zoom springs home when you let go below 1×. It carries no background of its own:
 * the page behind fades away while it's up, so what shows through its letterboxing is the
 * Home screen's real backdrop, one continuous surface through the morph.
 */
@Composable
fun CameraFullscreen(
    camera: EntityState,
    vm: HearthViewModel,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val resumed = rememberResumed()
    val frame = vm.cameraFrames[camera.entityId]
    var streaming by remember { mutableStateOf(true) }
    val widthPx = with(LocalDensity.current) { 1600.dp.roundToPx() }.coerceAtMost(1920)
    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()
    val registry by vm.registry.collectAsStateWithLifecycle()
    val ptz = remember(camera.entityId, registry) { vm.ptz(camera.entityId) }

    LaunchedEffect(camera.entityId, resumed) {
        if (!resumed) return@LaunchedEffect
        vm.cameraFeed(camera.entityId, widthPx, initialStill = frame == null).collect { next ->
            next.image?.let { vm.cameraFrames[camera.entityId] = it }
            streaming = next.mode != FeedMode.Refreshing
        }
    }

    var zoom by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    val zoomAnim = remember { androidx.compose.animation.core.Animatable(1f) }
    var viewSize by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
    // How far the zoomed picture can pan each way before its edge comes into view.
    fun panLimit(): Offset {
        val f = frame ?: return Offset.Zero
        if (viewSize.width == 0 || f.width == 0 || f.height == 0) return Offset.Zero
        val fit = minOf(viewSize.width / f.width.toFloat(), viewSize.height / f.height.toFloat())
        return Offset(
            ((f.width * fit * zoom - viewSize.width) / 2f).coerceAtLeast(0f),
            ((f.height * fit * zoom - viewSize.height) / 2f).coerceAtLeast(0f),
        )
    }
    val fling = remember { PanFling() }
    val decay = androidx.compose.animation.rememberSplineBasedDecay<Float>()
    val stretch = with(LocalDensity.current) { 90.dp.toPx() }
    val transform = rememberTransformableState { z, p, _ ->
        zoom = (zoom * z).coerceIn(0.8f, 5f)
        if (zoom > 1.01f) {
            if (!fling.live) {
                fling.live = true
                fling.job?.cancel()
                fling.tracker.resetTracking()
                fling.travel = Offset.Zero
            }
            fling.travel += p
            fling.tracker.addPosition(android.os.SystemClock.uptimeMillis(), fling.travel)
            val limit = panLimit()
            pan = Offset(rubberBand(pan.x, p.x, limit.x, stretch), rubberBand(pan.y, p.y, limit.y, stretch))
        }
    }
    LaunchedEffect(transform.isTransformInProgress) {
        if (transform.isTransformInProgress) return@LaunchedEffect
        val flung = fling.live
        fling.live = false
        if (zoom < 1f) {
            fling.job?.cancel()
            zoomAnim.snapTo(zoom)
            launch { zoomAnim.animateTo(1f, ExpressiveSprings.jelly()) { zoom = value } }
            pan = Offset.Zero
        } else if (zoom > 1.01f) {
            // Let go mid-swipe and the picture glides on as a scroll does, slowing on Android's
            // fling curve, and bounces off an edge it runs into (or springs back from past one).
            val v = if (flung) fling.tracker.calculateVelocity() else androidx.compose.ui.unit.Velocity.Zero
            val limit = panLimit()
            fling.job = scope.launch {
                launch { glide(pan.x, v.x, limit.x, decay) { pan = pan.copy(x = it) } }
                launch { glide(pan.y, v.y, limit.y, decay) { pan = pan.copy(y = it) } }
            }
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

    // No scrim and no backdrop of its own: the page behind fades away instead (see HomeScreen's
    // pageFade), so the view floats over Home's real backdrop and the morph never spawns a
    // second copy of it.
    Box(
        Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = {
                    haptics.tap()
                    fling.job?.cancel()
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
                },
        ) {
            frame?.let { bmp ->
                Image(
                    bmp, camera.name,
                    Modifier
                        .fillMaxSize()
                        .onSizeChanged { viewSize = it }
                        .graphicsLayer { scaleX = zoom; scaleY = zoom; translationX = pan.x; translationY = pan.y },
                    contentScale = ContentScale.Fit,
                )
            } ?: LoadingIndicator(Modifier.align(Alignment.Center))

            Row(
                Modifier
                    .fillMaxWidth()
                    .graphicsLayer { alpha = 1f - (progress() * 4f + back.value * 3f).coerceAtMost(1f) }
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(camera.name, style = MaterialTheme.typography.titleLargeEmphasized, color = MaterialTheme.colorScheme.onSurface)
                    Text(if (streaming) "Live stream" else "Refreshing every second", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f))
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

/** A pan gesture's travel and speed, and the glide that follows it. */
private class PanFling {
    val tracker = androidx.compose.ui.input.pointer.util.VelocityTracker()
    var travel = Offset.Zero
    var live = false
    var job: kotlinx.coroutines.Job? = null
}

/**
 * One step of a pan along one axis: inside [limit] it follows the finger; pulled further past
 * the edge, it gives less and less, as Android's overscroll does.
 */
private fun rubberBand(at: Float, delta: Float, limit: Float, stretch: Float): Float {
    val over = kotlin.math.abs(at) - limit
    val outward = delta != 0f && kotlin.math.sign(delta) == kotlin.math.sign(at)
    return if (over > 0f && outward) at + delta * 0.5f / (1f + over / stretch) else at + delta
}

/**
 * Carries a released pan on along one axis: from past the edge, a spring back to it; otherwise
 * a decay on Android's scroll curve, and if that hits the edge, the speed it hit with throws the
 * picture a little past and springs it back.
 */
private suspend fun glide(
    from: Float,
    velocity: Float,
    limit: Float,
    decay: androidx.compose.animation.core.DecayAnimationSpec<Float>,
    set: (Float) -> Unit,
) {
    val a = Animatable(from)
    val bounce = spring<Float>(dampingRatio = 0.62f, stiffness = 420f)
    if (kotlin.math.abs(from) > limit) {
        a.animateTo(from.coerceIn(-limit, limit), bounce, initialVelocity = velocity * 0.4f) { set(value) }
        return
    }
    if (kotlin.math.abs(velocity) < 50f) return
    a.updateBounds(-limit, limit)
    val r = a.animateDecay(velocity, decay) { set(value) }
    if (r.endReason == androidx.compose.animation.core.AnimationEndReason.BoundReached) {
        val hit = r.endState.velocity.coerceIn(-3000f, 3000f) * 0.45f
        a.updateBounds(null, null)
        a.animateTo(a.value, bounce, initialVelocity = hit) { set(value) }
    }
}

/** A picture's glow: its average colour at full brightness, and how strongly to glow (0–1). */
@androidx.compose.runtime.Immutable
class FrameTone(val color: Color, val strength: Float)

/**
 * Averages [frame] over a tiny copy (a few hundred pixels is plenty for a mean, and cheap). The
 * colour is lifted to full brightness so its hue shows in the glow; the strength follows the
 * picture's luminance, so a sunlit room glows and a camera in the dark barely does.
 */
private fun toneOf(frame: ImageBitmap): FrameTone? {
    var b = frame.asAndroidBitmap()
    if (b.config == android.graphics.Bitmap.Config.HARDWARE) b = b.copy(android.graphics.Bitmap.Config.ARGB_8888, false) ?: return null
    val w = 24
    val h = (24f * b.height / b.width.coerceAtLeast(1)).toInt().coerceIn(1, 48)
    val small = b.scale(w, h)
    val px = IntArray(w * h)
    small.getPixels(px, 0, w, 0, 0, w, h)
    if (small !== b) small.recycle()
    var r = 0.0; var g = 0.0; var bl = 0.0
    for (p in px) { r += (p shr 16 and 0xFF); g += (p shr 8 and 0xFF); bl += (p and 0xFF) }
    val n = px.size * 255.0
    val mr = (r / n).toFloat(); val mg = (g / n).toFloat(); val mb = (bl / n).toFloat()
    val luminance = 0.2126f * mr + 0.7152f * mg + 0.0722f * mb
    val top = maxOf(mr, mg, mb).coerceAtLeast(0.001f)
    // A mostly grey picture's lifted colour is near white: soften it toward the warm glow of a
    // lit room rather than a cold flash.
    val color = Color(mr / top, mg / top, mb / top)
    return FrameTone(
        androidx.compose.ui.graphics.lerp(color, Color(0xFFFFE2C4), 0.25f),
        // Most pictures average 0.15–0.6: map that to a faint-to-full glow.
        ((luminance - 0.08f) / 0.5f).coerceIn(0f, 1f),
    )
}
