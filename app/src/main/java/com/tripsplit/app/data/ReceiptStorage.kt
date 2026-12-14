package com.tripsplit.app.data

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

class ReceiptStorage(private val context: Context) {

    private val receiptsDir: File
        get() = File(context.filesDir, "receipts").apply { if (!exists()) mkdirs() }

    private val cameraCacheDir: File
        get() = File(context.cacheDir, "camera").apply { if (!exists()) mkdirs() }

    /**
     * Copies a shared content:// URI or camera URI into permanent app-private storage
     * so receipt photos remain accessible offline even after temporary URI grants expire.
     */
    suspend fun persistImageFromUri(uri: Uri): String? = withContext(Dispatchers.IO) {
        runCatching {
            val destFile = File(receiptsDir, "rcpt_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}.jpg")
            context.contentResolver.openInputStream(uri)?.use { input ->
                destFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            } ?: return@withContext null
            if (destFile.length() == 0L) {
                destFile.delete()
                return@withContext null
            }
            destFile.absolutePath
        }.getOrNull()
    }

    fun createTempCameraUri(): Uri {
        val tempFile = File(cameraCacheDir, "cam_${System.currentTimeMillis()}.jpg")
        return FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            tempFile
        )
    }

    fun deleteImage(path: String?) {
        if (path.isNullOrBlank()) return
        runCatching {
            val file = File(path)
            if (file.exists() && file.parentFile?.absolutePath == receiptsDir.absolutePath) {
                file.delete()
            }
        }
    }
}
