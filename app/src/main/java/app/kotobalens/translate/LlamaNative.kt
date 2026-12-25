package app.kotobalens.translate

/** Functions implemented in app/src/main/cpp/kotoba_llm.cpp. */
object LlamaNative {
    init {
        System.loadLibrary("kotoba_llm")
    }

    external fun init(libraryDir: String)
    external fun load(modelPath: String, threads: Int): Long
    external fun setAbort(value: Boolean)
    external fun generate(handle: Long, instruction: ByteArray, maxTokens: Int): ByteArray?
    external fun free(handle: Long)
}
