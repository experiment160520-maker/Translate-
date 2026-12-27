package app.kotobalens.overlay

import app.kotobalens.translate.ModelKind
import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import app.kotobalens.CorrectionActivity
import app.kotobalens.core.Box
import app.kotobalens.data.Preferences

/** Everything that floats over other apps: bubble, result card, menu, markers, region selector. */
@SuppressLint("ClickableViewAccessibility", "SetTextI18n")
class Overlay(
    private val context: Context,
    private val preferences: Preferences,
    private val actions: Actions,
) {
    interface Actions {
        fun translateNow()
        fun setAuto(on: Boolean)
        fun translateOne(index: Int)
        fun retranslate(index: Int, correctedText: String?)
        fun regionChanged()
        fun stopSession()

        /** For the menu, for example "Last line: 8 s". Null before the first translation. */
        fun speedNote(): String?
    }

    private val manager = context.getSystemService(WindowManager::class.java)
    private val screenWidth get() = context.resources.displayMetrics.widthPixels
    private val screenHeight get() = context.resources.displayMetrics.heightPixels

    private val wrap = WindowManager.LayoutParams.WRAP_CONTENT
    private val bubble = context.label("訳", 20f, Palette.accent, true)
    private val bubbleParams = windowParams(context.dp(52), context.dp(52))

    private val card = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val cardParams = windowParams(minOf(screenWidth - context.dp(24), context.dp(360)), wrap)
    private var cardShown = false
    private val status = context.label("", 12f, Palette.muted)
    private val list = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val scroll = BoundedScrollView(context).apply { addView(list) }

    private var menu: View? = null
    private var selector: View? = null
    private val markers = ArrayList<View>()
    private var entries = listOf<Entry>()
    private var auto = false

    // Translations drawn on top of the original text, by block number.
    private val labels = HashMap<Int, TextView>()
    private val labelAreas = HashMap<Int, android.graphics.Rect>()

    /** Automatic mode uses the list, because labels would cover the text it has to keep reading. */
    private val onPage get() = preferences.onPage && !auto

    /** True while the menu or selector is open, so automatic mode waits. */
    val isBusy: Boolean get() = menu != null || selector != null

    fun show() {
        bubble.gravity = Gravity.CENTER
        bubble.background = context.rounded(Palette.accentDark, 26, Palette.accent)
        bubble.contentDescription = "Translate. Hold for menu."
        bubbleParams.x = screenWidth - context.dp(64)
        bubbleParams.y = screenHeight / 3
        bubble.makeDraggable(
            bubbleParams, manager, bubble, { preferences.overlayLocked },
            onTap = { actions.translateNow() }, onLongPress = { openMenu() },
        )
        manager.addView(bubble, bubbleParams)
        buildCard()
        message("Tap the bubble to translate. Hold it for more options.")
    }

    // ---- Result card ----

    private fun buildCard() {
        card.setPadding(context.dp(12), context.dp(6), context.dp(12), context.dp(6))
        card.background = context.rounded(Palette.surface, 18, Palette.line)
        val header = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
        status.maxLines = 2
        status.makeDraggable(cardParams, manager, card, { preferences.overlayLocked })
        status.setPadding(0, context.dp(10), 0, context.dp(10))
        header.addView(status, LinearLayout.LayoutParams(0, wrap, 1f))
        header.addView(context.button("Detail") {
            preferences.overlayExpanded = !preferences.overlayExpanded
            render()
        })
        header.addView(context.button("Menu") { openMenu() })
        header.addView(context.button("✕") { closeCard() })
        card.addView(header)
        card.addView(scroll)

        // Drag the corner to resize.
        val grip = context.label("◢", 14f, Palette.muted)
        grip.contentDescription = "Resize"
        grip.gravity = Gravity.END
        grip.setPadding(context.dp(24), context.dp(6), 0, context.dp(2))
        var startX = 0f
        var startY = 0f
        var startWidth = 0
        var startHeight = 0
        grip.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startX = event.rawX
                    startY = event.rawY
                    startWidth = cardParams.width
                    startHeight = scroll.height
                }
                MotionEvent.ACTION_MOVE -> if (!preferences.overlayLocked) {
                    cardParams.width = (startWidth + event.rawX - startX).toInt().coerceIn(context.dp(220), screenWidth)
                    scroll.maxHeight = (startHeight + event.rawY - startY).toInt()
                        .coerceIn(context.dp(60), screenHeight * 7 / 10)
                    scroll.requestLayout()
                    manager.updateViewLayout(card, cardParams)
                }
            }
            true
        }
        card.addView(grip, LinearLayout.LayoutParams(wrap, wrap).apply { gravity = Gravity.END })
        scroll.maxHeight = context.dp(220)
        cardParams.x = (screenWidth - cardParams.width) / 2
        cardParams.y = context.dp(48)
    }

    private fun openCard() {
        card.alpha = preferences.overlayOpacity
        if (!cardShown) {
            manager.addView(card, cardParams)
            cardShown = true
        }
    }

    private fun closeCard() {
        if (cardShown) manager.removeView(card)
        cardShown = false
        clearMarkers()
    }

    private fun clearAll() {
        closeCard()
        clearLabels()
        bubble.text = "訳"
    }

    /** Progress. In page mode only the bubble changes, so nothing covers the text. */
    fun busy(text: String) {
        if (onPage) {
            closeCard()
            clearLabels()
            bubble.text = "…"
        } else {
            message(text)
        }
    }

    fun message(text: String) {
        clearLabels()
        bubble.text = "訳"
        status.text = text
        list.removeAllViews()
        entries = emptyList()
        clearMarkers()
        openCard()
    }

    /** Shows a problem without removing the text already on the card. */
    fun note(text: String) {
        bubble.text = "訳"
        status.text = text
        openCard()
    }

    fun showEntries(newEntries: List<Entry>, withMarkers: Boolean) {
        clearMarkers()
        clearLabels()
        entries = newEntries
        if (onPage) {
            closeCard()
            render()
            entries.forEach { placeLabel(it) }
        } else {
            openCard()
            render()
            if (withMarkers) entries.forEach { addMarker(it) }
        }
    }

    fun updateEntry(entry: Entry) {
        entries = entries.map { if (it.index == entry.index) entry else it }
        render()
        // A label the user dismissed stays dismissed.
        if (entry.index in labels) placeLabel(entry)
    }

    fun focus(index: Int) {
        if (onPage && !cardShown) return
        openCard()
        render()
        list.post { list.getChildAt(index)?.let { scroll.smoothScrollTo(0, it.top) } }
    }

    private fun render() {
        val expanded = preferences.overlayExpanded
        val size = preferences.overlayTextSize
        val done = entries.count { it.english != null }
        bubble.text = if (onPage && done < entries.size) "$done/${entries.size}" else "訳"
        status.text = (if (auto) "Automatic · " else "") +
            if (done < entries.size) "Translating $done of ${entries.size}…" else "Translated"
        val position = scroll.scrollY
        list.removeAllViews()
        for (entry in entries) {
            val item = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, context.dp(6), 0, context.dp(6))
            }
            val number = if (entries.size > 1) "${entry.index + 1}.  " else ""
            item.addView(context.label(number + (entry.english ?: "…"), size))
            if (entry.unsure) {
                item.addView(context.label("Some characters were hard to read. Check the original.", size - 3, Palette.warning))
            }
            if (expanded) {
                item.addView(context.label(entry.original, size - 1, Palette.muted))
                val row = LinearLayout(context)
                row.addView(context.button("Copy English") { copy(entry.english.orEmpty()) })
                row.addView(context.button("Copy original") { copy(entry.original) })
                row.addView(context.button("Again") { actions.retranslate(entry.index, null) })
                row.addView(context.button("Fix") { correct(entry) })
                item.addView(row)
            }
            list.addView(item)
        }
        scroll.post { scroll.scrollTo(0, position) }
    }

    private fun copy(text: String) {
        context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("text", text))
        Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
    }

    private fun correct(entry: Entry) {
        context.startActivity(
            Intent(context, CorrectionActivity::class.java)
                .putExtra(CorrectionActivity.EXTRA_INDEX, entry.index)
                .putExtra(CorrectionActivity.EXTRA_TEXT, entry.original)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
        )
    }

    // ---- Translations on the page ----

    private fun placeLabel(entry: Entry) {
        val view = labels[entry.index] ?: TextView(context).apply {
            gravity = Gravity.CENTER
            setTextColor(Palette.surface)
            setPadding(context.dp(4), context.dp(2), context.dp(4), context.dp(2))
            includeFontPadding = false
        }
        view.text = entry.english ?: "…"
        view.background = context.rounded(Palette.text, 8, if (entry.unsure) Palette.warning else Palette.accentDark)
        // Tap: translate this one next, or put it away to see the original. Hold: copy and fix.
        view.setOnClickListener {
            if (entries.getOrNull(entry.index)?.english == null) {
                actions.translateOne(entry.index)
            } else {
                removeLabel(entry.index)
            }
        }
        view.setOnLongClickListener {
            preferences.overlayExpanded = true
            openCard()
            render()
            list.post { list.getChildAt(entry.index)?.let { scroll.smoothScrollTo(0, it.top) } }
            true
        }

        // English needs more width than a narrow column of Japanese.
        // It stops short of the text next to it, so that neighbouring boxes stay readable.
        val gapToNeighbour = entries.filter {
            it.index != entry.index && it.box.top < entry.box.bottom && it.box.bottom > entry.box.top
        }.minOfOrNull { maxOf(0, maxOf(it.box.left - entry.box.right, entry.box.left - it.box.right)) }
        // The longest word decides the narrowest a box may be, so words are never cut in half.
        var size = preferences.overlayTextSize
        fun longestWord(): Int {
            view.setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
            return (entry.english ?: "…").split(' ', '\n').maxOf { view.paint.measureText(it) }.toInt() +
                context.dp(10)
        }
        val room = gapToNeighbour?.let { maxOf(entry.box.width + it, context.dp(88), longestWord()) } ?: screenWidth
        val width = maxOf(entry.box.width, context.dp(if (entry.english == null) 32 else 104))
            .coerceAtMost(maxOf(room, entry.box.width))
            .coerceAtMost(screenWidth)
        val boxHeight = maxOf(entry.box.height, context.dp(24))
        var needed: Int
        while (true) {
            val wordFits = longestWord() <= width
            view.measure(
                View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
            )
            needed = view.measuredHeight
            if ((needed <= boxHeight && wordFits) || size <= 9f) break
            size -= 1f
        }
        val height = maxOf(boxHeight, needed)
        val params = windowParams(width, height)
        params.x = ((entry.box.left + entry.box.right - width) / 2).coerceIn(0, maxOf(0, screenWidth - width))
        params.y = ((entry.box.top + entry.box.bottom - height) / 2).coerceIn(0, maxOf(0, screenHeight - height))
        // Slide below any label already there.
        val others = labelAreas.filterKeys { it != entry.index }.values.sortedBy { it.top }
        for (other in others) {
            if (other.intersects(params.x, params.y, params.x + width, params.y + height) &&
                other.bottom + height <= screenHeight
            ) {
                params.y = other.bottom
            }
        }
        labelAreas[entry.index] = android.graphics.Rect(params.x, params.y, params.x + width, params.y + height)
        view.alpha = preferences.overlayOpacity
        if (entry.index in labels) {
            manager.updateViewLayout(view, params)
        } else {
            manager.addView(view, params)
            labels[entry.index] = view
        }
    }

    private fun removeLabel(index: Int) {
        labelAreas.remove(index)
        labels.remove(index)?.let { manager.removeView(it) }
    }

    private fun clearLabels() {
        labels.keys.toList().forEach { removeLabel(it) }
    }

    // ---- Numbered markers on speech bubbles ----

    private fun addMarker(entry: Entry) {
        val size = context.dp(28)
        val marker = context.label("${entry.index + 1}", 12f, Palette.accent, true)
        marker.gravity = Gravity.CENTER
        marker.background = context.rounded(Palette.accentDark, 14, Palette.accent)
        marker.setOnClickListener { actions.translateOne(entry.index) }
        val params = windowParams(size, size)
        params.x = (entry.box.right - size / 3).coerceIn(0, screenWidth - size)
        params.y = maxOf(0, entry.box.top - size * 2 / 3)
        manager.addView(marker, params)
        markers.add(marker)
    }

    fun clearMarkers() {
        markers.forEach { manager.removeView(it) }
        markers.clear()
    }

    // ---- Menu ----

    private fun openMenu() {
        closeMenu()
        val panel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(context.dp(8), context.dp(8), context.dp(8), context.dp(8))
            background = context.rounded(Palette.surface, 18, Palette.line)
        }
        fun item(text: String, run: () -> Unit) {
            panel.addView(context.button(text) { closeMenu(); run() }.apply { gravity = Gravity.START or Gravity.CENTER_VERTICAL })
        }
        actions.speedNote()?.let {
            panel.addView(context.label(it, 12f, Palette.muted).apply { setPadding(context.dp(10), context.dp(4), 0, 0) })
        }
        item("Translate now") { actions.translateNow() }
        item(if (auto) "Pause automatic mode" else "Start automatic mode") { actions.setAuto(!auto) }
        item("Select an area") { openSelector() }
        item(if (preferences.mangaOrder) "Manga mode: on" else "Manga mode: off") {
            preferences.mangaOrder = !preferences.mangaOrder
            actions.regionChanged()
        }
        item("Model: ${preferences.model.label}") {
            preferences.model = ModelKind.entries[(preferences.model.ordinal + 1) % ModelKind.entries.size]
            actions.regionChanged()
            message("${preferences.model.label} model chosen. Tap the bubble to translate.")
        }
        item(if (preferences.onPage) "Show as a list" else "Show on the page") {
            preferences.onPage = !preferences.onPage
            if (entries.isNotEmpty()) showEntries(entries, preferences.mangaOrder)
        }
        item("Larger text") { changeTextSize(1f) }
        item("Smaller text") { changeTextSize(-1f) }
        item("More solid") { changeOpacity(0.1f) }
        item("More see-through") { changeOpacity(-0.1f) }
        item(if (preferences.overlayLocked) "Unlock position" else "Lock position") {
            preferences.overlayLocked = !preferences.overlayLocked
        }
        item("Clear translations") { clearAll() }
        item("Stop translator") { actions.stopSession() }
        item("Close menu") {}
        val menuScroll = ScrollView(context).apply { addView(panel) }
        val params = windowParams(context.dp(240), minOf(screenHeight * 8 / 10, context.dp(500)))
        params.x = (screenWidth - context.dp(240)) / 2
        params.y = screenHeight / 10
        manager.addView(menuScroll, params)
        menu = menuScroll
    }

    private fun closeMenu() {
        menu?.let { manager.removeView(it) }
        menu = null
    }

    private fun changeTextSize(by: Float) {
        preferences.overlayTextSize = (preferences.overlayTextSize + by).coerceIn(11f, 26f)
        if (entries.isNotEmpty()) {
            render()
            entries.filter { it.index in labels }.forEach { placeLabel(it) }
        }
    }

    private fun changeOpacity(by: Float) {
        preferences.overlayOpacity = (preferences.overlayOpacity + by).coerceIn(0.4f, 1f)
        card.alpha = preferences.overlayOpacity
        labels.values.forEach { it.alpha = preferences.overlayOpacity }
    }

    private fun openSelector() {
        clearAll()
        val view = RegionSelector(
            context, preferences.region,
            onDone = {
                preferences.region = it
                closeSelector()
                actions.regionChanged()
                // Give the selector time to disappear before taking the picture.
                bubble.postDelayed({ actions.translateNow() }, 150)
            },
            onCancel = { closeSelector() },
        )
        val params = windowParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
        )
        manager.addView(view, params)
        selector = view
    }

    private fun closeSelector() {
        selector?.let { manager.removeView(it) }
        selector = null
    }

    // ---- Used by the capture service ----

    fun autoChanged(on: Boolean) {
        auto = on
        if (on) clearLabels()
    }

    /** Makes our windows invisible for a moment while the screen is photographed. */
    fun setHidden(hidden: Boolean) {
        val visibility = if (hidden) View.INVISIBLE else View.VISIBLE
        bubble.visibility = visibility
        card.visibility = visibility
        markers.forEach { it.visibility = visibility }
        labels.values.forEach { it.visibility = visibility }
        menu?.visibility = visibility
    }

    /** The screen areas our windows cover. */
    fun coveredAreas(): List<Box> = (listOf<View>(bubble, card) + markers + labels.values).filter { it.isAttachedToWindow }.map {
        val at = IntArray(2)
        it.getLocationOnScreen(at)
        Box(at[0], at[1], at[0] + it.width, at[1] + it.height)
    }

    /** The phone was rotated: keep windows on screen. */
    fun screenChanged() {
        clearMarkers()
        clearLabels()
        closeSelector()
        closeMenu()
        bubbleParams.x = bubbleParams.x.coerceIn(0, screenWidth - context.dp(52))
        bubbleParams.y = bubbleParams.y.coerceIn(0, screenHeight - context.dp(52))
        manager.updateViewLayout(bubble, bubbleParams)
        cardParams.width = minOf(cardParams.width, screenWidth)
        cardParams.x = cardParams.x.coerceIn(0, screenWidth - cardParams.width)
        cardParams.y = cardParams.y.coerceIn(0, screenHeight / 2)
        if (cardShown) manager.updateViewLayout(card, cardParams)
    }

    fun remove() {
        closeSelector()
        closeMenu()
        clearAll()
        if (bubble.isAttachedToWindow) manager.removeView(bubble)
    }

    private class BoundedScrollView(context: Context) : ScrollView(context) {
        var maxHeight = Int.MAX_VALUE

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(maxHeight, MeasureSpec.AT_MOST))
        }
    }
}
