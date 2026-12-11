package com.cscanner.app.ui.screen

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.RotateLeft
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.cscanner.app.data.PageFilter
import com.cscanner.app.data.ScannedPage

/**
 * Editor: 4 draggable crop corners over the source image + filter strip.
 *
 * Dragging is done in normalized (0..1) space so it is resolution independent.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(
    source: Bitmap?,
    page: ScannedPage?,
    preview: Bitmap?,
    showCrop: Boolean,
    onCornersChange: (List<Offset>) -> Unit,
    onFilterChange: (PageFilter) -> Unit,
    onRotate: () -> Unit,
    onAutoDetect: () -> Unit,
    onToggleMode: () -> Unit,
    onDone: () -> Unit,
    onBack: () -> Unit,
) {
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (showCrop) "Sesuaikan Sudut" else "Filter") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Kembali")
                    }
                },
                actions = {
                    TextButton(onClick = onDone) {
                        Icon(Icons.Default.Check, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text("Selesai")
                    }
                },
            )
        },
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.surface) {
                Column(modifier = Modifier.navigationBarsPadding()) {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        itemsIndexed(PageFilter.entries) { _, filter ->
                            FilterChip(
                                selected = (page?.filter ?: PageFilter.ORIGINAL) == filter,
                                onClick = { onFilterChange(filter) },
                                label = { Text(filter.label) },
                            )
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(onClick = onRotate, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Default.RotateLeft, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Putar")
                        }
                        OutlinedButton(onClick = onAutoDetect, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Default.AutoFixHigh, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Deteksi")
                        }
                        Button(onClick = onToggleMode, modifier = Modifier.weight(1f)) {
                            Text(if (showCrop) "Filter" else "Crop")
                        }
                    }
                }
            }
        },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(Color.Black),
            contentAlignment = Alignment.Center,
        ) {
            val shown: Bitmap? = if (showCrop) source else (preview ?: source)
            if (shown == null) {
                CircularProgressIndicator(color = Color.White)
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp)
                        .onSizeChanged { canvasSize = it },
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        bitmap = shown.asImageBitmap(),
                        contentDescription = "Halaman",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize(),
                    )

                    if (showCrop && page != null && canvasSize != IntSize.Zero) {
                        CropOverlay(
                            corners = page.corners,
                            bitmap = shown,
                            onCornersChange = onCornersChange,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CropOverlay(
    corners: List<Offset>,
    bitmap: Bitmap,
    onCornersChange: (List<Offset>) -> Unit,
) {
    var dragging by remember { mutableStateOf(-1) }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val boxW = constraints.maxWidth.toFloat()
        val boxH = constraints.maxHeight.toFloat()
        val bmpAspect = bitmap.width.toFloat() / bitmap.height
        val boxAspect = boxW / boxH

        // Image is drawn with ContentScale.Fit — compute its displayed rect
        val dispW: Float
        val dispH: Float
        if (bmpAspect > boxAspect) {
            dispW = boxW
            dispH = boxW / bmpAspect
        } else {
            dispH = boxH
            dispW = boxH * bmpAspect
        }
        val offX = (boxW - dispW) / 2f
        val offY = (boxH - dispH) / 2f

        val handleRadius = 18.dp

        fun toScreen(p: Offset) = Offset(offX + p.x * dispW, offY + p.y * dispH)

        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(dispW, dispH, corners) {
                    detectDragGestures(
                        onDragStart = { pos ->
                            // pick nearest handle
                            var best = -1
                            var bestDist = Float.MAX_VALUE
                            corners.forEachIndexed { i, c ->
                                val s = toScreen(c)
                                val d = (s - pos).getDistance()
                                if (d < bestDist) {
                                    bestDist = d
                                    best = i
                                }
                            }
                            dragging = if (bestDist < 120f) best else -1
                        },
                        onDragEnd = { dragging = -1 },
                        onDragCancel = { dragging = -1 },
                        onDrag = { change, dragAmount ->
                            if (dragging >= 0) {
                                change.consume()
                                val cur = corners[dragging]
                                val screen = toScreen(cur) + dragAmount
                                val normX = ((screen.x - offX) / dispW).coerceIn(0f, 1f)
                                val normY = ((screen.y - offY) / dispH).coerceIn(0f, 1f)
                                val updated = corners.toMutableList()
                                updated[dragging] = Offset(normX, normY)
                                onCornersChange(updated)
                            }
                        },
                    )
                },
        ) {
            val screenPts = corners.map { toScreen(it) }

            // Dim outside the quad
            val quad = Path().apply {
                moveTo(screenPts[0].x, screenPts[0].y)
                for (i in 1 until screenPts.size) lineTo(screenPts[i].x, screenPts[i].y)
                close()
            }
            drawPath(quad, color = Color(0xFF38BDF8).copy(alpha = 0.12f))
            drawPath(quad, color = Color(0xFF38BDF8), style = Stroke(width = 3.dp.toPx()))

            // Handles
            screenPts.forEach { p ->
                drawCircle(color = Color.White, radius = handleRadius.toPx() / 2f, center = p)
                drawCircle(
                    color = Color(0xFF0EA5E9),
                    radius = handleRadius.toPx() / 2f,
                    center = p,
                    style = Stroke(width = 3.dp.toPx()),
                )
            }
        }
    }
}
