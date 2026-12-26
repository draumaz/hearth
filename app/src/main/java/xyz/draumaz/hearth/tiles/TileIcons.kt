package xyz.draumaz.hearth.tiles

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.Icon
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.graphics.vector.toPath
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withSave
import xyz.draumaz.hearth.ha.EntityState
import xyz.draumaz.hearth.ui.components.icon
import kotlin.math.roundToInt

/**
 * SystemUI tints the supplied mask. Use drawable resources for stateful icons and
 * cache the remaining Compose vectors as white bitmaps, as they never move.
 */
internal object TileIcons {
    private val cache = HashMap<String, Icon>()

    fun of(context: Context, entity: EntityState, glyph: String?, animate: Boolean = false): Icon {
        val motion = TileMotion.of(entity, glyph)
        if (motion != null) {
            return Icon.createWithResource(context, motion.drawable(entity.isActive, animate))
        }
        return bitmapIcon(context, entity.icon(glyph))
    }

    private fun bitmapIcon(context: Context, vector: ImageVector): Icon = synchronized(cache) {
        cache.getOrPut(vector.name) {
            val size = (24 * context.resources.displayMetrics.density).roundToInt()
            Icon.createWithBitmap(render(vector, size))
        }
    }

    private fun render(vector: ImageVector, size: Int): Bitmap {
        val bitmap = createBitmap(size, size)
        val canvas = Canvas(bitmap)
        canvas.scale(size / vector.viewportWidth, size / vector.viewportHeight)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE }
        draw(canvas, vector.root, paint)
        return bitmap
    }

    private fun draw(canvas: Canvas, group: VectorGroup, paint: Paint): Unit = canvas.withSave {
        translate(group.translationX + group.pivotX, group.translationY + group.pivotY)
        rotate(group.rotation)
        scale(group.scaleX, group.scaleY)
        translate(-group.pivotX, -group.pivotY)
        for (node in group) {
            when (node) {
                is VectorGroup -> draw(canvas, node, paint)
                is VectorPath -> if (node.fill != null) {
                    val path = node.pathData.toPath().asAndroidPath()
                    path.fillType = if (node.pathFillType == PathFillType.EvenOdd) android.graphics.Path.FillType.EVEN_ODD else android.graphics.Path.FillType.WINDING
                    paint.alpha = (node.fillAlpha * 255).roundToInt()
                    canvas.drawPath(path, paint)
                }
            }
        }
    }
}
