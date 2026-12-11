package com.cscanner.app.data

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.util.UUID

/**
 * All app data lives under the app's private files dir — no external storage
 * permission needed on modern Android, and nothing leaves the device.
 *
 * Layout:
 *   files/scans/<documentId>/meta.json
 *   files/scans/<documentId>/page_0.jpg ...
 *   files/exports/<name>.pdf
 */
class StorageRepository(private val context: Context) {

    private val root: File by lazy {
        File(context.filesDir, "scans").apply { mkdirs() }
    }

    private val exports: File by lazy {
        File(context.filesDir, "exports").apply { mkdirs() }
    }

    fun newDocumentDir(): File {
        val dir = File(root, UUID.randomUUID().toString())
        dir.mkdirs()
        return dir
    }

    fun newPageFile(documentDir: File, index: Int): File =
        File(documentDir, "page_$index.jpg")

    fun newTempCapture(): File {
        val dir = File(context.cacheDir, "capture").apply { mkdirs() }
        return File(dir, "cap_${System.currentTimeMillis()}.jpg")
    }

    fun exportDir(): File = exports

    fun listDocuments(): List<File> =
        root.listFiles()?.filter { it.isDirectory }?.sortedByDescending { it.lastModified() }
            ?: emptyList()

    fun documentDir(id: String): File = File(root, id)

    fun pageFiles(documentDir: File): List<File> =
        documentDir.listFiles()
            ?.filter { it.name.startsWith("page_") && it.extension == "jpg" }
            ?.sortedBy { it.name }
            ?: emptyList()

    fun deleteDocument(id: String): Boolean =
        documentDir(id).deleteRecursively()

    /** Returns a content:// URI usable by FileProvider for sharing. */
    fun shareUri(file: File): Uri =
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
}
