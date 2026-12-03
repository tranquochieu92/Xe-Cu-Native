package com.hieuwill.salonxecu

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.util.Base64
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream

object ExportFileHelper {
    fun sanitizeFileName(rawName: String?, fallback: String = "export.bin"): String {
        val base = rawName?.trim()?.takeIf { it.isNotEmpty() } ?: fallback
        return base.replace(Regex("[^a-zA-Z0-9._\- ]"), "_")
    }

    fun saveBase64ToDownloadsAndShare(
        context: Context,
        fileName: String?,
        mimeType: String?,
        base64Data: String
    ): Result<File> {
        return try {
            val cleanB64 = base64Data.substringAfter("base64,", base64Data)
            val bytes = Base64.decode(cleanB64, Base64.DEFAULT)
            val safeName = sanitizeFileName(fileName)

            val downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            if (!downloadsDir.exists()) downloadsDir.mkdirs()
            val dlFile = File(downloadsDir, safeName)
            FileOutputStream(dlFile).use { it.write(bytes) }

            val cacheDir = File(context.cacheDir, "exports").apply { if (!exists()) mkdirs() }
            val sharedFile = File(cacheDir, safeName)
            FileOutputStream(sharedFile).use { it.write(bytes) }

            val uri: Uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                sharedFile
            )
            val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mimeType ?: "application/octet-stream")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(viewIntent, "Mở / Chia sẻ tệp $safeName").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            Result.success(dlFile)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
