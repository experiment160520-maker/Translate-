package app.kotobalens.core

import kotlin.math.abs

/**
 * Decides when the screen has new content that has stopped moving.
 * It compares tiny brightness grids, which costs very little.
 */
class ChangeDetector(private val cellDifference: Int = 24, private val changedShare: Float = 0.0025f) {
    private var processed: ByteArray? = null
    private var previous: ByteArray? = null

    fun differs(a: ByteArray?, b: ByteArray): Boolean {
        if (a == null || a.size != b.size) return true
        var changed = 0
        for (i in b.indices) if (abs((a[i].toInt() and 0xFF) - (b[i].toInt() and 0xFF)) > cellDifference) changed++
        return changed > b.size * changedShare
    }

    /**
     * Call once per check. True means: translate now. [patience] is how many checks may pass
     * while the picture keeps moving (animated backgrounds) before translating anyway.
     */
    fun shouldProcess(grid: ByteArray, patience: Int = 4): Boolean {
        val stable = !differs(previous, grid)
        previous = grid
        if (!differs(processed, grid)) {
            waited = 0
            return false
        }
        waited++
        if (!stable && waited < patience) return false
        processed = grid
        waited = 0
        return true
    }

    private var waited = 0

    fun reset() {
        processed = null
        previous = null
        waited = 0
    }
}
