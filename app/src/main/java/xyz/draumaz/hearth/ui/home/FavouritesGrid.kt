package xyz.draumaz.hearth.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import androidx.compose.ui.zIndex
import xyz.draumaz.hearth.data.TileSpan
import xyz.draumaz.hearth.ui.components.ExpressiveSprings
import xyz.draumaz.hearth.ui.components.TileLayout
import xyz.draumaz.hearth.ui.components.rememberHaptics
import kotlin.math.roundToInt

/** The "Add devices" tile's place in the packing, after the favourites while editing. */
private const val AddKey = "\u0000add"

/** How far the edit frame stands out from its tile. */
private val FrameOutset = 5.dp

/**
 * Home's favourites, each as big as the user made it: packed onto a cell grid twice as fine as
 * the usual tile columns (see [packTiles]), so a tile can be half, one or several columns wide
 * and one to [TileSpan.MaxHeight] rows tall.
 *
 * Editing, every tile wears a frame with three handles (right edge: width; bottom edge: height;
 * corner: both), like a home screen widget being resized. The frame follows the finger and the
 * tile snaps to whole cells under it, with a notch at each step, the rest reflowing around it.
 * A long press and drag moves a tile; the others make way.
 */
@Composable
fun FavouritesGrid(
    order: List<String>,
    spans: Map<String, TileSpan>,
    editing: Boolean,
    roomy: Boolean,
    onReorder: (List<String>) -> Unit,
    onReorderDone: () -> Unit,
    onResize: (String, TileSpan) -> Unit,
    onRemove: (String) -> Unit,
    removeLabel: (String) -> String,
    onTapTile: ((String) -> Unit)? = null,
    addTile: @Composable (Modifier) -> Unit,
    tile: @Composable (id: String, layout: TileLayout, modifier: Modifier) -> Unit,
) {
    val density = LocalDensity.current
    val haptics = rememberHaptics()
    val gap = 14.dp
    val rowHeight = if (roomy) 96.dp else 92.dp
    val minColumn = if (roomy) 220.dp else 164.dp

    // A tile being moved (lifted stays set while it settles back into place after the drop).
    var dragging by remember { mutableStateOf<String?>(null) }
    var lifted by remember { mutableStateOf<String?>(null) }
    var dragOrigin by remember { mutableStateOf(IntOffset.Zero) }
    var dragDelta by remember { mutableStateOf(Offset.Zero) }
    // A tile being resized: its snapped size, and the frame's size under the finger.
    var resizing by remember { mutableStateOf<String?>(null) }
    var resizeSpan by remember { mutableStateOf(TileSpan.Default) }
    var resizeFrame by remember { mutableStateOf(IntSize.Zero) }
    var resizeStart by remember { mutableStateOf(IntSize.Zero) }
    // Holds a freshly released resize span until DataStore emits the persisted value, avoiding a
    // 1-2 frame snap-back flash.
    val optimisticSpans = remember(roomy) { androidx.compose.runtime.mutableStateMapOf<String, TileSpan>() }
    LaunchedEffect(spans) {
        optimisticSpans.entries.removeAll { (k, v) -> spans[k] == v }
    }
    // Read by gestures, which outlive the composition they started in.
    val currentSpans by rememberUpdatedState(spans)

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val widthPx = constraints.maxWidth
        val gapPx = with(density) { gap.roundToPx() }
        val rowPx = with(density) { rowHeight.roundToPx() }
        val baseColumns = ((widthPx + gapPx) / (with(density) { minColumn.roundToPx() } + gapPx)).coerceAtLeast(1)
        val columns = baseColumns * 2
        val cellPx = (widthPx - gapPx * (columns - 1)).toFloat() / columns

        fun spanOf(id: String) = if (id == resizing) resizeSpan else optimisticSpans[id] ?: currentSpans[id]
            ?: if (roomy) expandedSpan(id, columns) else TileSpan.Default
        fun rectOf(c: TileCell): IntRect {
            val left = (c.x * (cellPx + gapPx)).roundToInt()
            val top = c.y * (rowPx + gapPx)
            val w = (c.w * cellPx + (c.w - 1) * gapPx).roundToInt()
            val h = c.h * rowPx + (c.h - 1) * gapPx
            return IntRect(left, top, left + w, top + h)
        }
        fun pack(ids: List<String>) = packTiles(if (editing) ids + AddKey else ids, columns, ::spanOf)

        val cells = pack(order)
        val rows = rowsOf(cells.values)
        val height by animateIntAsState(
            if (rows == 0) 0 else rows * (rowPx + gapPx) - gapPx,
            ExpressiveSprings.defaultSpatial(Int.VisibilityThreshold),
            label = "favouritesHeight",
        )

        val currentOrder by rememberUpdatedState(order)
        val currentCells by rememberUpdatedState(cells)
        val currentOnTapTile by rememberUpdatedState(onTapTile)

        Box(
            Modifier
                .fillMaxWidth()
                .height(with(density) { height.toDp() })
                .pointerInput(editing, columns) {
                    if (!editing) return@pointerInput
                    detectTapGestures(onTap = { pos ->
                        val tap = currentOnTapTile ?: return@detectTapGestures
                        val hit = currentCells.entries.firstOrNull { (id, c) -> id != AddKey && rectOf(c).contains(pos.round()) }
                        if (hit != null) {
                            haptics.tap()
                            tap(hit.key)
                        }
                    })
                }
                .pointerInput(editing, columns) {
                    if (!editing) return@pointerInput
                    var working = emptyList<String>()
                    // The tile last swapped with: not swapped back until the finger leaves it,
                    // or tiles of different sizes would trade places on every move.
                    var lastSwap: String? = null
                    var lastSwapAt = 0L
                    detectDragGesturesAfterLongPress(
                        onDragStart = { pos ->
                            val hit = currentCells.entries.firstOrNull { (id, c) -> id != AddKey && rectOf(c).contains(pos.round()) }
                            if (hit != null) {
                                working = currentOrder
                                dragging = hit.key; lifted = hit.key
                                dragOrigin = rectOf(hit.value).topLeft
                                dragDelta = Offset.Zero
                                lastSwap = null
                                lastSwapAt = 0L
                                haptics.press()
                            }
                        },
                        onDrag = { change, amount ->
                            val id = dragging ?: return@detectDragGesturesAfterLongPress
                            change.consume()
                            dragDelta += amount
                            val layoutNow = pack(working)
                            val mine = rectOf(layoutNow.getValue(id))
                            val visualTopLeft = dragOrigin + dragDelta.round()
                            val center = IntOffset(visualTopLeft.x + mine.width / 2, visualTopLeft.y + mine.height / 2)
                            // Require the dragged center to enter a target's inner region so brushing
                            // a 1px edge doesn't trigger rapid-fire swaps.
                            val over = layoutNow.entries.firstOrNull { (other, c) ->
                                if (other == id || other == AddKey) return@firstOrNull false
                                val r = rectOf(c)
                                val ix = (r.width * 0.12f).roundToInt()
                                val iy = (r.height * 0.12f).roundToInt()
                                center.x in (r.left + ix)..(r.right - ix) && center.y in (r.top + iy)..(r.bottom - iy)
                            }?.key
                            if (over == null || over != lastSwap) lastSwap = null
                            if (over == null || over == lastSwap) return@detectDragGesturesAfterLongPress
                            if (change.uptimeMillis - lastSwapAt < 120L) return@detectDragGesturesAfterLongPress
                            val next = working.toMutableList().apply { add(indexOf(over), removeAt(indexOf(id))) }
                            working = next
                            lastSwap = over
                            lastSwapAt = change.uptimeMillis
                            onReorder(next)
                            haptics.tick()
                        },
                        onDragEnd = {
                            if (dragging != null) { onReorderDone(); haptics.confirm() }
                            dragging = null
                        },
                        onDragCancel = {
                            dragging = null
                        },
                    )
                },
        ) {
            cells.forEach { (id, cell) ->
                key(id) {
                    val rect = rectOf(cell)
                    val isDragging = dragging == id
                    val isLifted = lifted == id
                    PlacedTile(
                        rect = rect,
                        isDragging = isDragging,
                        isLifted = isLifted || resizing == id,
                        dragPos = { dragOrigin + dragDelta.round() },
                        onSettled = { if (lifted == id && dragging != id) lifted = null },
                    ) {
                        if (id == AddKey) {
                            addTile(Modifier.fillMaxSize())
                            return@PlacedTile
                        }
                        val layout = when {
                            cell.h >= 2 -> TileLayout.Stacked
                            cell.w == 1 -> TileLayout.Compact
                            else -> TileLayout.Row
                        }
                        tile(id, layout, Modifier.fillMaxSize())

                        val showHandles = editing && !isLifted
                        val handleAlpha by animateFloatAsState(
                            if (showHandles) 1f else 0f,
                            ExpressiveSprings.fastEffects(),
                            label = "handleAlpha",
                        )
                        val frameSize = { if (resizing == id) resizeFrame else IntSize(rect.width, rect.height) }
                        if (handleAlpha > 0.01f) EditFrame(frameSize, { handleAlpha }, Modifier.matchParentSize())
                        AnimatedVisibility(
                            visible = showHandles && resizing != id,
                            enter = scaleIn(ExpressiveSprings.defaultSpatial()) + fadeIn(ExpressiveSprings.fastEffects()),
                            exit = scaleOut(ExpressiveSprings.fastSpatial()) + fadeOut(ExpressiveSprings.fastEffects()),
                            modifier = Modifier.align(Alignment.TopEnd).padding(6.dp),
                        ) {
                            FilledIconButton(
                                onClick = { haptics.toggle(false); onRemove(id) },
                                modifier = Modifier.size(30.dp),
                                colors = IconButtonDefaults.filledIconButtonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError),
                            ) { Icon(Icons.Rounded.Remove, removeLabel(id), Modifier.size(18.dp)) }
                        }
                        if (showHandles) {
                            for (axis in HandleAxis.entries) {
                                ResizeHandle(
                                    axis = axis,
                                    frameSize = frameSize,
                                    alpha = { handleAlpha },
                                    onStart = {
                                        resizing = id
                                        resizeSpan = spanOf(id)
                                        resizeStart = IntSize(rect.width, rect.height)
                                        resizeFrame = resizeStart
                                    },
                                    onDrag = { delta ->
                                        val start = resizeStart
                                        val maxH = TileSpan.MaxHeight * (rowPx + gapPx) - gapPx
                                        val w = if (axis.x) (start.width + delta.x).roundToInt().coerceIn(cellPx.roundToInt(), widthPx) else start.width
                                        val h = if (axis.y) (start.height + delta.y).roundToInt().coerceIn(rowPx, maxH) else start.height
                                        resizeFrame = IntSize(w, h)
                                        val exactW = (w + gapPx) / (cellPx + gapPx)
                                        val exactH = (h + gapPx).toFloat() / (rowPx + gapPx)
                                        val span = TileSpan(
                                            snapWithHysteresis(exactW, resizeSpan.w, 1, columns),
                                            snapWithHysteresis(exactH, resizeSpan.h, 1, TileSpan.MaxHeight),
                                        )
                                        if (span != resizeSpan) { resizeSpan = span; haptics.notch() }
                                    },
                                    onEnd = {
                                        if (resizing == id) {
                                            optimisticSpans[id] = resizeSpan
                                            onResize(id, resizeSpan)
                                        }
                                        resizing = null
                                        haptics.confirm()
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Snaps [exact] to an integer cell count with deadband hysteresis so boundaries don't flicker. */
private fun snapWithHysteresis(exact: Float, current: Int, min: Int, max: Int): Int {
    val next = when {
        exact >= current + 0.58f -> exact.roundToInt()
        exact <= current - 0.58f -> exact.roundToInt()
        else -> current
    }
    return next.coerceIn(min, max)
}

/**
 * One tile at its packed [rect], springing there (and to its size) whenever the packing moves
 * it. While [isDragging], it tracks [dragPos] directly without chasing layout reorders; on drop
 * it glides smoothly from where the finger let go into its final slot. Position and size are read
 * in placement and layout only, so springs cost no recomposition.
 */
@Composable
private fun PlacedTile(
    rect: IntRect,
    isDragging: Boolean,
    isLifted: Boolean,
    dragPos: () -> IntOffset,
    onSettled: () -> Unit,
    content: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit,
) {
    val pos = remember { Animatable(rect.topLeft, IntOffset.VectorConverter) }
    val size = remember { Animatable(rect.size, IntSize.VectorConverter) }
    var wasDragging by remember { mutableStateOf(false) }
    val currentOnSettled by rememberUpdatedState(onSettled)
    LaunchedEffect(rect.topLeft, isDragging) {
        if (isDragging) {
            wasDragging = true
        } else {
            if (wasDragging) {
                pos.snapTo(dragPos())
                wasDragging = false
            }
            pos.animateTo(rect.topLeft, ExpressiveSprings.defaultSpatial(IntOffset.VisibilityThreshold))
            currentOnSettled()
        }
    }
    LaunchedEffect(rect.size) { size.animateTo(rect.size, ExpressiveSprings.defaultSpatial(IntSize.VisibilityThreshold)) }
    val lift by animateFloatAsState(if (isDragging) 1.05f else 1f, ExpressiveSprings.fastSpatial(), label = "lift")
    Box(
        Modifier
            .zIndex(if (isLifted) 2f else 0f)
            .offset { if (isDragging || wasDragging) dragPos() else pos.value }
            .layout { measurable, _ ->
                val s = size.value
                val w = s.width.coerceAtLeast(0); val h = s.height.coerceAtLeast(0)
                val placeable = measurable.measure(Constraints.fixed(w, h))
                layout(w, h) { placeable.place(0, 0) }
            }
            .graphicsLayer {
                scaleX = lift; scaleY = lift
                if (isDragging) shadowElevation = 16f
            },
        content = content,
    )
}

/** A thin frame around a tile in edit mode, the size [frameSize] says (the finger's, mid-resize). */
@Composable
private fun EditFrame(frameSize: () -> IntSize, alpha: () -> Float, modifier: Modifier) {
    val color = MaterialTheme.colorScheme.primary
    Box(
        modifier.drawBehind {
            val a = alpha() * 0.55f
            if (a < 0.01f) return@drawBehind
            val out = FrameOutset.toPx()
            val s = frameSize()
            drawRoundRect(
                color.copy(alpha = a),
                topLeft = Offset(-out, -out),
                size = Size(s.width + out * 2, s.height + out * 2),
                cornerRadius = CornerRadius(28.dp.toPx()),
                style = Stroke(1.5.dp.toPx()),
            )
        },
    )
}

private enum class HandleAxis(val x: Boolean, val y: Boolean) { Right(true, false), Bottom(false, true), Corner(true, true) }

/**
 * A grip on the edit frame: a short bar on the right edge (width), on the bottom edge (height),
 * a dot at the corner (both). Its touch target is larger than it looks. Drag deltas are measured
 * in root coordinates so the moving handle offset and any grid reflow never feed back into the
 * gesture.
 */
@Composable
private fun ResizeHandle(
    axis: HandleAxis,
    frameSize: () -> IntSize,
    alpha: () -> Float,
    onStart: () -> Unit,
    onDrag: (Offset) -> Unit,
    onEnd: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val touch = 40.dp
    var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val start by rememberUpdatedState(onStart)
    val drag by rememberUpdatedState(onDrag)
    val end by rememberUpdatedState(onEnd)
    Box(
        Modifier
            .offset {
                val s = frameSize()
                val out = FrameOutset.roundToPx()
                val half = touch.roundToPx() / 2
                val x = if (axis.x) s.width + out - half else s.width / 2 - half
                val y = if (axis.y) s.height + out - half else s.height / 2 - half
                IntOffset(x, y)
            }
            .size(touch)
            .zIndex(3f)
            .onGloballyPositioned { coords = it }
            .pointerInput(axis) {
                var startRoot = Offset.Zero
                detectDragGestures(
                    onDragStart = { down ->
                        startRoot = coords?.takeIf { it.isAttached }?.localToRoot(down) ?: Offset.Zero
                        start()
                    },
                    onDrag = { change, _ ->
                        change.consume()
                        val c = coords?.takeIf { it.isAttached } ?: return@detectDragGestures
                        drag(c.localToRoot(change.position) - startRoot)
                    },
                    onDragEnd = { end() },
                    onDragCancel = { end() },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        val (w, h) = when (axis) {
            HandleAxis.Right -> 6.dp to 26.dp
            HandleAxis.Bottom -> 26.dp to 6.dp
            HandleAxis.Corner -> 14.dp to 14.dp
        }
        Box(
            Modifier
                .graphicsLayer { this.alpha = alpha() }
                .size(w, h)
                .border(2.dp, scheme.surface, CircleShape)
                .background(scheme.primary, CircleShape),
        )
    }
}
