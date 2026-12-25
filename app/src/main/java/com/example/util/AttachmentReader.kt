package com.example.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import com.example.data.model.AttachmentItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID

object AttachmentReader {
    private const val MAX_TEXT_CHARS = 24_000
    private const val MAX_IMAGE_DIM = 1280

    suspend fun readAttachment(context: Context, uri: Uri): AttachmentItem? = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        var displayName = "attachment"
        var sizeBytes = 0L

        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nameIdx >= 0) displayName = cursor.getString(nameIdx) ?: displayName
                if (sizeIdx >= 0) sizeBytes = cursor.getLong(sizeIdx)
            }
        }

        val mimeType = resolver.getType(uri) ?: guessMimeFromName(displayName)
        val isImage = mimeType.startsWith("image/")

        val bitmap: Bitmap? = if (isImage) {
            decodeScaledBitmap(resolver, uri)
        } else null

        val textContent: String? = if (!isImage && isTextLike(mimeType, displayName)) {
            try {
                resolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { reader ->
                    val buf = CharArray(MAX_TEXT_CHARS)
                    val read = reader.read(buf)
                    if (read > 0) String(buf, 0, read) else ""
                }
            } catch (_: Exception) {
                null
            }
        } else null

        AttachmentItem(
            id = UUID.randomUUID().toString(),
            name = displayName,
            mimeType = mimeType,
            sizeBytes = sizeBytes,
            isImage = isImage,
            imageBitmap = bitmap,
            textContent = textContent
        )
    }

    private fun decodeScaledBitmap(resolver: android.content.ContentResolver, uri: Uri): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            var sampleSize = 1
            while (bounds.outWidth / sampleSize > MAX_IMAGE_DIM || bounds.outHeight / sampleSize > MAX_IMAGE_DIM) {
                sampleSize *= 2
            }
            val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
        } catch (_: Exception) {
            null
        }
    }

    private fun isTextLike(mimeType: String, name: String): Boolean {
        if (mimeType.startsWith("text/") || mimeType == "application/json") return true
        val ext = name.substringAfterLast('.', "").lowercase()
        return ext in setOf(
            "txt", "json", "md", "html", "htm", "css", "js", "jsx", "ts", "tsx",
            "dart", "py", "kt", "java", "xml", "yaml", "yml", "sql", "csv", "env"
        )
    }

    private fun guessMimeFromName(name: String): String {
        return when (name.substringAfterLast('.', "").lowercase()) {
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            "webp" -> "image/webp"
            "pdf" -> "application/pdf"
            "json" -> "application/json"
            "zip" -> "application/zip"
            else -> "text/plain"
        }
    }
}
