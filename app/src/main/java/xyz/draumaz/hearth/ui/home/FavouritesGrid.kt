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
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import androidx.compose.ui.zIndex
import kotlinx.coroutines.launch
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
    onEnterEdit: (() -> Unit)? = null,
    addTile: @Composable (Modifier) -> Unit,
    tile: @Composable (id: String, layout: TileLayout, modifier: Modifier) -> Unit,
) {
    val density = LocalDensity.current
    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()
    val gap = 14.dp
    val rowHeight = if (roomy) 112.dp else 92.dp
    val minColumn = if (roomy) 220.dp else 164.dp

    // A tile being moved (lifted stays set while it settles back into place after the drop).
    var dragging by remember { mutableStateOf<String?>(null) }
    var lifted by remember { mutableStateOf<String?>(null) }
    var dragOffset by remember { mutableStateOf(Offset.Zero) }
    // A tile being resized: its snapped size, and the frame's size under the finger.
    var resizing by remember { mutableStateOf<String?>(null) }
    var resizeSpan by remember { mutableStateOf(TileSpan.Default) }
    var resizeFrame by remember { mutableStateOf(IntSize.Zero) }
    var resizeStart by remember { mutableStateOf(IntSize.Zero) }
    // Read by gestures, which outlive the composition they started in.
    val currentSpans by rememberUpdatedState(spans)

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val widthPx = constraints.maxWidth
        val gapPx = with(density) { gap.roundToPx() }
        val rowPx = with(density) { rowHeight.roundToPx() }
        val baseColumns = ((widthPx + gapPx) / (with(density) { minColumn.roundToPx() } + gapPx)).coerceAtLeast(1)
        val columns = baseColumns * 2
        val cellPx = (widthPx - gapPx * (columns - 1)).toFloat() / columns

        fun spanOf(id: String) = if (id == resizing) resizeSpan else currentSpans[id] ?: TileSpan.Default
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
        val currentOnEnterEdit by rememberUpdatedState(onEnterEdit)

        Box(
            Modifier
                .fillMaxWidth()
                .height(with(density) { height.toDp() })
                .pointerInput(editing, columns) {
                    if (editing) {
                        detectTapGestures(onTap = { pos ->
                            val tap = currentOnTapTile ?: return@detectTapGestures
                            val hit = currentCells.entries.firstOrNull { (id, c) -> id != AddKey && rectOf(c).contains(pos.round()) }
                            if (hit != null) {
                                haptics.tap()
                                tap(hit.key)
                            }
                        })
                    } else {
                        // A long press in any gap between tiles (or an empty cell) enters edit mode;
                        // tiles take their own long presses to open controls.
                        detectTapGestures(onLongPress = { pos ->
                            val enter = currentOnEnterEdit ?: return@detectTapGestures
                            val onTile = currentCells.values.any { rectOf(it).contains(pos.round()) }
                            if (!onTile) {
                                haptics.press()
                                enter()
                            }
                        })
                    }
                }
                .pointerInput(editing, columns) {
                    if (!editing) return@pointerInput
                    var working = emptyList<String>()
                    // The tile last swapped with: not swapped back until the finger leaves it,
                    // or tiles of different sizes would trade places on every move.
                    var lastSwap: String? = null
                    detectDragGesturesAfterLongPress(
                        onDragStart = { pos ->
                            val hit = currentCells.entries.firstOrNull { (id, c) -> id != AddKey && rectOf(c).contains(pos.round()) }
                            if (hit != null) {
                                working = currentOrder
                                dragging = hit.key; lifted = hit.key
                                dragOffset = Offset.Zero
                                lastSwap = null
                                haptics.press()
                            }
                        },
                        onDrag = { change, amount ->
                            val id = dragging ?: return@detectDragGesturesAfterLongPress
                            change.consume()
                            dragOffset += amount
                            val layoutNow = pack(working)
                            val mine = rectOf(layoutNow.getValue(id))
                            val center = mine.center.let { Offset(it.x + dragOffset.x, it.y + dragOffset.y) }
                            val over = layoutNow.entries.firstOrNull { (other, c) ->
                                other != id && other != AddKey && rectOf(c).contains(center.round())
                            }?.key
                            if (over == null || over != lastSwap) lastSwap = null
                            if (over == null || over == lastSwap) return@detectDragGesturesAfterLongPress
                            val next = working.toMutableList().apply { add(indexOf(over), removeAt(indexOf(id))) }
                            val moved = rectOf(pack(next).getValue(id))
                            // The tile now packs somewhere else: keep it under the finger.
                            dragOffset += Offset((mine.left - moved.left).toFloat(), (mine.top - moved.top).toFloat())
                            working = next
                            lastSwap = over
                            onReorder(next)
                            haptics.tick()
                        },
                        onDragEnd = {
                            if (dragging != null) { onReorderDone(); haptics.confirm() }
                            dragging = null
                            settle(scope, dragOffset, { dragOffset = it }) { lifted = null }
                        },
                        onDragCancel = {
                            dragging = null
                            settle(scope, dragOffset, { dragOffset = it }) { lifted = null }
                        },
                    )
                },
        ) {
            cells.forEach { (id, cell) ->
                key(id) {
                    val rect = rectOf(cell)
                    val isLifted = lifted == id
                    PlacedTile(rect, isLifted, { if (isLifted) dragOffset else Offset.Zero }) {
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
                        val frameSize = { if (resizing == id) resizeFrame else IntSize(rect.width, rect.height) }
                        if (showHandles) EditFrame(frameSize, Modifier.matchParentSize())
                        AnimatedVisibility(
                            visible = showHandles && resizing != id,
                            enter = scaleIn(ExpressiveSprings.bouncy()) + fadeIn(),
                            exit = scaleOut(ExpressiveSprings.fastSpatial()) + fadeOut(),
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
                                    onStart = {
                                        resizing = id
                                        resizeSpan = currentSpans[id] ?: TileSpan.Default
                                        resizeStart = IntSize(rect.width, rect.height)
                                        resizeFrame = resizeStart
                                    },
                                    onDrag = { delta ->
                                        val start = resizeStart
                                        val w = if (axis.x) (start.width + delta.x).roundToInt().coerceIn(cellPx.roundToInt(), widthPx) else start.width
                                        val h = if (axis.y) (start.height + delta.y).roundToInt().coerceIn(rowPx, TileSpan.MaxHeight * (rowPx + gapPx)) else start.height
                                        resizeFrame = IntSize(w, h)
                                        val span = TileSpan(
                                            ((w + gapPx) / (cellPx + gapPx)).roundToInt().coerceIn(1, columns),
                                            ((h + gapPx).toFloat() / (rowPx + gapPx)).roundToInt().coerceIn(1, TileSpan.MaxHeight),
                                        )
                                        if (span != resizeSpan) { resizeSpan = span; haptics.notch() }
                                    },
                                    onEnd = {
                                        if (resizing == id) onResize(id, resizeSpan)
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

/** Eases a dropped tile from where the finger let go into its slot, then lands it. */
private fun settle(scope: kotlinx.coroutines.CoroutineScope, from: Offset, set: (Offset) -> Unit, done: () -> Unit) {
    scope.launch {
        val a = Animatable(from, Offset.VectorConverter)
        a.animateTo(Offset.Zero, ExpressiveSprings.bouncy(Offset.VisibilityThreshold)) { set(value) }
        done()
    }
}

/**
 * One tile at its packed [rect], springing there (and to its size) whenever the packing moves
 * it. A lifted tile is pinned to its slot plus the drag, so it stays under the finger. Position
 * and size are read in placement and layout only, so a spring costs no recomposition.
 */
@Composable
private fun PlacedTile(
    rect: IntRect,
    lifted: Boolean,
    drag: () -> Offset,
    content: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit,
) {
    val pos = remember { Animatable(rect.topLeft, IntOffset.VectorConverter) }
    val size = remember { Animatable(rect.size, IntSize.VectorConverter) }
    LaunchedEffect(rect.topLeft, lifted) {
        if (lifted) pos.snapTo(rect.topLeft)
        else pos.animateTo(rect.topLeft, ExpressiveSprings.bouncy(IntOffset.VisibilityThreshold))
    }
    LaunchedEffect(rect.size) { size.animateTo(rect.size, ExpressiveSprings.bouncy(IntSize.VisibilityThreshold)) }
    val lift by animateFloatAsState(if (lifted) 1.07f else 1f, ExpressiveSprings.fastSpatial(), label = "lift")
    Box(
        Modifier
            .zIndex(if (lifted) 2f else 0f)
            .offset { pos.value + drag().round() }
            .layout { measurable, _ ->
                val s = size.value
                val w = s.width.coerceAtLeast(0); val h = s.height.coerceAtLeast(0)
                val placeable = measurable.measure(Constraints.fixed(w, h))
                layout(w, h) { placeable.place(0, 0) }
            }
            .graphicsLayer {
                scaleX = lift; scaleY = lift
                if (lifted) shadowElevation = 16f
            },
        content = content,
    )
}

/** A thin frame around a tile in edit mode, the size [frameSize] says (the finger's, mid-resize). */
@Composable
private fun EditFrame(frameSize: () -> IntSize, modifier: Modifier) {
    val color = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
    Box(
        modifier.drawBehind {
            val out = FrameOutset.toPx()
            val s = frameSize()
            drawRoundRect(
                color,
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
 * a dot at the corner (both). Its touch target is larger than it looks.
 */
@Composable
private fun ResizeHandle(axis: HandleAxis, frameSize: () -> IntSize, onStart: () -> Unit, onDrag: (Offset) -> Unit, onEnd: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val touch = 40.dp
    var total by remember { mutableStateOf(Offset.Zero) }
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
            .pointerInput(axis) {
                detectDragGestures(
                    onDragStart = { total = Offset.Zero; start() },
                    onDrag = { change, amount -> change.consume(); total += amount; drag(total) },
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
                .size(w, h)
                .border(2.dp, scheme.surface, CircleShape)
                .background(scheme.primary, CircleShape),
        )
    }
}
