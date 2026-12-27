package app.kotobalens.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.Paint
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import app.kotobalens.core.Box
import app.kotobalens.ui.CorrectionDialog
import app.kotobalens.ui.ImageViewModel
import app.kotobalens.ui.Panel
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
fun MangaScreen(model: ImageViewModel) {
    val context = LocalContext.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) model.open(uri)
    }
    var selecting by remember { mutableStateOf(false) }
    var editing by remember { mutableIntStateOf(-1) }
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 12.dp)) {
            Button(onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                Text("Choose picture")
            }
            FilterChip(model.manga, { model.changeManga(!model.manga) }, label = { Text("Manga order") })
        }
        Text(model.status, style = MaterialTheme.typography.bodyMedium)
        if (model.working) LinearProgressIndicator(Modifier.fillMaxWidth())

        val image = model.image
        if (image == null) BookPanel()
        if (image != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { model.translateAll() }, enabled = !model.working) { Text("Translate all") }
                FilterChip(selecting, { selecting = !selecting }, label = { Text("Select area") })
                if (model.working) TextButton(onClick = { model.stop() }) { Text("Stop") }
            }
            PageView(model, selecting, Modifier.weight(1.3f).fillMaxWidth(), onSelected = {
                selecting = false
                model.readArea(it)
            }, onTap = { index ->
                if (model.entries[index].english == null) model.translate(index)
                scope.launch { list.animateScrollToItem(index) }
            })
            LazyColumn(
                state = list,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                itemsIndexed(model.entries) { index, entry ->
                    Panel {
                        Text(
                            "${index + 1}.  ${entry.english ?: "Tap to translate"}",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.clickable { model.translate(index) },
                        )
                        Text(entry.original, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (entry.unsure) {
                            Text(
                                "Some characters were hard to read. Check the original.",
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        Row {
                            fun copy(text: String) = context.getSystemService(ClipboardManager::class.java)
                                .setPrimaryClip(ClipData.newPlainText("text", text))
                            TextButton(onClick = { copy(entry.english.orEmpty()) }) { Text("Copy English") }
                            TextButton(onClick = { copy(entry.original) }) { Text("Copy original") }
                            TextButton(onClick = { editing = index }) { Text("Fix") }
                        }
                    }
                }
            }
        }
    }

    val entry = model.entries.getOrNull(editing)
    if (entry != null) {
        CorrectionDialog(
            initial = entry.original,
            onSave = {
                model.correct(editing, it)
                editing = -1
            },
            onDismiss = { editing = -1 },
        )
    }
}

/** The page with numbered boxes. Pinch to zoom, drag to move, tap a box to translate it. */
@Composable
private fun PageView(
    model: ImageViewModel,
    selecting: Boolean,
    modifier: Modifier,
    onSelected: (Box) -> Unit,
    onTap: (Int) -> Unit,
) {
    val image = model.image ?: return
    val bitmap = remember(image) { image.asImageBitmap() }
    var zoom by remember(image) { mutableFloatStateOf(1f) }
    var pan by remember(image) { mutableStateOf(Offset.Zero) }
    var from by remember { mutableStateOf<Offset?>(null) }
    var to by remember { mutableStateOf<Offset?>(null) }
    val accent = MaterialTheme.colorScheme.primary

    // Where the picture sits inside the view.
    fun placement(width: Float, height: Float): Pair<Float, Offset> {
        val scale = minOf(width / image.width, height / image.height) * zoom
        return scale to Offset((width - image.width * scale) / 2, (height - image.height * scale) / 2) + pan
    }

    Canvas(
        modifier.clipToBounds().pointerInput(image, selecting) {
            awaitEachGesture {
                val down = awaitFirstDown()
                var moved = false
                var fingers = 1
                var last = down.position
                if (selecting) {
                    from = down.position
                    to = down.position
                }
                while (true) {
                    val event = awaitPointerEvent()
                    fingers = maxOf(fingers, event.changes.count { it.pressed })
                    val held = event.changes.firstOrNull { it.pressed }
                    if (held != null) last = held.position
                    if ((last - down.position).getDistance() > viewConfiguration.touchSlop) moved = true
                    if (selecting) {
                        to = last
                    } else if (fingers > 1 || moved) {
                        zoom = (zoom * event.calculateZoom()).coerceIn(1f, 6f)
                        pan = if (zoom == 1f) Offset.Zero else pan + event.calculatePan()
                    }
                    event.changes.forEach { if (it.positionChanged()) it.consume() }
                    if (event.changes.none { it.pressed }) break
                }
                val (scale, origin) = placement(size.width.toFloat(), size.height.toFloat())
                fun toImage(p: Offset) = Offset((p.x - origin.x) / scale, (p.y - origin.y) / scale)
                if (selecting) {
                    val a = toImage(down.position)
                    val b = toImage(last)
                    from = null
                    to = null
                    if (moved) {
                        onSelected(
                            Box(
                                minOf(a.x, b.x).toInt(), minOf(a.y, b.y).toInt(),
                                maxOf(a.x, b.x).toInt(), maxOf(a.y, b.y).toInt(),
                            ),
                        )
                    }
                } else if (!moved && fingers == 1) {
                    val p = toImage(down.position)
                    val index = model.entries.indexOfFirst {
                        p.x >= it.box.left && p.x <= it.box.right && p.y >= it.box.top && p.y <= it.box.bottom
                    }
                    if (index >= 0) onTap(index)
                }
            }
        },
    ) {
        val (scale, origin) = placement(size.width, size.height)
        drawImage(
            bitmap,
            dstOffset = IntOffset(origin.x.roundToInt(), origin.y.roundToInt()),
            dstSize = IntSize((image.width * scale).roundToInt(), (image.height * scale).roundToInt()),
        )
        val number = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            textSize = 12.dp.toPx()
            textAlign = Paint.Align.CENTER
        }
        model.entries.forEachIndexed { index, entry ->
            val at = origin + Offset(entry.box.left * scale, entry.box.top * scale)
            drawRect(accent, at, Size(entry.box.width * scale, entry.box.height * scale), style = Stroke(2.dp.toPx()))
            drawCircle(accent, 9.dp.toPx(), at)
            drawIntoCanvas { it.nativeCanvas.drawText("${index + 1}", at.x, at.y + 4.dp.toPx(), number) }
        }
        val a = from
        val b = to
        if (a != null && b != null) {
            drawRect(accent, Offset(minOf(a.x, b.x), minOf(a.y, b.y)), Size(kotlin.math.abs(b.x - a.x), kotlin.math.abs(b.y - a.y)), style = Stroke(3.dp.toPx()))
        }
    }
}
