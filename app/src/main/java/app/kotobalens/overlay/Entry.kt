package app.kotobalens.overlay

import app.kotobalens.core.Box

/** One translated block. [box] is in screen pixels; [english] is null while waiting. */
data class Entry(val index: Int, val original: String, val box: Box, val english: String?, val unsure: Boolean)
