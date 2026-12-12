package com.cscanner.app.ui

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.ui.geometry.Offset
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.cscanner.app.data.PageFilter
import com.cscanner.app.data.RenderedPage
import com.cscanner.app.data.ScanDocument
import com.cscanner.app.data.ScannedPage
import com.cscanner.app.data.StorageRepository
import com.cscanner.app.imaging.EdgeDetector
import com.cscanner.app.imaging.ImageProcessor
import com.cscanner.app.ocr.OcrEngine
import com.cscanner.app.pdf.FileExporter
import com.cscanner.app.pdf.PdfBuilder
import com.cscanner.app.util.BitmapLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

data class ScannerUiState(
    val pages: List<ScannedPage> = emptyList(),
    val editingIndex: Int? = null,
    val sourceBitmap: Bitmap? = null,
    val previewBitmap: Bitmap? = null,
    val documents: List<ScanDocument> = emptyList(),
    val busy: Boolean = false,
    val ocrText: String? = null,
    val message: String? = null,
)

class ScannerViewModel(app: Application) : AndroidViewModel(app) {

    private val storage = StorageRepository(app)

    private val _ui = MutableStateFlow(ScannerUiState())
    val ui: StateFlow<ScannerUiState> = _ui.asStateFlow()

    private val sessionLock = Any()

    @Volatile
    private var sessionDir: File? = null

    // ---------- Session lifecycle ----------

    fun startSession() {
        synchronized(sessionLock) {
            sessionDir = storage.newDocumentDir()
        }
        _ui.update { it.copy(pages = emptyList()) }
    }

    /**
     * Returns the current session dir, creating it atomically if needed.
     * Safe to call from any thread; performs disk I/O so avoid main thread.
     */
    private fun ensureSession(): File = synchronized(sessionLock) {
        sessionDir ?: storage.newDocumentDir().also { sessionDir = it }
    }

    /** Called after the camera writes a JPEG (or an imported image is copied). */
    fun addCapturedFile(file: File) {
        viewModelScope.launch {
            _ui.update { it.copy(busy = true) }
            val (source, corners, stored) = withContext(Dispatchers.IO) {
                val source = BitmapLoader.load(file, 2600)
                val corners = EdgeDetector.detect(source) ?: ScannedPage.DEFAULT_CORNERS
                Triple(source, corners, moveIntoSession(file))
            }
            val page = ScannedPage(
                id = UUID.randomUUID().toString(),
                sourcePath = stored.absolutePath,
                corners = corners,
            )
            _ui.update {
                it.copy(pages = it.pages + page, busy = false, sourceBitmap = source, previewBitmap = null)
            }
        }
    }

    fun addImportedBitmap(bitmap: Bitmap) {
        viewModelScope.launch {
            _ui.update { it.copy(busy = true) }
            val (file, corners) = withContext(Dispatchers.IO) {
                val dir = ensureSession()
                val out = File(dir, "page_${System.currentTimeMillis()}.jpg")
                FileOutputStream(out).use { stream ->
                    check(bitmap.compress(Bitmap.CompressFormat.JPEG, 92, stream)) {
                        "Gagal menyimpan gambar impor"
                    }
                }
                val corners = EdgeDetector.detect(bitmap) ?: ScannedPage.DEFAULT_CORNERS
                out to corners
            }
            val page = ScannedPage(
                id = UUID.randomUUID().toString(),
                sourcePath = file.absolutePath,
                corners = corners,
            )
            _ui.update {
                it.copy(pages = it.pages + page, busy = false, sourceBitmap = bitmap, previewBitmap = null)
            }
        }
    }

    private fun moveIntoSession(file: File): File {
        val dir = ensureSession()
        val target = File(dir, "page_${System.currentTimeMillis()}.jpg")
        return if (file.renameTo(target)) target else {
            file.copyTo(target, overwrite = true)
            file.delete()
            target
        }
    }

    /** Clears the working set without creating a new directory (used when browsing). */
    fun clearSession() {
        synchronized(sessionLock) { sessionDir = null }
        _ui.update { it.copy(pages = emptyList()) }
    }

    /**
     * Adds a page that already lives inside a stored document directory.
     * Unlike [addCapturedFile] this never copies the file.
     */
    fun addExistingPage(file: File) {
        viewModelScope.launch {
            _ui.update { it.copy(busy = true) }
            val (source, corners) = withContext(Dispatchers.IO) {
                val source = BitmapLoader.load(file, 2600)
                val corners = EdgeDetector.detect(source) ?: ScannedPage.DEFAULT_CORNERS
                source to corners
            }
            val page = ScannedPage(
                id = UUID.randomUUID().toString(),
                sourcePath = file.absolutePath,
                corners = corners,
            )
            _ui.update {
                it.copy(pages = it.pages + page, busy = false, sourceBitmap = source, previewBitmap = null)
            }
        }
    }

    // ---------- Editing the current page ----------

    fun openEditor(index: Int) {
        val page = _ui.value.pages.getOrNull(index) ?: return
        viewModelScope.launch {
            _ui.update { it.copy(editingIndex = index, busy = true) }
            val bmp = withContext(Dispatchers.IO) {
                BitmapLoader.load(File(page.sourcePath), 2600)
            }
            _ui.update { it.copy(sourceBitmap = bmp, busy = false, previewBitmap = null) }
        }
    }

    fun updateCorners(corners: List<Offset>) {
        val idx = _ui.value.editingIndex ?: return
        val pages = _ui.value.pages.toMutableList()
        pages[idx] = pages[idx].copy(corners = corners)
        _ui.update { it.copy(pages = pages) }
    }

    fun setFilter(filter: PageFilter) {
        val idx = _ui.value.editingIndex ?: return
        val pages = _ui.value.pages.toMutableList()
        pages[idx] = pages[idx].copy(filter = filter)
        _ui.update { it.copy(pages = pages) }
    }

    fun rotateCurrent() {
        val idx = _ui.value.editingIndex ?: return
        val pages = _ui.value.pages.toMutableList()
        pages[idx] = pages[idx].copy(rotation = (pages[idx].rotation + 90) % 360)
        _ui.update { it.copy(pages = pages) }
    }

    fun autoDetectCorners() {
        val src = _ui.value.sourceBitmap ?: return
        viewModelScope.launch {
            val corners = withContext(Dispatchers.Default) {
                EdgeDetector.detect(src) ?: ScannedPage.DEFAULT_CORNERS
            }
            updateCorners(corners)
        }
    }

    fun closeEditor() {
        _ui.update { it.copy(editingIndex = null, sourceBitmap = null, previewBitmap = null) }
    }

    fun renderPreview(url: String? = null) {
        val idx = _ui.value.editingIndex ?: return
        val page = _ui.value.pages.getOrNull(idx) ?: return
        val src = _ui.value.sourceBitmap ?: return
        viewModelScope.launch {
            val rendered = withContext(Dispatchers.Default) {
                ImageProcessor.renderPage(src, page.corners, page.filter, page.rotation)
            }
            _ui.update {
                it.copy(previewBitmap = ImageProcessor.downscale(rendered, 1200))
            }
        }
    }

    // ---------- Documents ----------

    fun refreshDocuments() {
        viewModelScope.launch {
            val docs = withContext(Dispatchers.IO) { loadDocuments() }
            _ui.update { it.copy(documents = docs) }
        }
    }

    private fun loadDocuments(): List<ScanDocument> {
        return storage.listDocuments().map { dir ->
            val pages = storage.pageFiles(dir).map { f ->
                ScannedPage(id = f.name, sourcePath = f.absolutePath)
            }
            ScanDocument(
                id = dir.name,
                name = "Dokumen ${dir.name.takeLast(4)}",
                pages = pages,
                createdAt = dir.lastModified(),
            )
        }
    }

    fun deleteDocument(id: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { storage.deleteDocument(id) }
            refreshDocuments()
        }
    }

    // ---------- Render helpers used by UI ----------

    suspend fun renderThumbnail(page: ScannedPage, maxDim: Int): Bitmap =
        withContext(Dispatchers.IO) {
            val src = BitmapLoader.load(File(page.sourcePath), 1200)
            val rendered = ImageProcessor.renderPage(src, page.corners, page.filter, page.rotation)
            ImageProcessor.downscale(rendered, maxDim)
        }

    suspend fun renderPageBitmap(page: ScannedPage): Bitmap =
        withContext(Dispatchers.IO) {
            val src = BitmapLoader.load(File(page.sourcePath), 2600)
            ImageProcessor.renderPage(src, page.corners, page.filter, page.rotation)
        }

    // ---------- Export & OCR ----------

    fun exportPdf(onDone: (File?) -> Unit) {
        val pages = _ui.value.pages
        if (pages.isEmpty()) {
            onDone(null)
            return
        }
        viewModelScope.launch {
            _ui.update { it.copy(busy = true) }
            val file = withContext(Dispatchers.IO) {
                runCatching {
                    val bitmaps = pages.map { page ->
                        val src = BitmapLoader.load(File(page.sourcePath), 2600)
                        ImageProcessor.renderPage(src, page.corners, page.filter, page.rotation)
                    }
                    val dir = File(getApplication<Application>().filesDir, "exports").apply { mkdirs() }
                    PdfBuilder.build(bitmaps, dir, PdfBuilder.defaultName())
                }.getOrNull()
            }
            _ui.update { it.copy(busy = false) }
            onDone(file)
        }
    }

    fun runOcr(onDone: (String) -> Unit) {
        val pages = _ui.value.pages
        if (pages.isEmpty()) {
            onDone("")
            return
        }
        viewModelScope.launch {
            _ui.update { it.copy(busy = true, ocrText = null) }
            val text = withContext(Dispatchers.Default) {
                runCatching {
                    val sb = StringBuilder()
                    pages.forEachIndexed { index, page ->
                        val src = BitmapLoader.load(File(page.sourcePath), 2000)
                        val rendered = ImageProcessor.renderPage(src, page.corners, page.filter, page.rotation)
                        val recognized = OcrEngine.recognize(rendered)
                        if (index > 0) sb.append("\n\n---\n\n")
                        sb.append(recognized)
                    }
                    sb.toString()
                }.getOrElse { e ->
                    // Jangan telan error: OCR yang gagal diam-diam tampak seperti
                    // "tidak ada teks" dan menyembunyikan bug sungguhan.
                    android.util.Log.e("CScanner", "OCR gagal", e)
                    _ui.update {
                        it.copy(busy = false, ocrText = null, message = "OCR gagal: ${e.message ?: e::class.simpleName}")
                    }
                    return@withContext null
                }
            }
            _ui.update { it.copy(busy = false) }
            if (text != null) {
                _ui.update { it.copy(ocrText = text) }
                onDone(text)
            }
        }
    }

    fun clearMessage() = _ui.update { it.copy(message = null) }

    /** Copies the built PDF into Downloads/CScanner and returns a shareable Uri. */
    suspend fun shareAsPdf(context: android.content.Context, file: File): FileExporter.Result? =
        withContext(Dispatchers.IO) { FileExporter.exportToDownloads(context, file) }

    fun finishSession() {
        synchronized(sessionLock) { sessionDir = null }
        _ui.update { ScannerUiState() }
        refreshDocuments()
    }
}
