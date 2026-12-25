package app.kotobalens.overlay

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.TextView
import kotlin.math.abs

internal object Palette {
    val surface = Color.parseColor("#1A1D1F")
    val line = Color.parseColor("#33393B")
    val text = Color.parseColor("#ECEDEB")
    val muted = Color.parseColor("#A9B0AD")
    val accent = Color.parseColor("#8FD3C4")
    val accentDark = Color.parseColor("#1C4A42")
    val warning = Color.parseColor("#E8C274")
}

internal fun Context.dp(value: Int) = (value * resources.displayMetrics.density).toInt()

internal fun Context.rounded(color: Int, radius: Int, stroke: Int? = null) = GradientDrawable().apply {
    setColor(color)
    cornerRadius = dp(radius).toFloat()
    if (stroke != null) setStroke(dp(1), stroke)
}

internal fun Context.label(value: String, size: Float, color: Int = Palette.text, bold: Boolean = false) =
    TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

/** A small text button with a comfortable touch area. */
internal fun Context.button(value: String, onClick: () -> Unit) = label(value, 13f, Palette.accent, true).apply {
    gravity = Gravity.CENTER
    minHeight = dp(40)
    minWidth = dp(40)
    setPadding(dp(10), dp(6), dp(10), dp(6))
    isClickable = true
    setOnClickListener { onClick() }
}

/** Settings for a floating window positioned in real screen pixels. */
internal fun windowParams(width: Int, height: Int, extraFlags: Int = 0) = WindowManager.LayoutParams(
    width,
    height,
    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
    // Not focusable: the game keeps the keyboard and the Back button, and touches outside pass through.
    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
        WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or extraFlags,
    PixelFormat.TRANSLUCENT,
).apply {
    gravity = Gravity.TOP or Gravity.START
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) fitInsetsTypes = 0
}

/** Lets a handle drag a floating window. A short touch counts as a tap, a held one as a long press. */
internal fun View.makeDraggable(
    params: WindowManager.LayoutParams,
    manager: WindowManager,
    window: View,
    locked: () -> Boolean,
    onTap: (() -> Unit)? = null,
    onLongPress: (() -> Unit)? = null,
) {
    val slop = ViewConfiguration.get(context).scaledTouchSlop
    var downX = 0f
    var downY = 0f
    var startX = 0
    var startY = 0
    var moved = false
    var held = false
    val longPress = Runnable {
        held = true
        onLongPress?.invoke()
    }
    setOnTouchListener { view, event ->
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.rawX
                downY = event.rawY
                startX = params.x
                startY = params.y
                moved = false
                held = false
                if (onLongPress != null) view.postDelayed(longPress, ViewConfiguration.getLongPressTimeout().toLong())
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = event.rawX - downX
                val dy = event.rawY - downY
                if (abs(dx) > slop || abs(dy) > slop) {
                    moved = true
                    view.removeCallbacks(longPress)
                }
                if (moved && !locked() && window.isAttachedToWindow) {
                    params.x = startX + dx.toInt()
                    params.y = maxOf(0, startY + dy.toInt())
                    manager.updateViewLayout(window, params)
                }
            }
            MotionEvent.ACTION_UP -> {
                view.removeCallbacks(longPress)
                if (!moved && !held) onTap?.invoke()
            }
            MotionEvent.ACTION_CANCEL -> view.removeCallbacks(longPress)
        }
        true
    }
}
