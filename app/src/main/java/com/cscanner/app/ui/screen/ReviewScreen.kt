package com.cscanner.app.ui.screen

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TextSnippet
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.cscanner.app.data.ScannedPage
import com.cscanner.app.imaging.ImageProcessor
import com.cscanner.app.util.BitmapLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Review screen for the pages in the current session.
 * Actions: add page, edit page, export PDF, share, OCR.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReviewScreen(
    pages: List<ScannedPage>,
    busy: Boolean,
    ocrText: String?,
    onBack: () -> Unit,
    onEditPage: (Int) -> Unit,
    onAddPage: () -> Unit,
    onExportPdf: () -> Unit,
    onShare: () -> Unit,
    onRunOcr: () -> Unit,
    onCopyOcr: (String) -> Unit,
    onDismissOcr: () -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("${pages.size} Halaman") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Kembali")
                    }
                },
            )
        },
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.surface) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = onExportPdf,
                        enabled = pages.isNotEmpty() && !busy,
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Default.PictureAsPdf, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("PDF")
                    }
                    FilledTonalButton(
                        onClick = onShare,
                        enabled = pages.isNotEmpty() && !busy,
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Bagikan")
                    }
                    FilledTonalButton(
                        onClick = onRunOcr,
                        enabled = pages.isNotEmpty() && !busy,
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Default.TextSnippet, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("OCR")
                    }
                    IconButton(
                        onClick = onAddPage,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer),
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "Tambah")
                    }
                }
            }
        },
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                contentPadding = PaddingValues(12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                itemsIndexed(pages, key = { _, p -> p.id }) { index, page ->
                    PageThumb(page = page, index = index, onClick = { onEditPage(index) })
                }
            }

            if (busy) {
                Box(
                    modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = Color.White)
                        Spacer(Modifier.height(12.dp))
                        Text("Memproses…", color = Color.White)
                    }
                }
            }
        }
    }

    if (ocrText != null) {
        val ctx = LocalContext.current
        AlertDialog(
            onDismissRequest = onDismissOcr,
            title = { Text("Teks Terdeteksi") },
            text = {
                if (ocrText.isBlank()) {
                    Text("Tidak ada teks terdeteksi.")
                } else {
                    androidx.compose.foundation.text.selection.SelectionContainer {
                        Text(ocrText, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onCopyOcr(ocrText)
                    val clip = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clip.setPrimaryClip(ClipData.newPlainText("CScanner OCR", ocrText))
                }) { Text("Salin") }
            },
            dismissButton = {
                TextButton(onClick = onDismissOcr) { Text("Tutup") }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PageThumb(page: ScannedPage, index: Int, onClick: () -> Unit) {
    val bmp by produceState<Bitmap?>(initialValue = null, page.sourcePath, page.corners, page.filter, page.rotation) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val src = BitmapLoader.load(java.io.File(page.sourcePath), 900)
                val rendered = ImageProcessor.renderPage(src, page.corners, page.filter, page.rotation)
                ImageProcessor.downscale(rendered, 700)
            }.getOrNull()
        }
    }

    Card(onClick = onClick) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.72f)
                .background(Color(0xFF1E293B)),
        ) {
            if (bmp != null) {
                Image(
                    bitmap = bmp!!.asImageBitmap(),
                    contentDescription = "Halaman ${index + 1}",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(8.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color.Black.copy(alpha = 0.6f))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            ) {
                Text(
                    "${index + 1}",
                    color = Color.White,
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
    }
}
