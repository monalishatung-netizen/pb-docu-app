package com.universalconverter.app.tools.pdfops

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.universalconverter.app.core.model.ToolMode
import com.universalconverter.app.core.ui.NoteText
import com.universalconverter.app.core.ui.StatusText
import com.universalconverter.app.core.ui.ToolScaffold
import com.universalconverter.app.core.util.FileUtils
import com.universalconverter.app.tools.pdf.PdfEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private class PageItem(val index: Int, val thumb: Bitmap?)

@Composable
fun OrganizePdfScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var uri by remember { mutableStateOf<Uri?>(null) }
    var name by remember { mutableStateOf("") }
    val items = remember { mutableStateListOf<PageItem>() }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) {
            scope.launch {
                busy = true
                status = "Reading pages…"
                items.clear()
                val n = withContext(Dispatchers.IO) { PdfOps.pageCountAny(context, u) }
                if (n <= 0) {
                    status = "Could not read this PDF (locked or damaged?)."
                    busy = false
                    return@launch
                }
                uri = u
                name = FileUtils.displayName(context, u)
                for (i in 0 until minOf(n, 150)) {
                    val t = withContext(Dispatchers.IO) { runCatching { PdfEngine.renderPageBitmap(context, u, i, 0.22f) }.getOrNull() }
                    items.add(PageItem(i, t))
                }
                status = if (n > 150) "Showing the first 150 pages." else ""
                busy = false
            }
        }
    }

    ToolScaffold(title = "Organize PDF (reorder / remove pages)", mode = ToolMode.OFFLINE, onBack = onBack) {
        Button(onClick = { picker.launch(arrayOf("application/pdf")) }, enabled = !busy) {
            Text(if (uri == null) "Choose PDF" else "Change PDF")
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())

        if (items.isNotEmpty()) {
            Text("$name — ${items.size} page(s) in the new file")
            OutlinedButton(onClick = { items.reverse() }) { Text("Reverse the order") }

            items.forEachIndexed { pos, item ->
                Card(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        val t = item.thumb
                        if (t != null) Image(bitmap = t.asImageBitmap(), contentDescription = "Page ${item.index + 1}", modifier = Modifier.height(72.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Original page ${item.index + 1}", style = MaterialTheme.typography.bodyLarge)
                            Text("New position ${pos + 1}", style = MaterialTheme.typography.labelSmall)
                        }
                        IconButton(enabled = pos > 0, onClick = { items.add(pos - 1, items.removeAt(pos)) }) { Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Move up") }
                        IconButton(enabled = pos < items.lastIndex, onClick = { items.add(pos + 1, items.removeAt(pos)) }) { Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Move down") }
                        IconButton(onClick = { items.removeAt(pos) }) { Icon(Icons.Default.Delete, contentDescription = "Remove page") }
                    }
                }
            }

            Button(
                enabled = !busy,
                onClick = {
                    val src = uri ?: return@Button
                    busy = true
                    val order = items.map { it.index }
                    scope.launch {
                        val r = withContext(Dispatchers.IO) { runCatching { PdfOps.organize(context, src, order) } }
                        r.onSuccess { bytes ->
                            val file = "organized_${FileUtils.timestamp()}.pdf"
                            val saved = withContext(Dispatchers.IO) { FileUtils.saveToDownloads(context, file, "application/pdf") { it.write(bytes) } }
                            status = if (saved != null) "Saved $file to Downloads/UniversalConverter." else "Save failed: ${FileUtils.lastError ?: "unknown error"}"
                        }.onFailure { status = "Failed: ${it.message}" }
                        busy = false
                    }
                }
            ) { Text("Save new PDF") }
        }
        StatusText(status)
        NoteText("Delete a page to remove it, move pages with the arrows. The original file is not changed.")
    }
}
