package app.kotobalens.core

/** A rectangle in image pixels. */
data class Box(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
    val centerX: Int get() = (left + right) / 2
    val centerY: Int get() = (top + bottom) / 2

    fun union(o: Box) = Box(minOf(left, o.left), minOf(top, o.top), maxOf(right, o.right), maxOf(bottom, o.bottom))
    fun offset(dx: Int, dy: Int) = Box(left + dx, top + dy, right + dx, bottom + dy)
}

/** One line (or one vertical column) of recognized text. */
data class OcrLine(val box: Box, val text: String, val confidence: Float) {
    val vertical: Boolean get() = box.height > box.width * 1.5f && text.length > 1
}

/** Lines that belong together, for example one speech bubble or one dialogue box. */
data class TextBlock(val box: Box, val text: String, val confidence: Float, val vertical: Boolean) {
    val lowConfidence: Boolean get() = confidence < 0.80f
}

enum class Language(val englishName: String) { JAPANESE("Japanese"), CHINESE("Chinese") }
