package com.universalconverter.app.tools.image

import android.graphics.Bitmap
import android.graphics.Matrix
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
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

private fun editImage(src: Bitmap, rot: Int, flip: Boolean, l: Float, t: Float, r: Float, b: Float): Bitmap {
    var bmp = src
    if (rot != 0 || flip) {
        val m = Matrix()
        if (flip) m.postScale(-1f, 1f)
        m.postRotate(rot * 90f)
        bmp = Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
    }
    val x0 = (bmp.width * l).toInt().coerceIn(0, bmp.width - 2)
    val y0 = (bmp.height * t).toInt().coerceIn(0, bmp.height - 2)
    val x1 = (bmp.width * (1f - r)).toInt().coerceIn(x0 + 1, bmp.width)
    val y1 = (bmp.height * (1f - b)).toInt().coerceIn(y0 + 1, bmp.height)
    return Bitmap.createBitmap(bmp, x0, y0, x1 - x0, y1 - y0)
}

@Composable
fun ImageEditScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var source by remember { mutableStateOf<Bitmap?>(null) }
    var rot by remember { mutableIntStateOf(0) }
    var flip by remember { mutableStateOf(false) }
    var cl by remember { mutableFloatStateOf(0f) }
    var ct by remember { mutableFloatStateOf(0f) }
    var cr by remember { mutableFloatStateOf(0f) }
    var cb by remember { mutableFloatStateOf(0f) }
    var format by remember { mutableStateOf(OutFormat.JPG) }
    var status by remember { mutableStateOf("") }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch {
                val bmp = withContext(Dispatchers.IO) { FileUtils.loadBitmap(context, uri, 2000) }
                if (bmp == null) status = "Could not load this image." else {
                    source = bmp; rot = 0; flip = false; cl = 0f; ct = 0f; cr = 0f; cb = 0f; status = ""
                }
            }
        }
    }

    val src = source
    val result = remember(src, rot, flip, cl, ct, cr, cb) { src?.let { editImage(it, rot, flip, cl, ct, cr, cb) } }

    ToolScaffold(title = "Crop, Rotate & Flip Image", mode = ToolMode.OFFLINE, onBack = onBack) {
        Button(onClick = { picker.launch("image/*") }) { Text(if (src == null) "Choose image" else "Change image") }
        if (src != null && result != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { rot = (rot + 3) % 4 }) { Text("↶ 90°") }
                OutlinedButton(onClick = { rot = (rot + 1) % 4 }) { Text("↷ 90°") }
                OutlinedButton(onClick = { flip = !flip }) { Text("Flip") }
            }
            LabeledSlider("Crop left: ${(cl * 100).roundToInt()}%", cl, 0f..0.8f, { cl = it })
            LabeledSlider("Crop top: ${(ct * 100).roundToInt()}%", ct, 0f..0.8f, { ct = it })
            LabeledSlider("Crop right: ${(cr * 100).roundToInt()}%", cr, 0f..0.8f, { cr = it })
            LabeledSlider("Crop bottom: ${(cb * 100).roundToInt()}%", cb, 0f..0.8f, { cb = it })
            Text("${result.width} × ${result.height} px")
            Image(bitmap = result.asImageBitmap(), contentDescription = "Preview", modifier = Modifier.fillMaxWidth().heightIn(max = 380.dp))
            FormatSelector(selected = format, onSelect = { format = it })
            Button(onClick = {
                scope.launch {
                    val name = "edited_${FileUtils.timestamp()}.${format.ext}"
                    val saved = withContext(Dispatchers.IO) {
                        FileUtils.saveToDownloads(context, name, format.mime) { result.compress(format.compressFormat(), 92, it) }
                    }
                    status = if (saved != null) "Saved $name to Downloads/UniversalConverter." else "Save failed: ${FileUtils.lastError ?: "unknown error"}"
                }
            }) { Text("Save to Downloads") }
        }
        StatusText(status)
        NoteText("Use 'Image Resize' afterwards if the form needs an exact size in pixels or KB.")
    }
}
