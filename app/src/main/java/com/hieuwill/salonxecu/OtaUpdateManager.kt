package com.hieuwill.salonxecu

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

object OtaUpdateManager {

    private const val PREFS_OTA = "salon_xe_cu_ota_prefs"
    private const val KEY_WEB_VERSION = "active_web_version"
    private const val KEY_MANIFEST_URL = "ota_manifest_url"

    fun getManifestUrl(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_OTA, Context.MODE_PRIVATE)
        return prefs.getString(KEY_MANIFEST_URL, "") ?: ""
    }

    fun setManifestUrl(context: Context, url: String) {
        context.getSharedPreferences(PREFS_OTA, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_MANIFEST_URL, url.trim())
            .apply()
    }

    fun getActiveWebVersion(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_OTA, Context.MODE_PRIVATE)
        return prefs.getString(KEY_WEB_VERSION, "bundled") ?: "bundled"
    }

    fun getWebEntryUrl(context: Context): String {
        val otaIndex = File(context.filesDir, "ota_web/index.html")
        return if (otaIndex.exists() && otaIndex.length() > 0L) {
            Uri.fromFile(otaIndex).toString()
        } else {
            "file:///android_asset/web/index.html"
        }
    }

    fun resetToBundledWeb(context: Context) {
        val otaDir = File(context.filesDir, "ota_web")
        if (otaDir.exists()) {
            otaDir.deleteRecursively()
        }
        context.getSharedPreferences(PREFS_OTA, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_WEB_VERSION, "bundled")
            .apply()
    }

    fun checkAndApplyWebOta(
        context: Context,
        manifestUrl: String,
        onStatus: (String) -> Unit
    ): Boolean {
        val cleanUrl = manifestUrl.trim()
        if (cleanUrl.isEmpty()) {
            onStatus("Chưa cấu hình URL manifest OTA")
            return false
        }
        setManifestUrl(context, cleanUrl)

        return try {
            onStatus("Đang kiểm tra bản cập nhật OTA...")
            val jsonText = downloadText(cleanUrl)
            val json = JSONObject(jsonText)
            val remoteWebVersion = json.optString("web_version", "")
            val webHtmlUrl = json.optString("web_html_url", "")
            val expectedSha256 = json.optString("sha256", "").trim().lowercase()

            if (webHtmlUrl.isBlank()) {
                onStatus("Manifest không có web_html_url")
                return false
            }

            val currentVersion = getActiveWebVersion(context)
            if (remoteWebVersion.isNotBlank() && remoteWebVersion == currentVersion && File(context.filesDir, "ota_web/index.html").exists()) {
                onStatus("Đang dùng bản Web OTA mới nhất ($currentVersion)")
                return true
            }

            onStatus("Đang tải bản cập nhật Web $remoteWebVersion...")
            val htmlBytes = downloadBytes(webHtmlUrl)
            if (htmlBytes.size < 200) {
                onStatus("Tệp cập nhật không hợp lệ")
                return false
            }

            if (expectedSha256.isNotEmpty()) {
                val actualSha = sha256Hex(htmlBytes)
                if (!actualSha.equals(expectedSha256, ignoreCase = true)) {
                    onStatus("Sai mã kiểm tra SHA-256, hủy cập nhật OTA")
                    return false
                }
            }

            val otaDir = File(context.filesDir, "ota_web").apply { mkdirs() }
            val tempFile = File(otaDir, "index.html.tmp")
            val targetFile = File(otaDir, "index.html")
            FileOutputStream(tempFile).use { it.write(htmlBytes) }
            if (targetFile.exists()) targetFile.delete()
            tempFile.renameTo(targetFile)

            context.getSharedPreferences(PREFS_OTA, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_WEB_VERSION, remoteWebVersion.ifBlank { "ota_${System.currentTimeMillis()}" })
                .apply()

            onStatus("Đã cập nhật OTA thành công ($remoteWebVersion)")
            true
        } catch (e: Exception) {
            onStatus("Lỗi kiểm tra OTA: ${e.message}")
            false
        }
    }

    fun downloadAndInstallApk(
        context: Context,
        apkUrl: String,
        fileName: String = "SalonXeCu-Update.apk",
        onStatus: (String) -> Unit
    ) {
        try {
            onStatus("Đang tải gói APK cập nhật...")
            val bytes = downloadBytes(apkUrl)
            val downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            if (!downloadsDir.exists()) downloadsDir.mkdirs()
            val apkFile = File(downloadsDir, fileName)
            FileOutputStream(apkFile).use { it.write(bytes) }

            val uri: Uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile
            )
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(installIntent)
            onStatus("Đã tải xong APK, mở trình cài đặt...")
        } catch (e: Exception) {
            onStatus("Lỗi tải APK: ${e.message}")
        }
    }

    private fun downloadText(urlStr: String): String {
        return String(downloadBytes(urlStr), Charsets.UTF_8)
    }

    private fun downloadBytes(urlStr: String): ByteArray {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            connectTimeout = 12000
            readTimeout = 20000
            requestMethod = "GET"
            setRequestProperty("User-Agent", "SalonXeCu-Native-OTA")
        }
        return conn.inputStream.use { it.readBytes() }
    }

    private fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }
}
