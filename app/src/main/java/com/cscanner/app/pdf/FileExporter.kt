package com.cscanner.app.pdf

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import java.io.File

/**
 * Saves exported files to the public Downloads/CScanner folder.
 *
 * - API 29+: uses MediaStore (no storage permission required).
 * - API 26-28: writes directly to the public Downloads dir; needs
 *   WRITE_EXTERNAL_STORAGE, which the manifest declares with maxSdkVersion=28.
 *
 * Falls back to the app's private files dir if anything fails, so an export
 * always produces a shareable Uri.
 */
object FileExporter {

    data class Result(val displayName: String, val uri: Uri)

    fun exportToDownloads(context: Context, source: File): Result? {
        val displayName = source.name

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
                put(MediaStore.MediaColumns.MIME_TYPE, mimeFor(source))
                put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/CScanner")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
            val uri = runCatching { resolver.insert(collection, values) }.getOrNull()
                ?: return fallback(context, source)

            val ok = runCatching {
                resolver.openOutputStream(uri)?.use { out ->
                    source.inputStream().use { it.copyTo(out) }
                } != null
            }.getOrDefault(false)

            if (!ok) {
                runCatching { resolver.delete(uri, null, null) }
                return fallback(context, source)
            }

            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            runCatching { resolver.update(uri, values, null, null) }

            return Result(displayName, uri)
        }

        // Legacy path (API 26-28)
        return runCatching {
            val dir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                "CScanner",
            )
            if (!dir.exists()) dir.mkdirs()
            val target = uniqueFile(dir, displayName)
            source.copyTo(target, overwrite = true)

            // file:// URIs are banned for sharing since Android 7 — hand out a
            // FileProvider URI instead. The public copy stays for the user to see
            // in the Downloads folder.
            val privateCopy = copyToPrivate(context, source)
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                privateCopy,
            )
            Result(target.name, uri)
        }.getOrNull() ?: fallback(context, source)
    }

    private fun copyToPrivate(context: Context, source: File): File {
        val dir = File(context.filesDir, "exports").apply { mkdirs() }
        val target = uniqueFile(dir, source.name)
        if (target.absolutePath != source.absolutePath) {
            source.copyTo(target, overwrite = true)
        }
        return target
    }

    /** Keeps the file inside app storage and returns a FileProvider Uri. */
    private fun fallback(context: Context, source: File): Result? = runCatching {
        val dir = File(context.filesDir, "exports").apply { mkdirs() }
        val target = uniqueFile(dir, source.name)
        if (target.absolutePath != source.absolutePath) {
            source.copyTo(target, overwrite = true)
        }
        val uri = androidx.core.content.FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            target,
        )
        Result(target.name, uri)
    }.getOrNull()

    private fun uniqueFile(dir: File, name: String): File {
        var candidate = File(dir, name)
        if (!candidate.exists()) return candidate
        val base = name.substringBeforeLast('.')
        val ext = name.substringAfterLast('.', "")
        var i = 1
        while (candidate.exists()) {
            candidate = File(dir, if (ext.isEmpty()) "$base ($i)" else "$base ($i).$ext")
            i++
        }
        return candidate
    }

    private fun mimeFor(file: File): String = when (file.extension.lowercase()) {
        "pdf" -> "application/pdf"
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        else -> "application/octet-stream"
    }
}
