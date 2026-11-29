package com.universalconverter.app.tools.pdfops

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.universalconverter.app.core.model.ToolMode
import com.universalconverter.app.core.ui.FormatSelector
import com.universalconverter.app.core.ui.LabeledSlider
import com.universalconverter.app.core.ui.NoteText
import com.universalconverter.app.core.ui.StatusText
import com.universalconverter.app.core.ui.ToolScaffold
import com.universalconverter.app.core.util.FileUtils
import com.universalconverter.app.core.util.OutFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private val wmColors = listOf("Gray" to 0xFF808080.toInt(), "Red" to 0xFFD32F2F.toInt(), "Blue" to 0xFF1976D2.toInt(), "Black" to 0xFF000000.toInt())
private val wmAngles = listOf(0f, 30f, 45f, 90f, -30f)

private fun watermarkImage(src: Bitmap, overlay: Bitmap, opacity: Float, angle: Float, widthFrac: Float, tile: Boolean): Bitmap {
    val out = src.copy(Bitmap.Config.ARGB_8888, true)
    val c = AndroidCanvas(out)
    val p = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply { alpha = (opacity * 255f).roundToInt() }
    val spots = if (tile) listOf(0.2f to 0.2f, 0.5f to 0.2f, 0.8f to 0.2f, 0.2f to 0.5f, 0.5f to 0.5f, 0.8f to 0.5f, 0.2f to 0.8f, 0.5f to 0.8f, 0.8f to 0.8f)
    else listOf(0.5f to 0.5f)
    val w = out.width * (if (tile) widthFrac * 0.5f else widthFrac)
    val h = w * overlay.height / overlay.width
    for ((fx, fy) in spots) {
        val cx = out.width * fx
        val cy = out.height * fy
        c.save()
        c.rotate(-angle, cx, cy)
        c.drawBitmap(overlay, null, RectF(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f), p)
        c.restore()
    }
    return out
}

@Composable
fun WatermarkScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var target by remember { mutableStateOf<Uri?>(null) }
    var targetName by remember { mutableStateOf("") }
    var isPdf by remember { mutableStateOf(true) }
    var logo by remember { mutableStateOf<Bitmap?>(null) }
    var useLogo by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf("CONFIDENTIAL") }
    var colorIdx by remember { mutableIntStateOf(0) }
    var angleIdx by remember { mutableIntStateOf(2) }
    var opacity by remember { mutableFloatStateOf(0.3f) }
    var sizeFrac by remember { mutableFloatStateOf(0.6f) }
    var tile by remember { mutableStateOf(false) }
    var format by remember { mutableStateOf(OutFormat.JPG) }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    val targetPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) {
            target = u
            targetName = FileUtils.displayName(context, u)
            isPdf = context.contentResolver.getType(u) == "application/pdf"
            status = ""
        }
    }
    val logoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { u ->
        if (u != null) {
            scope.launch {
                logo = withContext(Dispatchers.IO) { FileUtils.loadBitmap(context, u, 1200) }
                useLogo = logo != null
            }
        }
    }

    ToolScaffold(title = "Add Watermark (PDF or image)", mode = ToolMode.OFFLINE, onBack = onBack) {
        Button(onClick = { targetPicker.launch(arrayOf("application/pdf", "image/*")) }, enabled = !busy) {
            Text(if (target == null) "Choose a PDF or an image" else "Change file")
        }
        if (target != null) {
            Text("$targetName (${if (isPdf) "PDF" else "image"})")

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = !useLogo, onClick = { useLogo = false }, label = { Text("Text") })
                FilterChip(selected = useLogo, onClick = { if (logo != null) useLogo = true else logoPicker.launch("image/*") }, label = { Text("Logo / image") })
            }
            if (!useLogo) {
                OutlinedTextField(value = text, onValueChange = { text = it }, label = { Text("Watermark text (any language)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    wmColors.forEachIndexed { i, (n, _) -> FilterChip(selected = colorIdx == i, onClick = { colorIdx = i }, label = { Text(n) }) }
                }
            } else {
                OutlinedButton(onClick = { logoPicker.launch("image/*") }) { Text(if (logo == null) "Choose logo" else "Change logo") }
            }
            Text("Angle")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                wmAngles.forEachIndexed { i, a -> FilterChip(selected = angleIdx == i, onClick = { angleIdx = i }, label = { Text("${a.roundToInt()}°") }) }
            }
            LabeledSlider("Opacity: ${(opacity * 100).roundToInt()}%", opacity, 0.05f..0.9f, { opacity = it })
            LabeledSlider("Size: ${(sizeFrac * 100).roundToInt()}% of the width", sizeFrac, 0.2f..0.95f, { sizeFrac = it })
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = tile, onCheckedChange = { tile = it })
                Text("Repeat across the page (9 times)")
            }
            if (!isPdf) FormatSelector(selected = format, onSelect = { format = it }, options = listOf(OutFormat.JPG, OutFormat.PNG))

            Button(
                enabled = !busy && (useLogo && logo != null || !useLogo && text.isNotBlank()),
                onClick = {
                    val src = target ?: return@Button
                    busy = true
                    status = "Working…"
                    val overlay = if (useLogo) logo!! else OverlayBitmaps.text(text, wmColors[colorIdx].second, true)
                    val angle = wmAngles[angleIdx]
                    scope.launch {
                        val msg = withContext(Dispatchers.IO) {
                            runCatching {
                                if (isPdf) {
                                    val bytes = PdfOps.watermark(context, src, overlay, opacity, angle, sizeFrac, tile)
                                    val name = "watermarked_${FileUtils.timestamp()}.pdf"
                                    val ok = FileUtils.saveToDownloads(context, name, "application/pdf") { it.write(bytes) } != null
                                    if (ok) "Saved $name to Downloads/UniversalConverter." else "Save failed: ${FileUtils.lastError ?: "unknown error"}"
                                } else {
                                    val bmp = FileUtils.loadBitmap(context, src, 3000) ?: error("Could not load the image")
                                    val result = watermarkImage(bmp, overlay, opacity, angle, sizeFrac, tile)
                                    val name = "watermarked_${FileUtils.timestamp()}.${format.ext}"
                                    val ok = FileUtils.saveToDownloads(context, name, format.mime) { result.compress(format.compressFormat(), 92, it) } != null
                                    if (ok) "Saved $name to Downloads/UniversalConverter." else "Save failed: ${FileUtils.lastError ?: "unknown error"}"
                                }
                            }.getOrElse { "Failed: ${it.message}" }
                        }
                        status = msg
                        busy = false
                    }
                }
            ) { Text("Add watermark & Save") }
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        StatusText(status)
        NoteText("The watermark is drawn on top of the content. For a PDF it stays vector-based, so text in the file is not lost.")
    }
}
