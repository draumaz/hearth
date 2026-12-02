package xyz.draumaz.hearth.ui.home

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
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
fun HomeBackdrop(gridState: LazyGridState, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.surface.luminance() < 0.5f
    val dotColor = scheme.onSurface.copy(alpha = if (dark) 0.09f else 0.075f)

    // How far Home has scrolled, read only in draw. Past the first item the exact offset isn't
    // known; a large stand-in carries the cloud's bright part away up the screen.
    fun drift(): Float =
        if (gridState.firstVisibleItemIndex == 0) gridState.firstVisibleItemScrollOffset.toFloat() else 4000f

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
