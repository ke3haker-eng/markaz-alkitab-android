package com.markazalkitab.app.utils

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream

object FileHelper {

    fun saveBase64File(
        context: Context,
        base64Data: String,
        rawFileName: String,
        mimeType: String?
    ): File? {
        return try {
            val cleanBase64 = base64Data.substringAfter("base64,", base64Data)
            val bytes = Base64.decode(cleanBase64, Base64.DEFAULT)
            val resolvedMime = mimeType?.takeIf { it.isNotBlank() } ?: "application/octet-stream"
            val fileName = sanitizeFileName(rawFileName, resolvedMime)

            // Save to public Downloads
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                    put(MediaStore.Downloads.MIME_TYPE, resolvedMime)
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/MarkazAlKitab")
                }
                val resolver = context.contentResolver
                val uri: Uri? = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                uri?.let {
                    resolver.openOutputStream(it)?.use { os -> os.write(bytes) }
                }
            } else {
                val downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                val targetDir = File(downloadsDir, "MarkazAlKitab").apply { mkdirs() }
                File(targetDir, fileName).writeBytes(bytes)
            }

            // Also keep a copy in app cache for immediate FileProvider sharing
            val sharedDir = File(context.cacheDir, "shared").apply { mkdirs() }
            val cacheFile = File(sharedDir, fileName)
            FileOutputStream(cacheFile).use { it.write(bytes) }
            cacheFile
        } catch (_: Exception) {
            null
        }
    }

    fun shareFile(context: Context, file: File, mimeType: String?) {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType?.takeIf { it.isNotBlank() } ?: "*/*"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, file.name))
    }

    fun shareText(context: Context, title: String?, text: String?, url: String?) {
        val combined = listOfNotNull(
            text?.takeIf { it.isNotBlank() },
            url?.takeIf { it.isNotBlank() }
        ).joinToString("\n")
        if (combined.isBlank()) return

        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            if (!title.isNullOrBlank()) putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_TEXT, combined)
        }
        context.startActivity(Intent.createChooser(intent, title ?: "مشاركة"))
    }

    private fun sanitizeFileName(rawName: String, mimeType: String): String {
        val cleaned = rawName.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim()
        if (cleaned.isNotBlank() && cleaned.contains('.')) return cleaned
        val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mimeType) ?: "bin"
        val base = cleaned.ifBlank { "markaz_export_${System.currentTimeMillis()}" }
        return "$base.$ext"
    }
}
