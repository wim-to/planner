package to.wim.planner.widget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import to.wim.planner.data.model.TickMarks
import to.wim.planner.data.model.TickState
import to.wim.planner.ui.components.readableOn

/**
 * The app's tick circle (ui/components/TickCircle.kt) as a bitmap for a widget, which can only show
 * drawables and bitmaps: a ring in [color] (2/26 of its size, as the phone's 2dp on 26dp), a pie at
 * 35% for [TickState.progress], filled with a check when done (a cross when skipped), and [inner] (a routine's icon) in the
 * ring while it isn't done. Drawn in its own colours, so the widget must not tint it.
 */
object TickBitmaps {
    private data class Key(val color: Int, val step: Int, val done: Boolean, val skipped: Boolean, val inner: ImageVector?, val sizePx: Int)

    private val cache = object : LinkedHashMap<Key, Bitmap>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Key, Bitmap>?) = size > 256
    }

    fun of(color: Color, tick: TickState, sizePx: Int, inner: ImageVector? = null): Bitmap {
        val key = Key(color.toArgb(), TickMarks.step(tick.progress), tick.done, tick.skipped, inner, sizePx.coerceAtLeast(1))
        return synchronized(cache) { cache.getOrPut(key) { draw(color, key) } }
    }

    private fun draw(color: Color, k: Key): Bitmap {
        val size = k.sizePx.toFloat()
        val bitmap = Bitmap.createBitmap(k.sizePx, k.sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val argb = color.toArgb()
        val stroke = size * 2f / 26f
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = argb; style = Paint.Style.FILL }
        if (k.done) {
            canvas.drawCircle(size / 2f, size / 2f, size / 2f, fill)
            val check = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = readableOn(color).toArgb()
                style = Paint.Style.FILL
            }
            // The phone's 18dp check in a 26dp circle.
            val c = size * 18f / 26f
            IconBitmaps.drawInto(canvas, if (k.skipped) Icons.Rounded.Close else Icons.Rounded.Check, check, (size - c) / 2f, (size - c) / 2f, c)
            return bitmap
        }
        if (k.step > 0) {
            val pie = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color.copy(alpha = 0.35f).toArgb(); style = Paint.Style.FILL }
            canvas.drawArc(RectF(0f, 0f, size, size), -90f, 360f * k.step / 10f, true, pie)
        }
        val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = argb; style = Paint.Style.STROKE; strokeWidth = stroke }
        canvas.drawCircle(size / 2f, size / 2f, size / 2f - stroke / 2f, ring)
        if (k.inner != null) {
            // The phone's 14dp icon in a 26dp ring.
            val i = size * 14f / 26f
            IconBitmaps.drawInto(canvas, k.inner, fill, (size - i) / 2f, (size - i) / 2f, i)
        }
        return bitmap
    }
}
