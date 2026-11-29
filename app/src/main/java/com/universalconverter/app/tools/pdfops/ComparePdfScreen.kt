package com.universalconverter.app.tools.pdfops

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Button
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.universalconverter.app.core.model.ToolMode
import com.universalconverter.app.core.ui.NoteText
import com.universalconverter.app.core.ui.StatusText
import com.universalconverter.app.core.ui.ToolScaffold
import com.universalconverter.app.core.util.FileUtils
import com.universalconverter.app.tools.edit.PdfTextExtractor
import com.universalconverter.app.tools.pdf.PdfEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

private fun norm(s: String) = s.trim().replace(Regex("\\s+"), " ")

private fun textReport(context: Context, a: Uri, b: Uri): String {
    val la = PdfTextExtractor.load(context, a)
    val lb = PdfTextExtractor.load(context, b)
    val sb = StringBuilder()
    if (la.pageCount != lb.pageCount) sb.append("Page count differs: ${la.pageCount} vs ${lb.pageCount}\n\n")
    for (p in 0 until maxOf(la.pageCount, lb.pageCount)) {
        val ta = la.lines[p].orEmpty().map { norm(it.text) }
        val tb = lb.lines[p].orEmpty().map { norm(it.text) }
        val removed = ta.filter { it !in tb }
        val added = tb.filter { it !in ta }
        if (removed.isEmpty() && added.isEmpty()) continue
        sb.append("Page ${p + 1}\n")
        removed.forEach { sb.append("  − ").append(it).append('\n') }
        added.forEach { sb.append("  + ").append(it).append('\n') }
        sb.append('\n')
    }
    return if (sb.isEmpty()) "No text differences found." else sb.toString().trim()
}

private fun visualDiff(context: Context, a: Uri, b: Uri, page: Int): Pair<Bitmap, Float> {
    val k = 1.3f
    val ba = PdfEngine.renderPageBitmap(context, a, page, k)
    var bb = PdfEngine.renderPageBitmap(context, b, page, k)
    if (bb.width != ba.width || bb.height != ba.height) bb = Bitmap.createScaledBitmap(bb, ba.width, ba.height, true)
    val w = ba.width
    val h = ba.height
    val pa = IntArray(w * h)
    val pb = IntArray(w * h)
    ba.getPixels(pa, 0, w, 0, 0, w, h)
    bb.getPixels(pb, 0, w, 0, 0, w, h)
    var diff = 0
    val out = IntArray(w * h)
    for (i in pa.indices) {
        val d = abs(Color.red(pa[i]) - Color.red(pb[i])) + abs(Color.green(pa[i]) - Color.green(pb[i])) + abs(Color.blue(pa[i]) - Color.blue(pb[i]))
        if (d > 90) {
            out[i] = Color.rgb(230, 30, 30)
            diff++
        } else {
            val lum = 0.299f * Color.red(pa[i]) + 0.587f * Color.green(pa[i]) + 0.114f * Color.blue(pa[i])
            val g = (lum * 0.35f + 165f).toInt().coerceIn(0, 255)
            out[i] = Color.rgb(g, g, g)
        }
    }
    ba.recycle(); bb.recycle()
    return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888) to diff * 100f / (w * h)
}

@Composable
fun ComparePdfScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var a by remember { mutableStateOf<PickedPdf?>(null) }
    var b by remember { mutableStateOf<PickedPdf?>(null) }
    var report by remember { mutableStateOf("") }
    var page by remember { mutableIntStateOf(0) }
    var common by remember { mutableIntStateOf(0) }
    var diffBmp by remember { mutableStateOf<Bitmap?>(null) }
    var diffPct by remember { mutableFloatStateOf(0f) }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    fun pick(setter: (PickedPdf) -> Unit): (Uri?) -> Unit = { u ->
        if (u != null) {
            scope.launch {
                val n = withContext(Dispatchers.IO) { PdfOps.pageCountAny(context, u) }
                if (n <= 0) status = "Could not read that PDF." else {
                    setter(PickedPdf(u, FileUtils.displayName(context, u), n))
                    report = ""; diffBmp = null; status = ""
                }
            }
        }
    }
    val pickA = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument(), pick { a = it })
    val pickB = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument(), pick { b = it })

    fun showPage(p: Int) {
        val x = a ?: return
        val y = b ?: return
        scope.launch {
            busy = true
            val r = withContext(Dispatchers.Default) { runCatching { visualDiff(context, x.uri, y.uri, p) } }
            r.onSuccess { page = p; diffBmp = it.first; diffPct = it.second }.onFailure { status = "Visual compare failed: ${it.message}" }
            busy = false
        }
    }

    ToolScaffold(title = "Compare PDF", mode = ToolMode.OFFLINE, onBack = onBack) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { pickA.launch(arrayOf("application/pdf")) }, enabled = !busy) { Text(a?.name ?: "Original PDF") }
            OutlinedButton(onClick = { pickB.launch(arrayOf("application/pdf")) }, enabled = !busy) { Text(b?.name ?: "Changed PDF") }
        }
        val x = a
        val y = b
        if (x != null && y != null) {
            Button(
                enabled = !busy,
                onClick = {
                    busy = true
                    status = "Comparing…"
                    scope.launch {
                        val r = withContext(Dispatchers.IO) { runCatching { textReport(context, x.uri, y.uri) } }
                        r.onSuccess { report = it }.onFailure { report = "Text comparison failed: ${it.message}" }
                        common = minOf(x.pageCount, y.pageCount)
                        busy = false
                        showPage(0)
                        status = "Done."
                    }
                }
            ) { Text("Compare") }
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())

        val d = diffBmp
        if (d != null) {
            Text("Page ${page + 1} / $common — ${"%.2f".format(diffPct)}% of the page differs (red)")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(enabled = page > 0 && !busy, onClick = { showPage(page - 1) }) { Text("Previous") }
                OutlinedButton(enabled = page < common - 1 && !busy, onClick = { showPage(page + 1) }) { Text("Next") }
            }
            Image(bitmap = d.asImageBitmap(), contentDescription = "Differences", modifier = Modifier.fillMaxWidth().heightIn(max = 480.dp))
        }
        if (report.isNotBlank()) {
            OutlinedTextField(value = report, onValueChange = { report = it }, label = { Text("Text differences (− removed, + added)") }, minLines = 6, modifier = Modifier.fillMaxWidth())
            Button(onClick = {
                scope.launch {
                    val saved = withContext(Dispatchers.IO) {
                        FileUtils.saveToDownloads(context, "compare_${FileUtils.timestamp()}.txt", "text/plain") { it.write(report.toByteArray(Charsets.UTF_8)) }
                    }
                    status = if (saved != null) "Report saved to Downloads/UniversalConverter." else "Save failed: ${FileUtils.lastError ?: "unknown error"}"
                }
            }) { Text("Save report") }
        }
        StatusText(status)
        NoteText("Red marks show where the two pages look different. Small shifts of the whole page can show up as many differences.")
    }
}
