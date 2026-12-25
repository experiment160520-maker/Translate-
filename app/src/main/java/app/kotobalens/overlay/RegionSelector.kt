package app.kotobalens.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import app.kotobalens.core.Box
import kotlin.math.abs

/** A full-screen layer with a rectangle that can be moved and resized. */
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
class RegionSelector(
    context: Context,
    initial: Box?,
    private val onDone: (Box?) -> Unit,
    private val onCancel: () -> Unit,
) : FrameLayout(context) {
    private var box: Box? = initial
    private val area = Area(context)

    init {
        addView(area, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        val bar = LinearLayout(context).apply {
            background = context.rounded(Palette.surface, 16, Palette.line)
            setPadding(context.dp(8), context.dp(4), context.dp(8), context.dp(4))
            addView(context.button("Use this area") { onDone(area.selection()) })
            addView(context.button("Whole screen") { onDone(null) })
            addView(context.button("Cancel") { onCancel() })
        }
        addView(
            bar,
            LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.CENTER_HORIZONTAL)
                .apply { topMargin = context.dp(48) },
        )
    }

    private inner class Area(context: Context) : View(context) {
        private val shade = Paint().apply { color = Color.argb(150, 0, 0, 0) }
        private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Palette.accent
            style = Paint.Style.STROKE
            strokeWidth = context.dp(2).toFloat()
        }
        private val handle = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Palette.accent }
        private var boxLeft = 0f
        private var boxTop = 0f
        private var boxRight = 0f
        private var boxBottom = 0f
        private var lastX = 0f
        private var lastY = 0f
        private var moveLeft = false
        private var moveTop = false
        private var moveRight = false
        private var moveBottom = false

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            val start = box ?: Box(w / 12, h * 6 / 10, w * 11 / 12, h * 8 / 10)
            boxLeft = start.left.coerceIn(0, w).toFloat()
            boxTop = start.top.coerceIn(0, h).toFloat()
            boxRight = start.right.coerceIn(0, w).toFloat()
            boxBottom = start.bottom.coerceIn(0, h).toFloat()
        }

        fun selection() = Box(boxLeft.toInt(), boxTop.toInt(), boxRight.toInt(), boxBottom.toInt())

        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            canvas.drawRect(0f, 0f, w, boxTop, shade)
            canvas.drawRect(0f, boxBottom, w, h, shade)
            canvas.drawRect(0f, boxTop, boxLeft, boxBottom, shade)
            canvas.drawRect(boxRight, boxTop, w, boxBottom, shade)
            canvas.drawRect(boxLeft, boxTop, boxRight, boxBottom, edge)
            val r = context.dp(9).toFloat()
            for (x in floatArrayOf(boxLeft, boxRight)) for (y in floatArrayOf(boxTop, boxBottom)) canvas.drawCircle(x, y, r, handle)
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            val x = event.x
            val y = event.y
            val reach = context.dp(32)
            val minimum = context.dp(48)
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    moveLeft = abs(x - boxLeft) < reach
                    moveRight = !moveLeft && abs(x - boxRight) < reach
                    moveTop = abs(y - boxTop) < reach
                    moveBottom = !moveTop && abs(y - boxBottom) < reach
                    if (!moveLeft && !moveRight && !moveTop && !moveBottom) {
                        // Touching inside moves the whole box.
                        val inside = x > boxLeft && x < boxRight && y > boxTop && y < boxBottom
                        moveLeft = inside
                        moveRight = inside
                        moveTop = inside
                        moveBottom = inside
                    }
                }
                MotionEvent.ACTION_MOVE -> {
                    var dx = x - lastX
                    var dy = y - lastY
                    if (moveLeft && moveRight) dx = dx.coerceIn(-boxLeft, width - boxRight)
                    if (moveTop && moveBottom) dy = dy.coerceIn(-boxTop, height - boxBottom)
                    if (moveLeft) boxLeft = (boxLeft + dx).coerceIn(0f, if (moveRight) width.toFloat() else boxRight - minimum)
                    if (moveRight) boxRight = (boxRight + dx).coerceIn(if (moveLeft) 0f else boxLeft + minimum, width.toFloat())
                    if (moveTop) boxTop = (boxTop + dy).coerceIn(0f, if (moveBottom) height.toFloat() else boxBottom - minimum)
                    if (moveBottom) boxBottom = (boxBottom + dy).coerceIn(if (moveTop) 0f else boxTop + minimum, height.toFloat())
                    invalidate()
                }
            }
            lastX = x
            lastY = y
            return true
        }
    }
}
