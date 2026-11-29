package com.universalconverter.app.tools.pdfops

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.universalconverter.app.core.ui.LabeledSlider
import com.universalconverter.app.tools.pdf.PdfEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private fun mmToPt(mm: Float) = mm * 72f / 25.4f

// ------------------------------------------------------------------ Rotate
@Composable
fun RotatePdfScreen(onBack: () -> Unit) {
    var degrees by remember { mutableIntStateOf(90) }
    var pagesText by remember { mutableStateOf("") }
    PdfOpScreen(
        title = "Rotate PDF", onBack = onBack, actionLabel = "Rotate & Save", filePrefix = "rotated",
        note = "Leave the pages box empty to rotate every page.",
        options = { pdf ->
            Text("Rotate clockwise by")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(90, 180, 270).forEach { d ->
                    FilterChip(selected = degrees == d, onClick = { degrees = d }, label = { Text("$d°") })
                }
            }
            OutlinedTextField(
                value = pagesText,
                onValueChange = { v -> pagesText = v.filter { it.isDigit() || it == ',' || it == '-' || it == ' ' } },
                label = { Text("Pages (blank = all), e.g. 1-3,5") },
                singleLine = true, modifier = Modifier.fillMaxWidth()
            )
        },
        run = { ctx, pdf ->
            val pages = if (pagesText.isBlank()) null
            else PdfEngine.parsePageRanges(pagesText, maxOf(1, pdf.pageCount)).getOrElse { throw it }
            withContext(Dispatchers.IO) { PdfOps.rotate(ctx, pdf.uri, pages, degrees) }
        }
    )
}

// ------------------------------------------------------------------ Page numbers
@Composable
fun PageNumbersScreen(onBack: () -> Unit) {
    var position by remember { mutableIntStateOf(1) }
    var format by remember { mutableIntStateOf(1) }
    var startText by remember { mutableStateOf("1") }
    var size by remember { mutableFloatStateOf(11f) }
    var skipFirst by remember { mutableStateOf(false) }
    val positions = listOf("Bottom left", "Bottom centre", "Bottom right", "Top left", "Top centre", "Top right")
    val formats = listOf("1", "Page 1", "1 / N", "Page 1 of N")
    PdfOpScreen(
        title = "Add Page Numbers", onBack = onBack, actionLabel = "Add numbers & Save", filePrefix = "numbered",
        options = { _ ->
            Text("Position")
            positions.chunked(3).forEachIndexed { row, names ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    names.forEachIndexed { i, n ->
                        val idx = row * 3 + i
                        FilterChip(selected = position == idx, onClick = { position = idx }, label = { Text(n) })
                    }
                }
            }
            Text("Style")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                formats.forEachIndexed { i, n -> FilterChip(selected = format == i, onClick = { format = i }, label = { Text(n) }) }
            }
            OutlinedTextField(
                value = startText, onValueChange = { startText = it.filter { c -> c.isDigit() }.take(4) },
                label = { Text("Start number") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth()
            )
            LabeledSlider("Size: ${size.roundToInt()} pt", size, 8f..20f, { size = it })
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = skipFirst, onCheckedChange = { skipFirst = it })
                Text("Do not number the first page (cover)")
            }
        },
        run = { ctx, pdf ->
            val opts = NumberOptions(position, format, startText.toIntOrNull() ?: 1, size, skipFirst)
            withContext(Dispatchers.IO) { PdfOps.pageNumbers(ctx, pdf.uri, opts) }
        }
    )
}

// ------------------------------------------------------------------ Crop
@Composable
fun CropPdfScreen(onBack: () -> Unit) {
    var auto by remember { mutableStateOf(true) }
    var left by remember { mutableFloatStateOf(0f) }
    var top by remember { mutableFloatStateOf(0f) }
    var right by remember { mutableFloatStateOf(0f) }
    var bottom by remember { mutableFloatStateOf(0f) }
    PdfOpScreen(
        title = "Crop PDF", onBack = onBack, actionLabel = "Crop & Save", filePrefix = "cropped",
        note = "Cropping hides the outside area on every page; the content is not deleted.",
        options = { pdf ->
            val context = LocalContext.current
            var first by remember(pdf.uri) { mutableStateOf<Bitmap?>(null) }
            LaunchedEffect(pdf.uri) {
                first = withContext(Dispatchers.IO) { runCatching { PdfEngine.renderPageBitmap(context, pdf.uri, 0, 1f) }.getOrNull() }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = auto, onClick = { auto = true }, label = { Text("Auto-trim white margins") })
                FilterChip(selected = !auto, onClick = { auto = false }, label = { Text("Set margins (mm)") })
            }
            if (!auto) {
                LabeledSlider("Left: ${left.roundToInt()} mm", left, 0f..80f, { left = it })
                LabeledSlider("Top: ${top.roundToInt()} mm", top, 0f..80f, { top = it })
                LabeledSlider("Right: ${right.roundToInt()} mm", right, 0f..80f, { right = it })
                LabeledSlider("Bottom: ${bottom.roundToInt()} mm", bottom, 0f..80f, { bottom = it })
            }
            val bmp = first
            if (bmp != null) {
                val image = remember(bmp) { bmp.asImageBitmap() }
                Canvas(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp).aspectRatio(bmp.width.toFloat() / bmp.height)
                ) {
                    drawImage(image, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()))
                    if (!auto) {
                        val k = size.width / bmp.width
                        val dim = Color(0x99000000)
                        val l = mmToPt(left) * k; val t = mmToPt(top) * k; val r = mmToPt(right) * k; val b = mmToPt(bottom) * k
                        drawRect(dim, Offset(0f, 0f), Size(l, size.height))
                        drawRect(dim, Offset(size.width - r, 0f), Size(r, size.height))
                        drawRect(dim, Offset(l, 0f), Size(size.width - l - r, t))
                        drawRect(dim, Offset(l, size.height - b), Size(size.width - l - r, b))
                    }
                }
            }
        },
        run = { ctx, pdf ->
            withContext(Dispatchers.IO) {
                if (auto) PdfOps.cropAuto(ctx, pdf.uri, 8f)
                else PdfOps.cropMargins(ctx, pdf.uri, mmToPt(left), mmToPt(top), mmToPt(right), mmToPt(bottom))
            }
        }
    )
}

// ------------------------------------------------------------------ Protect / Unlock
@Composable
fun ProtectPdfScreen(onBack: () -> Unit) {
    var unlock by remember { mutableStateOf(false) }
    var userPw by remember { mutableStateOf("") }
    var ownerPw by remember { mutableStateOf("") }
    var openPw by remember { mutableStateOf("") }
    var allowPrint by remember { mutableStateOf(true) }
    var allowCopy by remember { mutableStateOf(true) }
    var allowEdit by remember { mutableStateOf(false) }
    PdfOpScreen(
        title = "Protect / Unlock PDF", onBack = onBack,
        actionLabel = "Go", filePrefix = "pdf",
        note = "Use Unlock only on files you own or have permission to open. Keep your password safe: a forgotten password cannot be recovered.",
        options = { _ ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = !unlock, onClick = { unlock = false }, label = { Text("Protect with password") })
                FilterChip(selected = unlock, onClick = { unlock = true }, label = { Text("Unlock") })
            }
            if (!unlock) {
                OutlinedTextField(
                    value = userPw, onValueChange = { userPw = it }, label = { Text("Password to open the PDF") },
                    singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = ownerPw, onValueChange = { ownerPw = it }, label = { Text("Owner password (to change permissions, optional)") },
                    singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth()
                )
                Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(checked = allowPrint, onCheckedChange = { allowPrint = it }); Text("Allow printing") }
                Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(checked = allowCopy, onCheckedChange = { allowCopy = it }); Text("Allow copying text") }
                Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(checked = allowEdit, onCheckedChange = { allowEdit = it }); Text("Allow editing") }
            } else {
                OutlinedTextField(
                    value = openPw, onValueChange = { openPw = it }, label = { Text("Password (blank if none)") },
                    singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth()
                )
            }
        },
        run = { ctx, pdf ->
            withContext(Dispatchers.IO) {
                if (unlock) PdfOps.unlock(ctx, pdf.uri, openPw)
                else {
                    require(userPw.isNotEmpty()) { "Enter a password first" }
                    PdfOps.protect(ctx, pdf.uri, userPw, ownerPw.ifEmpty { userPw + "#owner" }, allowPrint, allowCopy, allowEdit)
                }
            }
        }
    )
}

// ------------------------------------------------------------------ Repair
@Composable
fun RepairPdfScreen(onBack: () -> Unit) {
    PdfOpScreen(
        title = "Repair PDF", onBack = onBack, actionLabel = "Repair & Save", filePrefix = "repaired",
        note = "First the file structure is rebuilt (nothing is lost). If that is not possible, the readable pages are rescued as images.",
        options = { _ -> },
        run = { ctx, pdf -> withContext(Dispatchers.IO) { PdfOps.repair(ctx, pdf.uri) } }
    )
}
