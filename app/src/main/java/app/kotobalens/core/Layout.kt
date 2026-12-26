package app.kotobalens.core

/** Grayscale picture (0 black .. 255 white), used to find speech bubbles. */
class GrayImage(val width: Int, val height: Int, val pixels: ByteArray) {
    fun at(x: Int, y: Int): Int = pixels[y * width + x].toInt() and 0xFF
}

/** Groups recognized lines into dialogue blocks and puts them in reading order. */
object Layout {

    /**
     * [manga] reads blocks from right to left. [bubbles], if given, is a small grayscale copy
     * of the picture and [bubbleScale] converts picture pixels to its pixels.
     */
    fun group(
        lines: List<OcrLine>,
        manga: Boolean,
        bubbles: GrayImage? = null,
        bubbleScale: Float = 1f,
    ): List<TextBlock> {
        val usable = removeFurigana(lines.filter { it.text.isNotBlank() })
        if (usable.isEmpty()) return emptyList()

        val region = if (bubbles != null) bubbleRegions(usable, bubbles, bubbleScale) else IntArray(usable.size)
        val parent = IntArray(usable.size) { it }
        fun root(i: Int): Int {
            var n = i
            while (parent[n] != n) {
                parent[n] = parent[parent[n]]
                n = parent[n]
            }
            return n
        }
        for (i in usable.indices) {
            for (j in i + 1 until usable.size) {
                // Two different bubbles never merge. Lines that touch each other are not in two bubbles,
                // whatever the bubble finder thought: tight columns can enclose small pockets of white.
                val apart = !touch(usable[i].box, usable[j].box)
                if (apart && region[i] > 0 && region[j] > 0 && region[i] != region[j]) continue
                val sameBubble = region[i] > 0 && region[i] == region[j]
                if (belongTogether(usable[i], usable[j], if (sameBubble) 2.2f else 1.0f)) {
                    parent[root(i)] = root(j)
                }
            }
        }

        val blocks = usable.indices.groupBy { root(it) }.values.map { members ->
            toBlock(members.map { usable[it] })
        }
        return readingOrder(blocks, manga)
    }

    private fun touch(a: Box, b: Box) =
        minOf(a.right, b.right) > maxOf(a.left, b.left) && minOf(a.bottom, b.bottom) > maxOf(a.top, b.top)

    private fun thickness(line: OcrLine) = if (line.vertical) line.box.width else line.box.height

    private fun belongTogether(a: OcrLine, b: OcrLine, looseness: Float): Boolean {
        val sizeA = thickness(a)
        val sizeB = thickness(b)
        // Text of very different size is usually a different thing (title against dialogue).
        if (maxOf(sizeA, sizeB) > minOf(sizeA, sizeB) * 1.6f) return false
        val size = minOf(sizeA, sizeB)
        // A one-character line can join either direction.
        val vertical = a.vertical || b.vertical
        if (a.vertical != b.vertical && a.text.length > 1 && b.text.length > 1) return false
        return if (vertical) {
            val gap = maxOf(a.box.left, b.box.left) - minOf(a.box.right, b.box.right)
            val overlap = minOf(a.box.bottom, b.box.bottom) - maxOf(a.box.top, b.box.top)
            gap < size * 0.9f * looseness && overlap > 0
        } else {
            val gap = maxOf(a.box.top, b.box.top) - minOf(a.box.bottom, b.box.bottom)
            val overlap = minOf(a.box.right, b.box.right) - maxOf(a.box.left, b.box.left)
            gap < size * 0.9f * looseness && overlap > 0
        }
    }

    private fun toBlock(lines: List<OcrLine>): TextBlock {
        val vertical = lines.count { it.vertical } * 2 > lines.size
        val ordered = if (vertical) {
            lines.sortedByDescending { it.box.centerX }
        } else {
            lines.sortedWith(compareBy<OcrLine> { it.box.top }.thenBy { it.box.left })
        }
        var text = ""
        for (line in ordered) text = join(text, line.text)
        val box = ordered.map { it.box }.reduce(Box::union)
        val chars = ordered.sumOf { it.text.length }.coerceAtLeast(1)
        val confidence = ordered.sumOf { (it.confidence * it.text.length).toDouble() }.toFloat() / chars
        return TextBlock(box, text, confidence, vertical)
    }

    /** Japanese and Chinese join without spaces; Latin words keep one. */
    fun join(a: String, b: String): String = when {
        a.isEmpty() -> b
        a.last().code < 0x2E80 && b.first().code < 0x2E80 -> "$a $b"
        else -> a + b
    }

    private fun readingOrder(blocks: List<TextBlock>, manga: Boolean): List<TextBlock> {
        // Work down the page in rows of blocks that overlap vertically.
        val rows = ArrayList<MutableList<TextBlock>>()
        for (block in blocks.sortedBy { it.box.top }) {
            val row = rows.lastOrNull()?.takeIf { block.box.top < it.first().box.centerY }
            if (row != null) row.add(block) else rows.add(mutableListOf(block))
        }
        return rows.flatMap { row ->
            if (manga) row.sortedByDescending { it.box.centerX } else row.sortedBy { it.box.left }
        }
    }

    /** Drops the tiny reading hints (furigana) printed beside Japanese characters. */
    private fun removeFurigana(lines: List<OcrLine>): List<OcrLine> = lines.filterNot { small ->
        small.text.all { it.code in 0x3040..0x30FF } && lines.any { big ->
            if (big === small) {
                false
            } else if (big.vertical) {
                small.box.width < big.box.width * 0.6f &&
                    small.box.left >= big.box.centerX &&
                    small.box.left - big.box.right < big.box.width * 0.4f &&
                    small.box.top >= big.box.top && small.box.bottom <= big.box.bottom
            } else {
                small.box.height < big.box.height * 0.6f &&
                    small.box.bottom <= big.box.centerY &&
                    big.box.top - small.box.bottom < big.box.height * 0.4f &&
                    small.box.left >= big.box.left && small.box.right <= big.box.right
            }
        }
    }

    /**
     * Gives each line the number of the enclosed light area (speech bubble) around it,
     * or 0 when there is none, such as text on art or in a dark game window.
     */
    private fun bubbleRegions(lines: List<OcrLine>, image: GrayImage, scale: Float): IntArray {
        val labels = IntArray(image.width * image.height)
        val tooBig = HashSet<Int>()
        val stack = IntArray(image.width * image.height)
        val limit = image.width * image.height / 3
        var next = 0

        fun light(p: Int) = (image.pixels[p].toInt() and 0xFF) >= 200

        fun fill(seed: Int) {
            next++
            var top = 0
            var size = 0
            labels[seed] = next
            stack[top++] = seed
            while (top > 0) {
                val p = stack[--top]
                size++
                val x = p % image.width
                val y = p / image.width
                if (x > 0 && labels[p - 1] == 0 && light(p - 1)) { labels[p - 1] = next; stack[top++] = p - 1 }
                if (x < image.width - 1 && labels[p + 1] == 0 && light(p + 1)) { labels[p + 1] = next; stack[top++] = p + 1 }
                if (y > 0 && labels[p - image.width] == 0 && light(p - image.width)) {
                    labels[p - image.width] = next; stack[top++] = p - image.width
                }
                if (y < image.height - 1 && labels[p + image.width] == 0 && light(p + image.width)) {
                    labels[p + image.width] = next; stack[top++] = p + image.width
                }
            }
            // A region covering much of the page is the page background, not a bubble.
            if (size > limit) tooBig.add(next)
        }

        return IntArray(lines.size) { i ->
            val box = lines[i].box
            val l = (box.left * scale).toInt().coerceIn(0, image.width - 1)
            val r = (box.right * scale).toInt().coerceIn(0, image.width - 1)
            val t = (box.top * scale).toInt().coerceIn(0, image.height - 1)
            val b = (box.bottom * scale).toInt().coerceIn(0, image.height - 1)
            // Look at the pixels around the line and take the most common region.
            val votes = HashMap<Int, Int>()
            var samples = 0
            for (step in 0..8) {
                val x = l + (r - l) * step / 8
                val y = t + (b - t) * step / 8
                for (p in intArrayOf(t * image.width + x, b * image.width + x, y * image.width + l, y * image.width + r)) {
                    samples++
                    if (!light(p)) continue
                    if (labels[p] == 0) fill(p)
                    votes.merge(labels[p], 1, Int::plus)
                }
            }
            val best = votes.maxByOrNull { it.value }
            if (best == null || best.value * 3 < samples || best.key in tooBig) 0 else best.key
        }
    }
}
