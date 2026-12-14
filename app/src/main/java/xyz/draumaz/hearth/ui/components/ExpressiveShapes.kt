package xyz.draumaz.hearth.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.RoundedPolygon
import kotlin.math.abs

/**
 * Curated Material 3 Expressive polygon shapes (after expressive-weather's ShapeBadge kit).
 */
object ExpressiveShapes {
    val cycle: List<RoundedPolygon> by lazy {
        listOf(
            MaterialShapes.Cookie6Sided,
            MaterialShapes.Clover4Leaf,
            MaterialShapes.SoftBurst,
            MaterialShapes.Pill,
            MaterialShapes.Sunny,
            MaterialShapes.Cookie4Sided,
            MaterialShapes.Pentagon,
            MaterialShapes.Flower,
            MaterialShapes.Arch,
            MaterialShapes.Cookie9Sided,
            MaterialShapes.Oval,
            MaterialShapes.Puffy,
        )
    }

    fun at(index: Int): RoundedPolygon = cycle[Math.floorMod(index, cycle.size)]
    fun forKey(key: String): RoundedPolygon = cycle[Math.floorMod(abs(key.hashCode()), cycle.size)]
}

/** Strong tonal container + content pair cycled across grouped rows and cards. */
@Composable
fun expressiveContainerPair(index: Int): Pair<Color, Color> {
    val cs = MaterialTheme.colorScheme
    return when (Math.floorMod(index, 3)) {
        0 -> cs.primaryContainer to cs.onPrimaryContainer
        1 -> cs.secondaryContainer to cs.onSecondaryContainer
        else -> cs.tertiaryContainer to cs.onTertiaryContainer
    }
}

@Composable
fun expressiveContainerPair(key: String): Pair<Color, Color> =
    expressiveContainerPair(abs(key.hashCode()))

/** An icon set inside one of the Material 3 Expressive shapes. */
@Composable
fun ShapeBadge(
    icon: ImageVector,
    shape: RoundedPolygon,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    container: Color = MaterialTheme.colorScheme.secondaryContainer,
    content: Color = MaterialTheme.colorScheme.onSecondaryContainer,
) {
    Box(
        modifier
            .size(size)
            .clip(shape.toShape())
            .background(container),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, Modifier.size(size * 0.52f), tint = content)
    }
}

/** Wraps any composable icon inside an M3 Expressive polygon container. */
@Composable
fun ShapeBadgeBox(
    shape: RoundedPolygon,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    container: Color = MaterialTheme.colorScheme.secondaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onSecondaryContainer,
    content: @Composable () -> Unit,
) {
    Box(
        modifier
            .size(size)
            .clip(shape.toShape())
            .background(container),
        contentAlignment = Alignment.Center,
    ) {
        CompositionLocalProvider(LocalContentColor provides contentColor) {
            content()
        }
    }
}

/** Corner radii for item [index] of [count] in a connected group: big outer corners, tight inner ones. */
fun segmentedShape(index: Int, count: Int, outer: Dp = 24.dp, inner: Dp = 6.dp): RoundedCornerShape =
    RoundedCornerShape(
        topStart = if (index == 0) outer else inner,
        topEnd = if (index == 0) outer else inner,
        bottomStart = if (index == count - 1) outer else inner,
        bottomEnd = if (index == count - 1) outer else inner,
    )
