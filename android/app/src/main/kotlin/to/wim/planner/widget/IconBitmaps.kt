package to.wim.planner.widget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorNode
import androidx.compose.ui.graphics.vector.VectorPath

/**
 * An app icon (an [ImageVector]) as a bitmap for a widget, which can only show drawables and
 * bitmaps: every routine icon is then available without a drawable file of its own. Glance tints
 * it like any image, so it is drawn in one colour.
 */
object IconBitmaps {
    private val cache = HashMap<Pair<ImageVector, Int>, Bitmap>()

    fun of(icon: ImageVector, sizePx: Int): Bitmap = synchronized(cache) {
        cache.getOrPut(icon to sizePx) { draw(icon, sizePx) }
    }

    private fun draw(icon: ImageVector, sizePx: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.BLACK; style = Paint.Style.FILL }
        drawInto(Canvas(bitmap), icon, paint, 0f, 0f, sizePx.toFloat())
        return bitmap
    }

    /** Draws [icon] with [paint] into the square at [left], [top] of [size] px on [canvas]. */
    fun drawInto(canvas: Canvas, icon: ImageVector, paint: Paint, left: Float, top: Float, size: Float) {
        canvas.save()
        canvas.translate(left, top)
        canvas.scale(size / icon.viewportWidth, size / icon.viewportHeight)
        drawGroup(canvas, icon.root, paint)
        canvas.restore()
    }

    private fun drawGroup(canvas: Canvas, group: VectorGroup, paint: Paint) {
        for (node: VectorNode in group) {
            when (node) {
                is VectorGroup -> drawGroup(canvas, node, paint)
                is VectorPath -> {
                    val path = PathParser().addPathNodes(node.pathData).toPath()
                    path.fillType = if (node.pathFillType == PathFillType.EvenOdd) PathFillType.EvenOdd else PathFillType.NonZero
                    canvas.drawPath(path.asAndroidPath(), paint)
                }
            }
        }
    }
}
