package xyz.draumaz.hearth.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DoorFront
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import xyz.draumaz.hearth.ha.EntityState

internal val ImageVector.isDoor get() = this == Icons.Rounded.DoorFront

// A closing cover stays active until it reaches the bottom. Start swinging shut immediately.
internal val EntityState.doorOpen get() = state != "closing" && isActive

@Composable
internal fun DoorIcon(open: Boolean, tint: Color, modifier: Modifier) {
    val angle by animateFloatAsState(
        if (open) 70f else 0f, ExpressiveSprings.slowSpatial(), label = "doorAngle",
    )
    // Match Rounded.DoorFront's 24-unit viewport. Only the panel and its knob turn.
    Box(
        modifier
            .drawBehind {
                val u = size.minDimension / 24f
                drawLine(tint, Offset(4 * u, 20 * u), Offset(20 * u, 20 * u), 2 * u, StrokeCap.Round)
                // Let the frame recede as the panel swings away from it.
                drawRoundRect(
                    tint.copy(alpha = tint.alpha * (1f - angle.coerceAtLeast(0f) / 160f)),
                    Offset(6 * u, 4 * u), Size(12 * u, 16 * u),
                    CornerRadius(u), style = Stroke(2 * u),
                )
            }
            .graphicsLayer {
                transformOrigin = TransformOrigin(5f / 24f, 0.5f)
                rotationY = angle.coerceAtLeast(0f)
                // Android projects at 72 pixels per camera unit. Scale with the glyph.
                cameraDistance = size.width * 1.8f / 72f
            }
            .drawWithCache {
                val u = size.minDimension / 24f
                val panel = Path().apply {
                    fillType = PathFillType.EvenOdd
                    addRoundRect(RoundRect(Rect(5 * u, 3 * u, 19 * u, 21 * u), CornerRadius(2 * u)))
                    addOval(Rect(Offset(14 * u, 12 * u), u))
                }
                onDrawBehind { drawPath(panel, tint) }
            },
    )
}
