package app.kotobalens.core

import kotlin.math.roundToInt

/**
 * Turns the text detector's probability map into rectangles.
 * Boxes are upright, so strongly tilted text is read less well.
 */
object DetectionBoxes {
    fun find(
        probability: FloatArray,
        width: Int,
        height: Int,
        threshold: Float = 0.3f,
        boxThreshold: Float = 0.5f,
        unclipRatio: Float = 1.6f,
    ): List<Box> {
        val mask = BooleanArray(width * height)
        for (y in 0 until height) {
            for (x in 0 until width) {
                if (probability[y * width + x] > threshold) {
                    // Grow by one pixel right and down so that broken strokes join up.
                    mask[y * width + x] = true
                    if (x + 1 < width) mask[y * width + x + 1] = true
                    if (y + 1 < height) mask[(y + 1) * width + x] = true
                    if (x + 1 < width && y + 1 < height) mask[(y + 1) * width + x + 1] = true
                }
            }
        }

        val boxes = ArrayList<Box>()
        val stack = IntArray(width * height)
        for (seed in mask.indices) {
            if (!mask[seed]) continue
            mask[seed] = false
            var top = 0
            stack[top++] = seed
            var minX = width
            var minY = height
            var maxX = 0
            var maxY = 0
            var sum = 0f
            var pixels = 0
            while (top > 0) {
                val p = stack[--top]
                val x = p % width
                val y = p / width
                minX = minOf(minX, x)
                maxX = maxOf(maxX, x)
                minY = minOf(minY, y)
                maxY = maxOf(maxY, y)
                sum += probability[p]
                pixels++
                for (dy in -1..1) {
                    for (dx in -1..1) {
                        val nx = x + dx
                        val ny = y + dy
                        if (nx < 0 || ny < 0 || nx >= width || ny >= height) continue
                        val n = ny * width + nx
                        if (mask[n]) {
                            mask[n] = false
                            stack[top++] = n
                        }
                    }
                }
            }
            val w = maxX - minX + 1
            val h = maxY - minY + 1
            if (w < 4 || h < 4 || sum / pixels < boxThreshold) continue
            // The detector marks a shrunken core of each line; grow it back.
            val grow = (w * h * unclipRatio / (2f * (w + h))).roundToInt()
            boxes.add(
                Box(
                    maxOf(0, minX - grow),
                    maxOf(0, minY - grow),
                    minOf(width, maxX + 1 + grow),
                    minOf(height, maxY + 1 + grow),
                ),
            )
        }
        return boxes
    }
}
