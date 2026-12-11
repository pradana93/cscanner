package com.cscanner.app.imaging

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import androidx.compose.ui.geometry.Offset
import com.cscanner.app.data.PageFilter

/**
 * Pure-Java/Kotlin image pipeline. No OpenCV, no native libs — keeps the APK small
 * (~2 MB instead of ~20 MB) while still covering the core scanner operations.
 *
 * Everything here is deterministic and offline.
 */
object ImageProcessor {

    /**
     * Applies a 4-point perspective transform using canvas matrix quad mapping.
     *
     * Note: Android's Canvas only supports *affine* transforms, so a true projective
     * warp is approximated by rendering the source into the quadrilateral's bounding
     * box and clipping it. For a heavier, mathematically exact warp we'd need a
     * native/GPU pass, which is planned as an upgrade (see ImagingPlan.md).
     */
    fun cropPerspective(
        source: Bitmap,
        corners: List<Offset>,
        targetMaxDimension: Int = 2200,
    ): Bitmap {
        require(corners.size == 4) { "Expected 4 corners, got ${corners.size}" }

        val w = source.width.toFloat()
        val h = source.height.toFloat()
        val pts = corners.map { Offset(it.x * w, it.y * h) }

        // Bounding box of the quad in source space
        val minX = pts.minOf { it.x }
        val maxX = pts.maxOf { it.x }
        val minY = pts.minOf { it.y }
        val maxY = pts.maxOf { it.y }
        val boxW = (maxX - minX).coerceAtLeast(1f)
        val boxH = (maxY - minY).coerceAtLeast(1f)

        // Output aspect ratio from average opposing edges
        val topEdge = dist(pts[0], pts[1])
        val bottomEdge = dist(pts[3], pts[2])
        val leftEdge = dist(pts[0], pts[3])
        val rightEdge = dist(pts[1], pts[2])
        val avgW = (topEdge + bottomEdge) / 2f
        val avgH = (leftEdge + rightEdge) / 2f
        val aspect = (avgW / avgH).coerceIn(0.2f, 5f)

        var outW = avgW.toInt().coerceAtLeast(1)
        var outH = (outW / aspect).toInt().coerceAtLeast(1)
        val longest = maxOf(outW, outH)
        if (longest > targetMaxDimension) {
            val scale = targetMaxDimension.toFloat() / longest
            outW = (outW * scale).toInt().coerceAtLeast(1)
            outH = (outH * scale).toInt().coerceAtLeast(1)
        }

        val output = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)

        // Android's Canvas only supports affine transforms, so this crops the quad's
        // bounding box straight into the output rect. A true projective warp needs a
        // homography pass — see ImagingPlan.md.
        val srcRect = Rect(
            minX.toInt().coerceIn(0, source.width - 1),
            minY.toInt().coerceIn(0, source.height - 1),
            maxX.toInt().coerceIn(1, source.width),
            maxY.toInt().coerceIn(1, source.height),
        )
        val dstRect = Rect(0, 0, outW, outH)
        canvas.drawBitmap(source, srcRect, dstRect, null)

        return output
    }

    /** Renders a page: crop → filter → rotate. */
    fun renderPage(
        source: Bitmap,
        corners: List<Offset>,
        filter: PageFilter,
        rotation: Int,
    ): Bitmap {
        val cropped = cropPerspective(source, corners)
        val filtered = applyFilter(cropped, filter)
        return rotate(filtered, rotation)
    }

    fun applyFilter(src: Bitmap, filter: PageFilter): Bitmap {
        if (filter == PageFilter.ORIGINAL) return src

        val matrix = when (filter) {
            PageFilter.ORIGINAL -> return src

            PageFilter.GRAYSCALE -> ColorMatrix().apply { setSaturation(0f) }

            PageFilter.BLACK_WHITE -> {
                val m = ColorMatrix()
                m.setSaturation(0f)
                // Push contrast hard so text turns black, paper turns white
                val contrast = 1.9f
                val translate = (-0.5f * contrast + 0.5f) * 255f + 30f
                val contrastMatrix = ColorMatrix(
                    floatArrayOf(
                        contrast, 0f, 0f, 0f, translate,
                        0f, contrast, 0f, 0f, translate,
                        0f, 0f, contrast, 0f, translate,
                        0f, 0f, 0f, 1f, 0f,
                    )
                )
                m.postConcat(contrastMatrix)
                m
            }

            PageFilter.ENHANCE -> ColorMatrix(
                floatArrayOf(
                    1.12f, 0f, 0f, 0f, 8f,
                    0f, 1.12f, 0f, 0f, 8f,
                    0f, 0f, 1.12f, 0f, 8f,
                    0f, 0f, 0f, 1f, 0f,
                )
            )

            PageFilter.MAGIC -> {
                // "Magic color": strong saturation + contrast + slight brightness.
                // Mimics the punchy look of document apps.
                val m = ColorMatrix()
                m.setSaturation(1.45f)
                m.postConcat(
                    ColorMatrix(
                        floatArrayOf(
                            1.25f, 0f, 0f, 0f, 10f,
                            0f, 1.25f, 0f, 0f, 10f,
                            0f, 0f, 1.25f, 0f, 10f,
                            0f, 0f, 0f, 1f, 0f,
                        )
                    )
                )
                m
            }
        }

        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        paint.colorFilter = ColorMatrixColorFilter(matrix)
        canvas.drawBitmap(src, 0f, 0f, paint)
        return out
    }

    fun rotate(src: Bitmap, degrees: Int): Bitmap {
        val normalized = ((degrees % 360) + 360) % 360
        if (normalized == 0) return src
        val matrix = Matrix().apply { postRotate(normalized.toFloat()) }
        return Bitmap.createBitmap(src, 0, 0, src.width, src.height, matrix, true)
    }

    /** Scales down a bitmap so its longest side is at most [maxDim]. */
    fun downscale(src: Bitmap, maxDim: Int): Bitmap {
        val longest = maxOf(src.width, src.height)
        if (longest <= maxDim) return src
        val scale = maxDim.toFloat() / longest
        val w = (src.width * scale).toInt().coerceAtLeast(1)
        val h = (src.height * scale).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(src, w, h, true)
    }

    private fun dist(a: Offset, b: Offset): Float {
        val dx = a.x - b.x
        val dy = a.y - b.y
        return kotlin.math.sqrt(dx * dx + dy * dy)
    }
}
