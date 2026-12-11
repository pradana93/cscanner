package com.cscanner.app.imaging

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Offset

/**
 * Lightweight edge/document detector.
 *
 * Strategy: downscale → convert to luminance → Sobel gradient magnitude →
 * project gradients onto the four image edges to find the strongest border lines.
 * That gives a decent auto-crop box without shipping OpenCV.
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

        // Sum gradient energy along rows/columns to find document borders.
        val colEnergy = FloatArray(w)
        val rowEnergy = FloatArray(h)
        for (y in 1 until h - 1) for (x in 1 until w - 1) {
            val g = grad[y * w + x]
            colEnergy[x] += g
            rowEnergy[y] += g
        }

        val left = strongestPeak(colEnergy, 0.05f, 0.40f) ?: return null
        val right = strongestPeak(colEnergy, 0.60f, 0.95f) ?: return null
        val top = strongestPeak(rowEnergy, 0.05f, 0.40f) ?: return null
        val bottom = strongestPeak(rowEnergy, 0.60f, 0.95f) ?: return null

        if (right - left < w * 0.25f || bottom - top < h * 0.25f) return null

        val pad = 0.01f
        return listOf(
            Offset((left / w).coerceIn(pad, 1f - pad), (top / h).coerceIn(pad, 1f - pad)),
            Offset((right / w).coerceIn(pad, 1f - pad), (top / h).coerceIn(pad, 1f - pad)),
            Offset((right / w).coerceIn(pad, 1f - pad), (bottom / h).coerceIn(pad, 1f - pad)),
            Offset((left / w).coerceIn(pad, 1f - pad), (bottom / h).coerceIn(pad, 1f - pad)),
        )
    }

    /** Finds the index of the maximum energy within [from, to] (normalized range). */
    private fun strongestPeak(energy: FloatArray, from: Float, to: Float): Float? {
        val n = energy.size
        val start = (from * n).toInt().coerceIn(0, n - 1)
        val end = (to * n).toInt().coerceIn(0, n - 1)
        if (end <= start) return null
        var bestIdx = start
        var best = energy[start]
        for (i in start..end) {
            if (energy[i] > best) {
                best = energy[i]
                bestIdx = i
            }
        }
        return if (best <= 0f) null else bestIdx.toFloat()
    }
}
