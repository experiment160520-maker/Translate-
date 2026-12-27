package app.kotobalens.core

/** Which files in a ZIP/CBZ are pages, and the order a reader expects them in. */
object BookPages {
    private val EXTENSIONS = setOf("jpg", "jpeg", "png", "webp")

    fun isPage(name: String): Boolean {
        val file = name.substringAfterLast('/')
        return !name.startsWith("__MACOSX") && !file.startsWith(".") &&
            file.substringAfterLast('.', "").lowercase() in EXTENSIONS
    }

    /** Sorts "page2" before "page10". */
    val order: Comparator<String> = Comparator { a, b ->
        val left = PARTS.findAll(a.lowercase()).map { it.value }.toList()
        val right = PARTS.findAll(b.lowercase()).map { it.value }.toList()
        var result = 0
        var i = 0
        while (result == 0 && i < minOf(left.size, right.size)) {
            val x = left[i]
            val y = right[i]
            result = if (x[0] in '0'..'9' && y[0] in '0'..'9') {
                val m = x.trimStart('0')
                val n = y.trimStart('0')
                if (m.length != n.length) m.length - n.length else m.compareTo(n)
            } else {
                x.compareTo(y)
            }
            i++
        }
        if (result != 0) result else left.size - right.size
    }

    private val PARTS = Regex("[0-9]+|[^0-9]+")
}
