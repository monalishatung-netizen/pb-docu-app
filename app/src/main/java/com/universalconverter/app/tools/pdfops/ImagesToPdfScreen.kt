package com.universalconverter.app.tools.pdfops

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.universalconverter.app.core.model.ToolMode
import com.universalconverter.app.core.ui.NoteText
import com.universalconverter.app.core.ui.StatusText
import com.universalconverter.app.core.ui.ToolScaffold
import com.universalconverter.app.core.util.FileUtils
import com.universalconverter.app.core.util.ImageResizer
import com.universalconverter.app.tools.pdf.JpegPdfWriter
import com.universalconverter.app.tools.pdf.PdfQuality
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max

private class ImageItem(val uri: Uri, val name: String)

@Composable
fun ImagesToPdfScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val items = remember { mutableStateListOf<ImageItem>() }
    var matchSize by remember { mutableStateOf(false) }
    var quality by remember { mutableStateOf(PdfQuality.STANDARD) }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        uris.forEach { items.add(ImageItem(it, FileUtils.displayName(context, it))) }
    }

    ToolScaffold(title = "Images → PDF", mode = ToolMode.OFFLINE, onBack = onBack) {
        Button(onClick = { picker.launch(arrayOf("image/*")) }, enabled = !busy) { Text("Add images") }

        items.forEachIndexed { pos, item ->
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("${pos + 1}. ${item.name}", style = MaterialTheme.typography.bodyLarge)
                    }
                    IconButton(enabled = pos > 0, onClick = { items.add(pos - 1, items.removeAt(pos)) }) { Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Move up") }
                    IconButton(enabled = pos < items.lastIndex, onClick = { items.add(pos + 1, items.removeAt(pos)) }) { Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Move down") }
                    IconButton(onClick = { items.removeAt(pos) }) { Icon(Icons.Default.Delete, contentDescription = "Remove") }
                }
            }
        }

        if (items.isNotEmpty()) {
            Text("Page size")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = !matchSize, onClick = { matchSize = false }, label = { Text("A4 pages") })
                FilterChip(selected = matchSize, onClick = { matchSize = true }, label = { Text("Match each image") })
            }
            Text("Quality")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PdfQuality.entries.forEach { q -> FilterChip(selected = q == quality, onClick = { quality = q }, label = { Text(q.label) }) }
            }
            Button(
                enabled = !busy,
                onClick = {
                    busy = true
                    status = "Building the PDF…"
                    val list = items.toList()
                    val match = matchSize
                    val q = quality
                    scope.launch {
                        val ok = withContext(Dispatchers.IO) {
                            runCatching {
                                val maxSide = when (q) { PdfQuality.LIGHT -> 1400; PdfQuality.STANDARD -> 2200; PdfQuality.HIGH -> 3200 }
                                FileUtils.saveToDownloads(context, "images_${FileUtils.timestamp()}.pdf", "application/pdf") { out ->
                                    JpegPdfWriter(context, q.jpeg).use { w ->
                                        for (it in list) {
                                            var bmp = FileUtils.loadBitmap(context, it.uri, maxSide) ?: continue
                                            if (bmp.hasAlpha()) bmp = ImageResizer.flattenOnWhite(bmp)
                                            val (pw, ph) = if (match) {
                                                val k = 842f / max(bmp.width, bmp.height)
                                                (bmp.width * k) to (bmp.height * k)
                                            } else if (bmp.width <= bmp.height) 595f to 842f else 842f to 595f
                                            w.addPage(bmp, pw, ph)
                                            bmp.recycle()
                                        }
                                        w.save(out)
                                    }
                                } != null
                            }.getOrDefault(false)
                        }
                        status = if (ok) "PDF saved to Downloads/UniversalConverter." else "Could not create the PDF."
                        busy = false
                    }
                }
            ) { Text("Create PDF") }
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        StatusText(status)
        NoteText("Pictures keep their shape and are centred on the page. Use the arrows to set the page order.")
    }
}
