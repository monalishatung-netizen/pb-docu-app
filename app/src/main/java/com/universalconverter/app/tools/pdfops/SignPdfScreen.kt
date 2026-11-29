package com.universalconverter.app.tools.pdfops

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.Path as AndroidPath
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.universalconverter.app.core.model.ToolMode
import com.universalconverter.app.core.ui.LabeledSlider
import com.universalconverter.app.core.ui.NoteText
import com.universalconverter.app.core.ui.StatusText
import com.universalconverter.app.core.ui.ToolScaffold
import com.universalconverter.app.core.util.FileUtils
import com.universalconverter.app.tools.image.SignatureProcessor
import com.universalconverter.app.tools.pdf.PdfEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private const val PREVIEW_SCALE = 1.5f

private fun strokesToBitmap(strokes: List<List<Offset>>): Bitmap? {
    val pts = strokes.flatten()
    if (pts.size < 2) return null
    val minX = pts.minOf { it.x }; val maxX = pts.maxOf { it.x }
    val minY = pts.minOf { it.y }; val maxY = pts.maxOf { it.y }
    val pad = 14f
    val w = max(20f, maxX - minX + 2 * pad)
    val h = max(20f, maxY - minY + 2 * pad)
    val k = 700f / w
    val bmp = Bitmap.createBitmap((w * k).toInt(), max(20, (h * k).toInt()), Bitmap.Config.ARGB_8888)
    val c = AndroidCanvas(bmp)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = 7f
        color = AndroidColor.rgb(20, 30, 110)
    }
    for (s in strokes) {
        if (s.size < 2) continue
        val path = AndroidPath()
        path.moveTo((s[0].x - minX + pad) * k, (s[0].y - minY + pad) * k)
        for (i in 1 until s.size) path.lineTo((s[i].x - minX + pad) * k, (s[i].y - minY + pad) * k)
        c.drawPath(path, paint)
    }
    return bmp
}

@Composable
fun SignPdfScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var pdfUri by remember { mutableStateOf<Uri?>(null) }
    var pdfName by remember { mutableStateOf("") }
    var pageCount by remember { mutableIntStateOf(0) }
    var pageIdx by remember { mutableIntStateOf(0) }
    var pageBmp by remember { mutableStateOf<Bitmap?>(null) }
    var sig by remember { mutableStateOf<Bitmap?>(null) }
    val strokes = remember { mutableStateListOf<List<Offset>>() }
    var current by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var xFrac by remember { mutableFloatStateOf(0.75f) }
    var yFrac by remember { mutableFloatStateOf(0.88f) }
    var widthPt by remember { mutableFloatStateOf(140f) }
    var allPages by remember { mutableStateOf(false) }
    var dateOn by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    val pdfPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) {
            scope.launch {
                val n = withContext(Dispatchers.IO) { PdfOps.pageCountAny(context, u) }
                if (n <= 0) status = "Could not read this PDF." else {
                    pdfUri = u; pdfName = FileUtils.displayName(context, u); pageCount = n; pageIdx = 0; status = ""
                }
            }
        }
    }
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { u ->
        if (u != null) {
            scope.launch {
                busy = true
                sig = withContext(Dispatchers.Default) {
                    FileUtils.loadBitmap(context, u, 1600)?.let { SignatureProcessor.process(it, 0f, 0f, 0f, 0f, 150, true) }
                }
                status = if (sig == null) "Could not load the signature image." else "Signature ready. Tap the page to place it."
                busy = false
            }
        }
    }

    LaunchedEffect(pdfUri, pageIdx) {
        val u = pdfUri ?: return@LaunchedEffect
        pageBmp = withContext(Dispatchers.IO) { runCatching { PdfEngine.renderPageBitmap(context, u, pageIdx, PREVIEW_SCALE) }.getOrNull() }
    }

    ToolScaffold(title = "Sign PDF", mode = ToolMode.OFFLINE, onBack = onBack) {
        Text("1 — your signature")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { imagePicker.launch("image/*") }) { Text("From a photo") }
            OutlinedButton(onClick = { strokes.clear() }, enabled = strokes.isNotEmpty()) { Text("Clear pad") }
        }
        Canvas(
            modifier = Modifier.fillMaxWidth().height(150.dp).background(Color.White).border(1.dp, Color.Gray)
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragStart = { current = listOf(it) },
                        onDrag = { change, _ -> change.consume(); current = current + change.position },
                        onDragEnd = { if (current.size > 1) strokes.add(current); current = emptyList() },
                        onDragCancel = { current = emptyList() }
                    )
                }
        ) {
            for (s in strokes.toList() + listOf(current)) {
                if (s.size < 2) continue
                val path = Path().apply { moveTo(s[0].x, s[0].y); for (i in 1 until s.size) lineTo(s[i].x, s[i].y) }
                drawPath(path, Color(0xFF141E6E), style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
        Button(enabled = strokes.isNotEmpty(), onClick = {
            sig = strokesToBitmap(strokes.toList())
            status = "Signature ready. Tap the page to place it."
        }) { Text("Use the drawn signature") }

        Text("2 — the PDF")
        Button(onClick = { pdfPicker.launch(arrayOf("application/pdf")) }, enabled = !busy) { Text(if (pdfUri == null) "Choose PDF" else "Change PDF") }

        val bmp = pageBmp
        val s = sig
        if (pdfUri != null && bmp != null) {
            Text("$pdfName — page ${pageIdx + 1} / $pageCount")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(enabled = pageIdx > 0, onClick = { pageIdx-- }) { Text("Previous") }
                OutlinedButton(enabled = pageIdx < pageCount - 1, onClick = { pageIdx++ }) { Text("Next") }
            }
            val image = remember(bmp) { bmp.asImageBitmap() }
            val sigImage = remember(s) { s?.asImageBitmap() }
            val pageWidthPt = bmp.width / PREVIEW_SCALE
            Canvas(
                modifier = Modifier.fillMaxWidth().aspectRatio(bmp.width.toFloat() / bmp.height)
                    .pointerInput(bmp) {
                        detectTapGestures { p -> xFrac = (p.x / size.width).coerceIn(0f, 1f); yFrac = (p.y / size.height).coerceIn(0f, 1f) }
                    }
            ) {
                drawImage(image, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()))
                if (s != null && sigImage != null) {
                    val w = widthPt / pageWidthPt * size.width
                    val h = w * s.height / s.width
                    val x = xFrac * size.width - w / 2f
                    val y = yFrac * size.height - h / 2f
                    drawImage(sigImage, dstOffset = IntOffset(x.roundToInt(), y.roundToInt()), dstSize = IntSize(w.roundToInt(), max(1, h.roundToInt())))
                    drawRect(Color(0xFF1E88E5), Offset(x, y), Size(w, h), style = Stroke(1.5.dp.toPx()))
                }
            }
            LabeledSlider("Signature width: ${widthPt.roundToInt()} pt", widthPt, 50f..300f, { widthPt = it })
            Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(checked = allPages, onCheckedChange = { allPages = it }); Text("Put it on every page (initials)") }
            Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(checked = dateOn, onCheckedChange = { dateOn = it }); Text("Add today's date under it") }

            Button(
                enabled = !busy && s != null,
                onClick = {
                    val src = pdfUri ?: return@Button
                    busy = true
                    status = "Working…"
                    scope.launch {
                        val date = if (dateOn) SimpleDateFormat("dd MMM yyyy", Locale.US).format(Date()) else null
                        val r = withContext(Dispatchers.IO) {
                            runCatching { PdfOps.stamp(context, src, s!!, if (allPages) null else pageIdx, xFrac, yFrac, widthPt, date) }
                        }
                        r.onSuccess { bytes ->
                            val name = "signed_${FileUtils.timestamp()}.pdf"
                            val saved = withContext(Dispatchers.IO) { FileUtils.saveToDownloads(context, name, "application/pdf") { it.write(bytes) } }
                            status = if (saved != null) "Saved $name to Downloads/UniversalConverter." else "Save failed: ${FileUtils.lastError ?: "unknown error"}"
                        }.onFailure { status = "Failed: ${it.message}" }
                        busy = false
                    }
                }
            ) { Text("Place signature & Save") }
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        StatusText(status)
        NoteText("This adds the picture of your signature. It is not a certified digital signature.")
    }
}
