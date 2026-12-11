package com.cscanner.app.pdf

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfDocument
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Builds multi-page PDFs from page images using only the platform's PdfDocument.
 * No third-party PDF library, no network.
 *
 * A4 at 72 dpi points = 595 x 842. Images are scaled to fit with margins preserved.
 */
object PdfBuilder {

    private const val PAGE_W = 595
    private const val PAGE_H = 842
    private const val MARGIN = 24

    /**
     * @param pages rendered page bitmaps (already cropped + filtered)
     * @param outputDir directory to write into
     * @param baseName file name without extension
     * @return the created PDF file
     */
    fun build(pages: List<Bitmap>, outputDir: File, baseName: String): File {
        require(pages.isNotEmpty()) { "Cannot build a PDF with no pages" }

        val doc = PdfDocument()
        pages.forEachIndexed { index, bmp ->
            val info = PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, index + 1).create()
            val page = doc.startPage(info)
            val canvas = page.canvas
            canvas.drawColor(Color.WHITE)

            val availW = PAGE_W - MARGIN * 2
            val availH = PAGE_H - MARGIN * 2
            val scale = minOf(
                availW.toFloat() / bmp.width,
                availH.toFloat() / bmp.height,
            )
            val drawW = bmp.width * scale
            val drawH = bmp.height * scale
            val left = (PAGE_W - drawW) / 2f
            val top = (PAGE_H - drawH) / 2f

            val dest = android.graphics.RectF(left, top, left + drawW, top + drawH)
            canvas.drawBitmap(bmp, null, dest, null)
            doc.finishPage(page)
        }

        val safeName = baseName.ifBlank { defaultName() }
        val outFile = uniqueFile(outputDir, safeName, "pdf")
        FileOutputStream(outFile).use { out ->
            doc.writeTo(out)
        }
        doc.close()
        return outFile
    }

    fun defaultName(): String {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        return "CScanner_$stamp"
    }

    private fun uniqueFile(dir: File, name: String, ext: String): File {
        var candidate = File(dir, "$name.$ext")
        var i = 1
        while (candidate.exists()) {
            candidate = File(dir, "$name ($i).$ext")
            i++
        }
        return candidate
    }
}
