package xyz.draumaz.hearth.ui.home

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.drawBehind
import kotlinx.coroutines.delay
import xyz.draumaz.hearth.ha.EntityState
import xyz.draumaz.hearth.ha.string
import java.time.Instant
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp

/**
 * Home's quiet backdrop: a faint dot grid, like the squared paper a floor plan is drawn on,
 * strongest around the camera card and thinning out down the screen, so a short Home with
 * nothing to scroll still has it behind its favourites.
 *
 * Nothing here animates on its own: the grid drifts only as the list scrolls (at a third of its
 * speed, so it reads as further back), so it asks for no frames while Home sits still.
 */
@Composable
fun HomeBackdrop(gridState: LazyGridState, sun: EntityState?, modifier: Modifier = Modifier) {
    // How far Home has scrolled, read only in draw. Past the first item the exact offset isn't
    // known; a large stand-in carries the cloud's bright part away up the screen.
    fun drift(): Float =
        if (gridState.firstVisibleItemIndex == 0) gridState.firstVisibleItemScrollOffset.toFloat() else 4000f

    Box(modifier) {
    BackdropDots(Modifier.matchParentSize()) { drift() }
    SunArc(gridState, sun, Modifier.matchParentSize())
    }
}

/**
 * The backdrop's faint dot grid on its own. [drift] is read only in draw, so a constant asks
 * for no frames; Home passes its scroll offset.
 */
@Composable
private fun BackdropDots(modifier: Modifier = Modifier, drift: () -> Float = { 0f }) {
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.surface.luminance() < 0.5f
    val dotColor = scheme.onSurface.copy(alpha = if (dark) 0.09f else 0.075f)

    Box(
        modifier
            // Offscreen, so the mask below fades the dots alone, not what's behind them.
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithCache {
                val step = 22.dp.toPx()
                val cell = step.toInt().coerceAtLeast(1)
                val tile = ImageBitmap(cell, cell)
                Canvas(tile).drawCircle(
                    Offset(cell / 2f, cell / 2f),
                    1.1.dp.toPx(),
                    Paint().apply { color = dotColor; isAntiAlias = true },
                )
                val dots = ShaderBrush(ImageShader(tile, TileMode.Repeated, TileMode.Repeated))
                // Reaches most of the way down a tall phone, thinning as it goes.
                val radius = maxOf(size.width * 0.9f, size.height * 0.85f)
                onDrawBehind {
                    val shift = drift() * 0.33f
                    // Wrap within one cell, so the translated rect always covers the view.
                    translate(top = -(shift % cell)) {
                        drawRect(dots, size = size.copy(height = size.height + cell))
                    }
                    drawRect(
                        Brush.radialGradient(
                            0f to Color.Black,
                            0.5f to Color.Black.copy(alpha = 0.6f),
                            1f to Color.Transparent,
                            center = Offset(size.width / 2f, size.height * 0.25f - shift),
                            radius = radius,
                        ),
                        blendMode = BlendMode.DstIn,
                    )
                }
            },
    )
}

/**
 * A quiet sky for an emptier Home: in the room left between the last tile and the navigation
 * pill, a dotted arc (the backdrop's own dots, strung along the sun's path, barely brighter)
 * with a faint sun where it is now, sunrise at the left end and sunset at the right. By night
 * it's the night's path, sunset to sunrise, and a moon. No line or words: it's part of the
 * backdrop, not a readout. From Home Assistant's `sun.sun`; without it, nothing.
 *
 * Drawn behind the list, from where the list's last item ends, so it takes no room and fades in
 * only where there's room for it; it fades out as content (or a scroll) fills the space. The
 * time is checked once a minute, the only thing here that ever recomposes.
 */
@Composable
private fun SunArc(gridState: LazyGridState, sun: EntityState?, modifier: Modifier) {
    var now by remember { mutableStateOf(Instant.now()) }
    LaunchedEffect(Unit) {
        while (true) { delay(60_000L - System.currentTimeMillis() % 60_000L); now = Instant.now() }
    }
    val path = remember(sun, now) {
        sun?.let { sunPath(it.state, it.attributes.string("next_rising"), it.attributes.string("next_setting"), now) }
    } ?: return
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.surface.luminance() < 0.5f
    // Just above the grid's own dots, so the arc reads as the backdrop taking a shape.
    val line = scheme.onSurface.copy(alpha = if (dark) 0.11f else 0.09f)
    val sunColor = Color(0xFFFFB25C)
    val moonColor = scheme.onSurface.copy(alpha = 0.3f)

    Box(
        modifier.drawBehind {
            val info = gridState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull() ?: return@drawBehind
            if (last.index != info.totalItemsCount - 1) return@drawBehind
            // The list's coordinates are offsets from its padded start; these are the view's.
            val contentEnd = (last.offset.y + last.size.height - info.viewportStartOffset).toFloat()
            val top = contentEnd + 28.dp.toPx()
            val bottom = size.height - info.afterContentPadding + 4.dp.toPx()
            val room = bottom - top
            val need = 150.dp.toPx()
            val fade = ((room - need) / 80.dp.toPx()).coerceIn(0f, 1f)
            if (fade <= 0f) return@drawBehind

            val horizon = bottom - 6.dp.toPx()
            val halfW = minOf(size.width / 2f - 48.dp.toPx(), 170.dp.toPx())
            val rise = minOf(horizon - top - 12.dp.toPx(), halfW * 0.62f).coerceAtLeast(0f)
            val cx = size.width / 2f
            fun at(t: Float): Offset {
                val a = Math.PI * (1.0 - t)
                return Offset(cx + halfW * kotlin.math.cos(a).toFloat(), horizon - rise * kotlin.math.sin(a).toFloat())
            }

            // The path, in dots like the backdrop's, brighter for the part already travelled.
            val dots = 34
            val dotR = 1.3.dp.toPx()
            for (i in 1 until dots) {
                val t = i / dots.toFloat()
                val travelled = t <= path.progress
                drawCircle(line.copy(alpha = line.alpha * fade * (if (travelled) 1.3f else 0.8f)), dotR, at(t))
            }
            val p = at(path.progress)
            if (path.day) {
                val r = 6.dp.toPx()
                drawCircle(
                    Brush.radialGradient(listOf(sunColor.copy(alpha = 0.14f * fade), sunColor.copy(alpha = 0f)), center = p, radius = r * 4f),
                    radius = r * 4f, center = p,
                )
                drawCircle(sunColor.copy(alpha = 0.4f * fade), r, p)
            } else {
                // A crescent: a disc with a second, offset one cut out of it.
                val r = 5.5.dp.toPx()
                drawContext.canvas.saveLayer(androidx.compose.ui.geometry.Rect(p, r * 2f), androidx.compose.ui.graphics.Paint())
                drawCircle(moonColor.copy(alpha = moonColor.alpha * fade), r, p)
                drawCircle(Color.Black, r * 0.86f, Offset(p.x + r * 0.55f, p.y - r * 0.3f), blendMode = BlendMode.DstOut)
                drawContext.canvas.restore()
            }
        },
    )
}
