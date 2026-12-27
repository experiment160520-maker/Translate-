package app.kotobalens.book

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import app.kotobalens.core.Box

/** Draws English over the original text on a page. */
object PageRenderer {
    fun decode(bytes: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 2600) sample *= 2
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inMutable = true
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    }

    fun draw(page: Bitmap, translations: List<Pair<Box, String>>) {
        val canvas = Canvas(page)
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.GRAY
            style = Paint.Style.STROKE
            strokeWidth = maxOf(1f, page.width / 700f)
        }
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }
        val pad = maxOf(4, page.width / 160)
        val drawn = ArrayList<RectF>()
        for ((box, english) in translations) {
            val width = maxOf(box.width + pad * 2, page.width * 18 / 100).coerceAtMost(page.width)
            val inner = maxOf(1, width - pad * 2)
            val smallest = page.width / 60f
            paint.textSize = page.width / 30f
            var layout: StaticLayout
            while (true) {
                layout = StaticLayout.Builder.obtain(english, 0, english.length, paint, inner)
                    .setAlignment(Layout.Alignment.ALIGN_CENTER)
                    .build()
                val wordFits = english.split(' ', '\n').all { paint.measureText(it) <= inner }
                if ((layout.height <= box.height && wordFits) || paint.textSize <= smallest) break
                paint.textSize -= 1f
            }
            val height = maxOf(box.height, layout.height) + pad * 2
            val left = ((box.left + box.right - width) / 2f).coerceIn(0f, maxOf(0f, (page.width - width).toFloat()))
            val top = ((box.top + box.bottom - height) / 2f).coerceIn(0f, maxOf(0f, (page.height - height).toFloat()))
            val area = RectF(left, top, left + width, top + height)
            // Slide below a box already there, so that no English is hidden.
            for (other in drawn.sortedBy { it.top }) {
                if (RectF.intersects(area, other) && other.bottom + height <= page.height) area.offsetTo(left, other.bottom)
            }
            drawn.add(area)
            canvas.drawRoundRect(area, pad.toFloat(), pad.toFloat(), fill)
            canvas.drawRoundRect(area, pad.toFloat(), pad.toFloat(), edge)
            canvas.save()
            canvas.translate(area.left + pad, area.top + (area.height() - layout.height) / 2f)
            layout.draw(canvas)
            canvas.restore()
        }
    }
}
