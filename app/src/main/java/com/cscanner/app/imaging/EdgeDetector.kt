package com.cscanner.app.imaging

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Offset

/**
 * Lightweight edge/document detector.
 *
 * Strategy: downscale → luminance → Sobel gradient magnitude → pick the
 * strongest corner inside each quadrant, scored by gradient strength times
 * squared distance from the centre. That finds four independent corners, so a
 * tilted document yields a quad instead of an axis-aligned rectangle.
 * No OpenCV needed.
 */
object EdgeDetector {

    /** Returns 4 normalized corners, or null when detection is not confident. */
    fun detect(bitmap: Bitmap): List<Offset>? {
        val small = ImageProcessor.downscale(bitmap, 320)
        val w = small.width
        val h = small.height
        if (w < 16 || h < 16) return null

        val pixels = IntArray(w * h)
        small.getPixels(pixels, 0, w, 0, 0, w, h)

        val lum = FloatArray(w * h) { i ->
            val c = pixels[i]
            val r = (c shr 16 and 0xFF) * 0.299f
            val g = (c shr 8 and 0xFF) * 0.587f
            val b = (c and 0xFF) * 0.114f
            r + g + b
        }

        // Sobel magnitude
        val grad = FloatArray(w * h)
        var maxGrad = 0f
        for (y in 1 until h - 1) {
            for (x in 1 until w - 1) {
                fun p(dx: Int, dy: Int) = lum[(y + dy) * w + (x + dx)]
                val gx = (p(1, -1) + 2 * p(1, 0) + p(1, 1)) - (p(-1, -1) + 2 * p(-1, 0) + p(-1, 1))
                val gy = (p(-1, 1) + 2 * p(0, 1) + p(1, 1)) - (p(-1, -1) + 2 * p(0, -1) + p(1, -1))
                val mag = kotlin.math.hypot(gx, gy)
                grad[y * w + x] = mag
                if (mag > maxGrad) maxGrad = mag
            }
        }
        if (maxGrad <= 0f) return null

        // Cari satu sudut per kuadran: skor = gradien * jarak-kuadrat ke pusat.
        // Proyeksi baris/kolom hanya bisa menghasilkan persegi tegak-aligned,
        // sehingga dokumen yang difoto miring tidak pernah terdeteksi benar.
        // Faktor jarak membuat sisi lurus yang panjang kalah oleh titik sudut.
        val cx = w / 2f
        val cy = h / 2f
        val diag = (if (w > h) w else h).toFloat()
        val diag2 = diag * diag

        fun quadrantCorner(x0: Int, x1: Int, y0: Int, y1: Int): Offset? {
            var bestScore = 0f
            var bx = -1
            var by = -1
            for (y in y0.coerceAtLeast(1) until y1.coerceAtMost(h - 1)) {
                for (x in x0.coerceAtLeast(1) until x1.coerceAtMost(w - 1)) {
                    val g = grad[y * w + x]
                    if (g <= 0f) continue
                    val dx = x - cx
                    val dy = y - cy
                    val score = g * (dx * dx + dy * dy) / diag2
                    if (score > bestScore) {
                        bestScore = score
                        bx = x
                        by = y
                    }
                }
            }
            if (bx < 0) return null
            return Offset(bx.toFloat() / w, by.toFloat() / h)
        }

        val midX = w / 2
        val midY = h / 2
        val tl = quadrantCorner(0, midX, 0, midY) ?: return null
        val tr = quadrantCorner(midX, w, 0, midY) ?: return null
        val br = quadrantCorner(midX, w, midY, h) ?: return null
        val bl = quadrantCorner(0, midX, midY, h) ?: return null

        val quad = listOf(tl, tr, br, bl)

        // Tolak deteksi yang terlalu kecil atau tidak membentuk segi empat wajar.
        val spanX = (quad.maxOf { it.x } - quad.minOf { it.x })
        val spanY = (quad.maxOf { it.y } - quad.minOf { it.y })
        if (spanX < 0.25f || spanY < 0.25f) return null

        val pad = 0.01f
        return quad.map {
            Offset(it.x.coerceIn(pad, 1f - pad), it.y.coerceIn(pad, 1f - pad))
        }
    }
}
