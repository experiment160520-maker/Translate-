package app.kotobalens.ocr

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import app.kotobalens.core.Box
import app.kotobalens.core.CtcDecoder
import app.kotobalens.core.DetectionBoxes
import app.kotobalens.core.GrayImage
import app.kotobalens.core.OcrLine
import app.kotobalens.data.OcrQuality
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.coroutines.coroutineContext
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Reads Japanese and Chinese text with PP-OCRv6, entirely on the phone. */
class OcrEngine(private val context: Context) {
    private val lock = Mutex()
    private val environment: OrtEnvironment by lazy { OrtEnvironment.getEnvironment() }
    private var detector: OrtSession? = null
    private var recognizer: OrtSession? = null
    private var decoder: CtcDecoder? = null

    private fun load() {
        if (recognizer != null) return
        val options = OrtSession.SessionOptions().apply {
            setIntraOpNumThreads(Runtime.getRuntime().availableProcessors().coerceIn(1, 4))
        }
        val det = environment.createSession(context.assets.open("ocr/det.onnx").use { it.readBytes() }, options)
        val rec = environment.createSession(context.assets.open("ocr/rec.onnx").use { it.readBytes() }, options)
        // The list of characters is stored inside the model file.
        val dictionary = rec.metadata.customMetadata.getValue("character").split('\n').toMutableList()
        if (dictionary.last().isEmpty()) dictionary.removeAt(dictionary.lastIndex)
        decoder = CtcDecoder(dictionary)
        detector = det
        recognizer = rec
    }

    /** Lines of text in [image], in image pixels. */
    suspend fun read(image: Bitmap, quality: OcrQuality): List<OcrLine> = lock.withLock {
        withContext(Dispatchers.Default) {
            load()
            val boxes = detect(image, quality)
            val lines = ArrayList<OcrLine>()
            for (box in boxes) {
                coroutineContext.ensureActive()
                val line = recognize(image, box)
                if (line.text.isNotEmpty() && line.confidence >= 0.5f) lines.add(line)
            }
            lines
        }
    }

    private fun detect(image: Bitmap, quality: OcrQuality): List<Box> {
        var scale = quality.shortSide.toFloat() / minOf(image.width, image.height)
        scale = minOf(scale, quality.longSide.toFloat() / maxOf(image.width, image.height))
        // The detector needs both sides to be multiples of 32.
        val width = maxOf(32, (image.width * scale / 32).roundToInt() * 32)
        val height = maxOf(32, (image.height * scale / 32).roundToInt() * 32)
        val resized = Bitmap.createScaledBitmap(image, width, height, true)
        val probability = run(detector!!, resized) { output, _ ->
            FloatArray(width * height).also { output.get(it) }
        }
        if (resized !== image) resized.recycle()

        val sx = image.width.toFloat() / width
        val sy = image.height.toFloat() / height
        return DetectionBoxes.find(probability, width, height).map {
            Box(
                (it.left * sx).toInt(),
                (it.top * sy).toInt(),
                minOf(image.width, ceil(it.right * sx).toInt()),
                minOf(image.height, ceil(it.bottom * sy).toInt()),
            )
        }
    }

    private fun recognize(image: Bitmap, box: Box): OcrLine {
        var crop = Bitmap.createBitmap(image, box.left, box.top, box.width, box.height)
        if (crop.height >= crop.width * 1.5f) {
            // Vertical text: turn it on its side, which the recognizer was trained to read.
            val turn = Matrix().apply { postRotate(-90f) }
            val turned = Bitmap.createBitmap(crop, 0, 0, crop.width, crop.height, turn, true)
            if (crop !== image) crop.recycle()
            crop = turned
        }
        val width = ceil(48f * crop.width / crop.height).toInt().coerceIn(16, 1600)
        val input = Bitmap.createScaledBitmap(crop, width, 48, true)
        val result = run(recognizer!!, input) { output, shape ->
            val scores = FloatArray(output.remaining()).also { output.get(it) }
            decoder!!.decode(scores, 0, shape[1].toInt())
        }
        if (input !== crop) input.recycle()
        if (crop !== image) crop.recycle()
        return OcrLine(box, result.first, result.second)
    }

    private fun <T> run(session: OrtSession, bitmap: Bitmap, read: (FloatBuffer, LongArray) -> T): T {
        val width = bitmap.width
        val height = bitmap.height
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        val buffer = ByteBuffer.allocateDirect(3 * width * height * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        // Blue, green, red planes, each value from -1 to 1.
        for (shift in intArrayOf(0, 8, 16)) {
            for (pixel in pixels) buffer.put((((pixel shr shift) and 0xFF) / 255f - 0.5f) / 0.5f)
        }
        buffer.rewind()
        val shape = longArrayOf(1, 3, height.toLong(), width.toLong())
        OnnxTensor.createTensor(environment, buffer, shape).use { tensor ->
            session.run(mapOf(session.inputNames.first() to tensor)).use { results ->
                val output = results.get(0) as OnnxTensor
                return read(output.floatBuffer, output.info.shape)
            }
        }
    }

    companion object {
        /** A small grayscale copy, used to find speech bubbles. Returns it with its scale. */
        fun grayCopy(image: Bitmap): Pair<GrayImage, Float> {
            val scale = minOf(1f, 640f / maxOf(image.width, image.height))
            val width = maxOf(1, (image.width * scale).toInt())
            val height = maxOf(1, (image.height * scale).toInt())
            val small = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            Canvas(small).drawBitmap(
                image, null, android.graphics.Rect(0, 0, width, height), Paint(Paint.FILTER_BITMAP_FLAG),
            )
            val pixels = IntArray(width * height)
            small.getPixels(pixels, 0, width, 0, 0, width, height)
            small.recycle()
            val gray = ByteArray(pixels.size) { i ->
                val p = pixels[i]
                ((((p shr 16) and 0xFF) * 30 + ((p shr 8) and 0xFF) * 59 + (p and 0xFF) * 11) / 100).toByte()
            }
            return GrayImage(width, height, gray) to scale
        }
    }
}
