package com.universalconverter.app.tools.pdfops

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.universalconverter.app.core.model.ToolMode
import com.universalconverter.app.core.ui.NoteText
import com.universalconverter.app.core.ui.StatusText
import com.universalconverter.app.core.ui.ToolScaffold
import com.universalconverter.app.core.util.FileUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class PickedPdf(val uri: Uri, val name: String, val pageCount: Int)

/** Shared frame for single-PDF tools: pick a PDF, show options, run, save the result to Downloads. */
@Composable
fun PdfOpScreen(
    title: String,
    onBack: () -> Unit,
    actionLabel: String,
    filePrefix: String,
    note: String = "",
    options: @Composable ColumnScope.(PickedPdf) -> Unit,
    run: suspend (Context, PickedPdf) -> ByteArray
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pdf by remember { mutableStateOf<PickedPdf?>(null) }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                busy = true
                status = "Reading…"
                val r = withContext(Dispatchers.IO) {
                    runCatching { PickedPdf(uri, FileUtils.displayName(context, uri), PdfOps.pageCountAny(context, uri)) }
                }
                r.onSuccess { pdf = it; status = if (it.pageCount < 0) "This PDF looks locked or damaged." else "" }
                    .onFailure { status = "Could not read this PDF: ${it.message}" }
                busy = false
            }
        }
    }

    ToolScaffold(title = title, mode = ToolMode.OFFLINE, onBack = onBack) {
        Button(onClick = { picker.launch(arrayOf("application/pdf")) }, enabled = !busy) {
            Text(if (pdf == null) "Choose PDF" else "Change PDF")
        }
        val p = pdf
        if (p != null) {
            Text("${p.name} — ${if (p.pageCount >= 0) "${p.pageCount} page(s)" else "page count unknown"}")
            options(this, p)
            Button(
                enabled = !busy,
                onClick = {
                    busy = true
                    status = "Working…"
                    scope.launch {
                        val r = runCatching { run(context, p) }
                        r.onSuccess { bytes ->
                            val name = "${filePrefix}_${FileUtils.timestamp()}.pdf"
                            val saved = withContext(Dispatchers.IO) {
                                FileUtils.saveToDownloads(context, name, "application/pdf") { it.write(bytes) }
                            }
                            status = if (saved != null) "Saved $name to Downloads/UniversalConverter."
                            else "Save failed: ${FileUtils.lastError ?: "unknown error"}"
                        }.onFailure { status = "Failed: ${it.message}" }
                        busy = false
                    }
                }
            ) { Text(actionLabel) }
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        StatusText(status)
        if (note.isNotBlank()) NoteText(note)
    }
}
