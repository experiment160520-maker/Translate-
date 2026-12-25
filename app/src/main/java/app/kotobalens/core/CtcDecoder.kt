package app.kotobalens.core

/**
 * Turns the text recognizer's scores into characters (greedy CTC decoding).
 * Class 0 means "nothing". Classes 1..n are the dictionary, followed by a space.
 */
class CtcDecoder(dictionary: List<String>) {
    private val characters: List<String> = listOf("") + dictionary + " "
    val classCount: Int get() = characters.size

    /** [scores] holds [steps] rows of [classCount] probabilities, starting at [start]. */
    fun decode(scores: FloatArray, start: Int, steps: Int): Pair<String, Float> {
        val text = StringBuilder()
        var total = 0f
        var count = 0
        var previous = 0
        for (step in 0 until steps) {
            val row = start + step * classCount
            var best = 0
            var bestScore = scores[row]
            for (c in 1 until classCount) {
                val s = scores[row + c]
                if (s > bestScore) {
                    best = c
                    bestScore = s
                }
            }
            if (best != 0 && best != previous) {
                text.append(characters[best])
                total += bestScore
                count++
            }
            previous = best
        }
        return text.toString().trim() to if (count == 0) 0f else total / count
    }
}
