package com.cscanner.app.data

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Offset

/**
 * A single scanned page.
 *
 * @param sourcePath absolute path of the raw capture (JPEG)
 * @param corners  4 crop points in normalized coordinates (0..1) on the source image,
 *                 ordered top-left, top-right, bottom-right, bottom-left
 * @param filter   which enhancement to apply when rendering
 * @param rotation extra rotation applied on top, in degrees (0/90/180/270)
 */
data class ScannedPage(
    val id: String,
    val sourcePath: String,
    val corners: List<Offset> = DEFAULT_CORNERS,
    val filter: PageFilter = PageFilter.ORIGINAL,
    val rotation: Int = 0,
) {
    companion object {
        val DEFAULT_CORNERS = listOf(
            Offset(0.08f, 0.08f),
            Offset(0.92f, 0.08f),
            Offset(0.92f, 0.92f),
            Offset(0.08f, 0.92f),
        )
    }
}

enum class PageFilter(val label: String) {
    ORIGINAL("Asli"),
    MAGIC("Magic Color"),
    GRAYSCALE("Abu-abu"),
    BLACK_WHITE("Hitam Putih"),
    ENHANCE("Tingkatkan"),
}

/** A document is an ordered collection of pages, saved as a single PDF. */
data class ScanDocument(
    val id: String,
    val name: String,
    val pages: List<ScannedPage>,
    val createdAt: Long,
)

/** In-memory pipeline state while a scan session is open. */
data class ScanSession(
    val pages: List<ScannedPage> = emptyList(),
    val editingIndex: Int? = null,
)

/** A rendered page bitmap plus its source dimensions, ready for preview. */
data class RenderedPage(
    val bitmap: Bitmap,
    val width: Int,
    val height: Int,
)
