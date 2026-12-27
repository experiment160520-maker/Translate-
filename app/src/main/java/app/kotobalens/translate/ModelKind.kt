package app.kotobalens.translate

/** The two translation models the user can choose between. Both run only on the phone. */
enum class ModelKind(
    val label: String,
    val fileName: String,
    val recommendedFile: String,
    val downloadPage: String,
    val download: String,
    val summary: String,
) {
    ACCURATE(
        "Accurate",
        "translator.gguf",
        "Hy-MT3-1.8B-Q4_K_M.gguf",
        "https://huggingface.co/tencent/Hy-MT3-1.8B-GGUF/tree/main",
        "about 1.35 GB",
        "Tencent Hy-MT3 1.8B. The larger model.",
    ),
    FAST(
        "Fast",
        "fast.gguf",
        "plamo-3-translate-0.8b-Q4_0.gguf",
        "https://huggingface.co/pfnet/plamo-3-translate-0.8b-GGUF/tree/main",
        "about 0.55 GB",
        "PLaMo 3 Translate 0.8B. Less than half the size. Free for personal use under the PLaMo Community License.",
    ),
}
