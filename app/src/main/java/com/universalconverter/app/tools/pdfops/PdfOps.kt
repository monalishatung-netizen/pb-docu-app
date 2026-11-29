package com.universalconverter.app.tools.pdfops

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import com.tom_roush.pdfbox.util.Matrix
import com.universalconverter.app.tools.pdf.JpegPdfWriter
import com.universalconverter.app.tools.pdf.PdfEngine
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlin.math.max
import kotlin.math.min

class NumberOptions(
    val position: Int,   // 0 BL, 1 BC, 2 BR, 3 TL, 4 TC, 5 TR
    val format: Int,     // 0 "1", 1 "Page 1", 2 "1 / N", 3 "Page 1 of N"
    val start: Int,
    val size: Float,
    val skipFirst: Boolean
)

/** Vector PDF operations on top of PDFBox (text, links and quality are preserved). */
object PdfOps {

    fun open(context: Context, uri: Uri, password: String? = null): PDDocument {
        PDFBoxResourceLoader.init(context.applicationContext)
        val input = context.contentResolver.openInputStream(uri) ?: throw IOException("Cannot open the file")
        return input.use { if (password == null) PDDocument.load(it) else PDDocument.load(it, password) }
    }

    private fun bytes(doc: PDDocument): ByteArray {
        val bos = ByteArrayOutputStream()
        doc.save(bos)
        return bos.toByteArray()
    }

    /** Page count with whatever works; -1 when the file is locked or unreadable. */
    fun pageCountAny(context: Context, uri: Uri): Int =
        runCatching { PdfEngine.pageCount(context, uri) }.getOrNull()
            ?: runCatching { open(context, uri).use { it.numberOfPages } }.getOrNull()
            ?: -1

    fun rotate(context: Context, uri: Uri, pages: List<Int>?, degrees: Int): ByteArray =
        open(context, uri).use { doc ->
            val idx = pages ?: (0 until doc.numberOfPages).toList()
            for (i in idx) {
                val p = doc.getPage(i)
                p.rotation = ((p.rotation + degrees) % 360 + 360) % 360
            }
            bytes(doc)
        }

    /** New document with the given pages (zero-based) in the given order. Leaving a page out removes it. */
    fun organize(context: Context, uri: Uri, order: List<Int>): ByteArray =
        open(context, uri).use { src ->
            val dst = PDDocument()
            try {
                for (i in order) dst.importPage(src.getPage(i))
                bytes(dst)
            } finally {
                dst.close()
            }
        }

    fun pageNumbers(context: Context, uri: Uri, o: NumberOptions): ByteArray =
        open(context, uri).use { doc ->
            val font = PDType1Font.HELVETICA
            val n = doc.numberOfPages
            for (i in 0 until n) {
                if (o.skipFirst && i == 0) continue
                val num = o.start + i - (if (o.skipFirst) 1 else 0)
                val total = o.start + n - 1 - (if (o.skipFirst) 1 else 0)
                val label = when (o.format) {
                    1 -> "Page $num"
                    2 -> "$num / $total"
                    3 -> "Page $num of $total"
                    else -> "$num"
                }
                val page = doc.getPage(i)
                val b = page.cropBox
                val w = font.getStringWidth(label) / 1000f * o.size
                val margin = 28f
                val x = when (o.position % 3) {
                    0 -> b.lowerLeftX + margin
                    1 -> b.lowerLeftX + (b.width - w) / 2f
                    else -> b.upperRightX - margin - w
                }
                val y = if (o.position < 3) b.lowerLeftY + margin else b.upperRightY - margin - o.size
                PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                    cs.beginText()
                    cs.setFont(font, o.size)
                    cs.setNonStrokingColor(0f, 0f, 0f)
                    cs.newLineAtOffset(x, y)
                    cs.showText(label)
                    cs.endText()
                }
            }
            bytes(doc)
        }

    /** Draws [overlay] (any bitmap, e.g. rendered text) over the chosen pages with transparency. */
    fun watermark(
        context: Context, uri: Uri, overlay: Bitmap,
        opacity: Float, angle: Float, widthFraction: Float, tile: Boolean
    ): ByteArray = open(context, uri).use { doc ->
        val img = LosslessFactory.createFromImage(doc, overlay)
        val gs = PDExtendedGraphicsState()
        gs.setNonStrokingAlphaConstant(opacity)
        val spots = if (tile) listOf(0.2f to 0.2f, 0.5f to 0.2f, 0.8f to 0.2f, 0.2f to 0.5f, 0.5f to 0.5f, 0.8f to 0.5f, 0.2f to 0.8f, 0.5f to 0.8f, 0.8f to 0.8f)
        else listOf(0.5f to 0.5f)
        for (i in 0 until doc.numberOfPages) {
            val page = doc.getPage(i)
            val b = page.cropBox
            val w = b.width * (if (tile) widthFraction * 0.5f else widthFraction)
            val h = w * overlay.height / overlay.width
            PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                for ((fx, fy) in spots) {
                    val cx = b.lowerLeftX + b.width * fx
                    val cy = b.lowerLeftY + b.height * (1f - fy)
                    cs.saveGraphicsState()
                    cs.setGraphicsStateParameters(gs)
                    cs.transform(Matrix.getRotateInstance(Math.toRadians(angle.toDouble()), cx, cy))
                    cs.drawImage(img, -w / 2f, -h / 2f, w, h)
                    cs.restoreGraphicsState()
                }
            }
        }
        bytes(doc)
    }

    /** Margins in points. */
    fun cropMargins(context: Context, uri: Uri, left: Float, top: Float, right: Float, bottom: Float): ByteArray =
        open(context, uri).use { doc ->
            for (i in 0 until doc.numberOfPages) {
                val page = doc.getPage(i)
                val b = page.cropBox
                val w = max(36f, b.width - left - right)
                val h = max(36f, b.height - top - bottom)
                page.cropBox = PDRectangle(b.lowerLeftX + left, b.lowerLeftY + bottom, w, h)
            }
            bytes(doc)
        }

    /** Trims the white border of every page. */
    fun cropAuto(context: Context, uri: Uri, paddingPt: Float): ByteArray =
        open(context, uri).use { doc ->
            for (i in 0 until doc.numberOfPages) {
                val page = doc.getPage(i)
                val b = page.cropBox
                val bmp = PdfEngine.renderPageBitmap(context, uri, i, 1f)
                val w = bmp.width
                val h = bmp.height
                val px = IntArray(w * h)
                bmp.getPixels(px, 0, w, 0, 0, w, h)
                var minX = w; var minY = h; var maxX = -1; var maxY = -1
                for (y in 0 until h) for (x in 0 until w) {
                    val p = px[y * w + x]
                    val lum = 0.299f * Color.red(p) + 0.587f * Color.green(p) + 0.114f * Color.blue(p)
                    if (lum < 245f) {
                        if (x < minX) minX = x
                        if (x > maxX) maxX = x
                        if (y < minY) minY = y
                        if (y > maxY) maxY = y
                    }
                }
                bmp.recycle()
                if (maxX < minX || maxY < minY) continue
                val l = max(0f, minX - paddingPt)
                val t = max(0f, minY - paddingPt)
                val r = min(w.toFloat(), maxX + 1 + paddingPt)
                val btm = min(h.toFloat(), maxY + 1 + paddingPt)
                page.cropBox = PDRectangle(b.lowerLeftX + l, b.lowerLeftY + (h - btm), r - l, btm - t)
            }
            bytes(doc)
        }

    fun protect(
        context: Context, uri: Uri, userPassword: String, ownerPassword: String,
        allowPrint: Boolean, allowCopy: Boolean, allowEdit: Boolean
    ): ByteArray = open(context, uri).use { doc ->
        val perm = AccessPermission()
        perm.setCanPrint(allowPrint)
        perm.setCanExtractContent(allowCopy)
        perm.setCanModify(allowEdit)
        val policy = StandardProtectionPolicy(ownerPassword, userPassword, perm)
        policy.setEncryptionKeyLength(128)
        policy.setPreferAES(true)
        doc.protect(policy)
        bytes(doc)
    }

    fun unlock(context: Context, uri: Uri, password: String): ByteArray =
        open(context, uri, password).use { doc ->
            doc.setAllSecurityToBeRemoved(true)
            bytes(doc)
        }

    /** Visual signature: an image (with transparent background) placed on one page or all pages. */
    fun stamp(
        context: Context, uri: Uri, sig: Bitmap, page: Int?, xFrac: Float, yFrac: Float,
        widthPt: Float, dateText: String?
    ): ByteArray = open(context, uri).use { doc ->
        val img = LosslessFactory.createFromImage(doc, sig)
        val h = widthPt * sig.height / sig.width
        val targets = if (page == null) (0 until doc.numberOfPages).toList() else listOf(page)
        for (i in targets) {
            val p = doc.getPage(i)
            val b = p.cropBox
            val x = b.lowerLeftX + xFrac * b.width - widthPt / 2f
            val y = b.lowerLeftY + b.height - yFrac * b.height - h / 2f
            PDPageContentStream(doc, p, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                cs.drawImage(img, x, y, widthPt, h)
                if (dateText != null) {
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA, 9f)
                    cs.setNonStrokingColor(0f, 0f, 0f)
                    cs.newLineAtOffset(x, y - 11f)
                    cs.showText(dateText)
                    cs.endText()
                }
            }
        }
        bytes(doc)
    }

    /** Rebuilds the file structure; if that fails, rescues the pages as images. */
    fun repair(context: Context, uri: Uri): ByteArray {
        val rebuilt = runCatching { open(context, uri).use { bytes(it) } }
        if (rebuilt.isSuccess) return rebuilt.getOrThrow()

        val bos = ByteArrayOutputStream()
        val n = PdfEngine.pageCount(context, uri)
        JpegPdfWriter(context, 0.85f).use { w ->
            for (i in 0 until n) {
                val bmp = PdfEngine.renderPageBitmap(context, uri, i, 1.8f)
                w.addPage(bmp, bmp.width / 1.8f, bmp.height / 1.8f)
                bmp.recycle()
            }
            w.save(bos)
        }
        return bos.toByteArray()
    }
}

object OverlayBitmaps {
    /** Text as a transparent bitmap (works for every script the phone can draw). */
    fun text(text: String, color: Int, bold: Boolean): Bitmap {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            textSize = 220f
            this.color = color
            typeface = android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, if (bold) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
        }
        val fm = paint.fontMetrics
        val w = max(40f, paint.measureText(text)).toInt() + 40
        val h = (fm.descent - fm.ascent).toInt() + 40
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        Canvas(bmp).drawText(text, 20f, 20f - fm.ascent, paint)
        return bmp
    }
}
