package xyz.draumaz.hearth.ui.components

import android.annotation.SuppressLint
import android.graphics.RecordingCanvas
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.Shader
import android.os.Build
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.draw
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/**
 * Whether this device has Android 17 QPR2's backdrop render effects; anything older (back to
 * minSdk 30) gets plain tonal fills. SDK_INT_FULL itself only exists from 36, hence the guard.
 *
 * Ported from Sustenance (Lexeme and Nickel before it), so the apps' glass reads the same.
 */
val GlassSupported: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA &&
    Build.VERSION.SDK_INT_FULL >= Build.VERSION_CODES_FULL.CINNAMON_BUN_2

/**
 * Frosted glass: fills [shape] with [tint] and blurs whatever was already drawn behind it by
 * [blur], through QPR2's `RenderNode.setBackdropRenderEffect`.
 *
 * The tint stays a Material colour role at partial alpha rather than a neutral white wash,
 * so a glass surface still reads as the container it replaces (the navigation bar is still
 * the toolbar's container colour) and keeps the same on-colour contrast. Glass is a treatment
 * of a tonal surface, not a new surface.
 *
 * The content is recorded into a platform [RenderNode] of its own because Compose's
 * graphicsLayer has no backdrop slot: its renderEffect only filters the layer's own pixels.
 * The node is drawn back into Compose's recording canvas, so it composites in place and
 * moves with any graphicsLayer above it. Without hardware acceleration (or before QPR2)
 * this falls back to [fallback], an opaque-enough tint that text behind can't muddle it.
 *
 * [blur] is read at draw time, so animating it re-records only this node, never recomposes.
 */
fun Modifier.glass(
    shape: Shape,
    tint: Color,
    fallback: Color = tint,
    blur: () -> Dp = DefaultBlur,
): Modifier = this then GlassElement(shape, tint, fallback, blur)

/** Shared, so the element compares equal across recompositions and doesn't redraw for nothing. */
private val DefaultBlur: () -> Dp = { GlassDefaults.Blur }

object GlassDefaults {
    /** Strong enough that list text behind turns to colour, not readable ghosts. */
    val Blur = 24.dp

    /**
     * How much of a card's usual container colour its glass keeps: the navigation pill's wash,
     * so the cards and the bar read as one material.
     */
    const val CardTint = 0.5f
}

/**
 * [glass] on QPR2, nothing elsewhere: for a card whose own container turns transparent under
 * glass (see [glassOr]) and keeps its solid colour on older devices.
 */
fun Modifier.glassIfSupported(shape: Shape, tint: Color): Modifier =
    if (GlassSupported) glass(shape, tint) else this

/** The container colour for a card wearing [glassIfSupported]: clear under glass, [solid] without. */
fun glassOr(solid: Color): Color = if (GlassSupported) Color.Transparent else solid

/**
 * The navigation pill's container, which glass surfaces tint with so they read as one material:
 * a step up from the surface in the dark, where the plain container would vanish into it.
 */
@Composable
fun glassContainer(): Color {
    val cs = MaterialTheme.colorScheme
    return if (cs.surface.luminance() < 0.5f) cs.surfaceContainerHigh else cs.surfaceContainer
}

/**
 * Where a glass bottom sheet's top edge is on screen, so the app can frost just the part of
 * itself under the sheet ([SheetBackdropPane]). A sheet lives in a window of its own, where
 * [glass]'s backdrop pass has nothing of the app's to blur, and the system's blur-behind
 * frosts the whole screen. So the sheet stays a see-through tint and the app draws the frosted
 * pane beneath it, following it as it slides. Null where no pane is drawn: sheets there stay solid.
 */
class SheetBackdrop {
    /** The sheet's left, top and right on screen (its bottom is the screen's); null while none is up. */
    internal val edge = mutableStateOf<Rect?>(null)

    internal fun onHandle(y: Float) { top = y; publish() }
    internal fun onContent(x: Float, width: Int) { left = x; right = x + width; publish() }

    /** The sheet has gone. */
    fun clear() {
        top = Float.NaN
        edge.value = null
    }

    private var top = Float.NaN
    private var left = Float.NaN
    private var right = Float.NaN

    private fun publish() {
        if (!top.isNaN() && !left.isNaN()) edge.value = Rect(left, top, right, Float.POSITIVE_INFINITY)
    }
}

val LocalSheetBackdrop = staticCompositionLocalOf<SheetBackdrop?> { null }

/** On a glass sheet's drag handle: its top is the sheet's. Nothing when [backdrop] is null. */
fun Modifier.sheetHandleFor(backdrop: SheetBackdrop?): Modifier =
    if (backdrop == null) this else onGloballyPositioned { backdrop.onHandle(it.positionOnScreen().y) }

/** On a full-width box around a glass sheet's content: it gives the sheet's sides. */
fun Modifier.sheetContentFor(backdrop: SheetBackdrop?): Modifier =
    if (backdrop == null) this else onGloballyPositioned { backdrop.onContent(it.positionOnScreen().x, it.size.width) }

/**
 * Where the bottom of Home's camera card sits in the window (px) with Home scrolled to the
 * top, recorded by Home. Every sheet rises to just under it, so a sheet over Home leaves the
 * camera in view, and the sheets everywhere else stop at the same line. Null until measured.
 */
val LocalSheetAnchor = staticCompositionLocalOf<MutableState<Float?>?> { null }

/**
 * A [ModalBottomSheet] in the nav pill's glass where [LocalSheetBackdrop] gives it a pane to
 * frost (see [SheetBackdrop]), and Material's solid sheet elsewhere. By default every sheet is
 * the same height, its top [SheetGap] under the camera card ([LocalSheetAnchor]), fully open
 * from the start, so moving from one to the next never jumps: [content] gets a box that tall to
 * fill (it's also how the pane learns the sheet's sides), and scrolls or centres within it.
 *
 * When [growToFit] is true, the anchor height is only a minimum: if [content] needs more vertical
 * room than what's left under the camera card (e.g. a wide-aspect screen like a single-panel Duo
 * where the camera card is tall, or a light with colour controls), the sheet grows up to the
 * window's available height so the entire modal stays visible without clipping.
 */
@Composable
fun GlassBottomSheet(
    onDismissRequest: () -> Unit,
    sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    growToFit: Boolean = false,
    content: @Composable () -> Unit,
) {
    val backdrop = LocalSheetBackdrop.current?.takeIf { GlassSupported }
    if (backdrop != null) DisposableEffect(backdrop) { onDispose { backdrop.clear() } }
    // Measured here, in the app's window, which the anchor was measured in too.
    val density = LocalDensity.current
    val windowHeight = LocalWindowInfo.current.containerSize.height.toFloat()
    val anchor = LocalSheetAnchor.current?.value ?: (windowHeight * FallbackAnchor)
    val statusBar = WindowInsets.statusBars.getTop(density)
    val navBar = WindowInsets.navigationBars.getBottom(density)
    val maxContentHeight = with(density) {
        (windowHeight - statusBar - SheetGap.toPx() - SheetHandle.toPx() - navBar).coerceAtLeast(0f).toDp()
    }
    val anchorHeight = with(density) {
        (windowHeight - anchor - SheetGap.toPx() - SheetHandle.toPx() - navBar).coerceAtLeast(0f).toDp()
    }
    val sizeModifier = if (growToFit) {
        Modifier.heightIn(min = anchorHeight.coerceAtMost(maxContentHeight), max = maxContentHeight)
    } else {
        Modifier.height(anchorHeight.coerceIn(MinListSheetHeight.coerceAtMost(maxContentHeight), maxContentHeight))
    }
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        containerColor = if (backdrop != null) glassContainer().copy(alpha = GlassDefaults.CardTint) else BottomSheetDefaults.ContainerColor,
        dragHandle = { Box(Modifier.sheetHandleFor(backdrop)) { BottomSheetDefaults.DragHandle() } },
    ) {
        Box(Modifier.fillMaxWidth().then(sizeModifier).sheetContentFor(backdrop)) { content() }
    }
}

/** Between the camera card's bottom (or status bar) and a sheet's top. */
private val SheetGap = 16.dp

/** Material's drag handle with its padding, above the content box. */
private val SheetHandle = 48.dp

/** Floor for fixed-height list sheets so they stay usable on short/landscape windows. */
private val MinListSheetHeight = 280.dp

/** Where the camera card ends on a phone, as a share of the window, until Home has measured it. */
private const val FallbackAnchor = 0.42f

/**
 * The frosted pane under a glass sheet: the nav pill's blur over whatever the app drew before it,
 * shaped like the sheet and placed where [backdrop] says it is. Draw it last, over everything the
 * sheet can cover. Position and size are read in layout only, so following a slide or a drag
 * never recomposes.
 */
@Composable
fun SheetBackdropPane(backdrop: SheetBackdrop, shape: Shape) {
    val origin = remember { floatArrayOf(0f, 0f) }
    Box(Modifier.fillMaxSize().onGloballyPositioned { val p = it.positionOnScreen(); origin[0] = p.x; origin[1] = p.y }) {
        Box(
            Modifier
                .layout { measurable, constraints ->
                    val e = backdrop.edge.value
                    if (e == null) return@layout layout(0, 0) {}
                    val x = (e.left - origin[0]).roundToInt()
                    val y = (e.top - origin[1]).roundToInt()
                    val w = (e.right - e.left).roundToInt().coerceAtLeast(0)
                    val h = (constraints.maxHeight - y).coerceAtLeast(0)
                    val placeable = measurable.measure(Constraints.fixed(w, h))
                    layout(w, h) { placeable.place(x, y) }
                }
                // The sheet itself carries the tint; this is only the blur under it.
                .glass(shape, tint = Color.Transparent),
        )
    }
}

private data class GlassElement(
    val shape: Shape,
    val tint: Color,
    val fallback: Color,
    val blur: () -> Dp,
) : ModifierNodeElement<GlassNode>() {
    override fun create() = GlassNode(shape, tint, fallback, blur)
    override fun update(node: GlassNode) {
        node.shape = shape
        node.tint = tint
        node.fallback = fallback
        node.blur = blur
        node.invalidateDraw()
    }
    override fun InspectorInfo.inspectableProperties() {
        name = "glass"
        properties["shape"] = shape
        properties["tint"] = tint
    }
}

private class GlassNode(
    var shape: Shape,
    var tint: Color,
    var fallback: Color,
    var blur: () -> Dp,
) : Modifier.Node(), DrawModifierNode {
    private var renderNode: RenderNode? = null
    private var lastBlurPx = -1f
    /** The last outline built, with what it was built for (plain fields avoid per-frame allocations). */
    private var cachedSize = Size.Unspecified
    private var cachedDirection: LayoutDirection? = null
    private var cachedShape: Shape? = null
    private var cachedOutline: Outline? = null
    /** The outline the render node already clips to, so it isn't rebuilt every frame. */
    private var appliedOutline: Outline? = null

    override fun onDetach() {
        renderNode?.discardDisplayList()
        renderNode = null
        lastBlurPx = -1f
        cachedSize = Size.Unspecified
        cachedDirection = null
        cachedShape = null
        cachedOutline = null
        appliedOutline = null
    }

    // setBackdropRenderEffect is 37.2; every path to it is behind GlassSupported.
    @SuppressLint("NewApi")
    override fun ContentDrawScope.draw() {
        val shapeOutline = if (cachedOutline != null && cachedSize == size && cachedDirection == layoutDirection && cachedShape == shape) {
            cachedOutline!!
        } else {
            shape.createOutline(size, layoutDirection, this).also {
                cachedSize = size
                cachedDirection = layoutDirection
                cachedShape = shape
                cachedOutline = it
            }
        }

        val target = drawContext.canvas.nativeCanvas
        if (!GlassSupported || target !is RecordingCanvas || size.isEmpty()) {
            drawOutline(shapeOutline, fallback)
            drawContent()
            return
        }

        val w = size.width.roundToInt()
        val h = size.height.roundToInt()
        val rn = renderNode ?: RenderNode("glass").also { renderNode = it }
        rn.setPosition(0, 0, w, h)
        if (shapeOutline !== appliedOutline) {
            applyOutline(rn, shapeOutline)
            appliedOutline = shapeOutline
        }

        // A zero radius would still pay for the backdrop pass; drop the effect instead.
        val blurPx = blur().toPx().coerceAtLeast(0f)
        if (blurPx != lastBlurPx) {
            rn.setBackdropRenderEffect(
                if (blurPx < 0.5f) null
                else RenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.CLAMP)
            )
            lastBlurPx = blurPx
        }

        val content = this
        val recording = rn.beginRecording(w, h)
        try {
            draw(this, layoutDirection, androidx.compose.ui.graphics.Canvas(recording), size) {
                drawOutline(shapeOutline, tint)
                content.drawContent()
            }
        } finally {
            rn.endRecording()
        }
        target.drawRenderNode(rn)
    }

    /**
     * Clips the node, and with it the backdrop pass, to the shape: otherwise a scalloped or
     * rounded surface would frost a rectangle of the list around itself.
     */
    @SuppressLint("NewApi") // Only reached on QPR2 (see draw); setPath is API 30.
    private fun applyOutline(rn: RenderNode, outline: Outline) {
        val platform = android.graphics.Outline()
        when (outline) {
            is Outline.Rectangle -> platform.setRect(
                outline.rect.left.roundToInt(), outline.rect.top.roundToInt(),
                outline.rect.right.roundToInt(), outline.rect.bottom.roundToInt(),
            )
            is Outline.Rounded -> {
                val r = outline.roundRect
                if (r.topLeftCornerRadius == r.topRightCornerRadius &&
                    r.topLeftCornerRadius == r.bottomLeftCornerRadius &&
                    r.topLeftCornerRadius == r.bottomRightCornerRadius
                ) {
                    platform.setRoundRect(
                        r.left.roundToInt(), r.top.roundToInt(),
                        r.right.roundToInt(), r.bottom.roundToInt(),
                        r.topLeftCornerRadius.x,
                    )
                } else {
                    platform.setPath(androidx.compose.ui.graphics.Path().apply { addRoundRect(r) }.asAndroidPath())
                }
            }
            is Outline.Generic -> platform.setPath(outline.path.asAndroidPath())
        }
        rn.setOutline(platform)
        rn.clipToOutline = true
    }
}
