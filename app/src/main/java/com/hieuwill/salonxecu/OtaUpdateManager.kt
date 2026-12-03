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
    const val DEFAULT_MANIFEST_URL =
        "https://raw.githubusercontent.com/hieuwill/salonxecu/main/ota-manifest.json"

    fun getManifestUrl(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_OTA, Context.MODE_PRIVATE)
        val saved = prefs.getString(KEY_MANIFEST_URL, "")?.trim().orEmpty()
        return saved.ifEmpty { DEFAULT_MANIFEST_URL }
    }

    fun setManifestUrl(context: Context, url: String) {
        val clean = url.trim()
        if (clean.isNotEmpty()) {
            context.getSharedPreferences(PREFS_OTA, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_MANIFEST_URL, clean)
                .apply()
        }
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
        val cleanUrl = manifestUrl.trim().ifEmpty { getManifestUrl(context) }
        setManifestUrl(context, cleanUrl)

        return try {
            onStatus("Đang kiểm tra bản cập nhật OTA...")
            val separator = if (cleanUrl.contains("?")) "&" else "?"
            val jsonText = downloadText("$cleanUrl${separator}t=${System.currentTimeMillis()}")
            val json = JSONObject(jsonText)

            val remoteWebVersion = json.optString("web_version", "")
                .ifBlank { json.optString("version", "") }
                .ifBlank { json.optString("latestVersion", "") }
                .trim()
            val webHtmlUrl = json.optString("web_html_url", "")
                .ifBlank { json.optString("webHtmlUrl", "") }
                .trim()
            val apkUrl = json.optString("apk_url", "")
                .ifBlank { json.optString("apkUrl", "") }
                .ifBlank { json.optString("downloadUrl", "") }
                .trim()
            val expectedSha256 = json.optString("sha256", "").trim().lowercase()

            if (webHtmlUrl.isBlank()) {
                if (apkUrl.isNotBlank()) {
                    onStatus("Có bản APK mới ($remoteWebVersion), đang tải...")
                    downloadAndInstallApk(context, apkUrl, "SalonXeCu-$remoteWebVersion.apk", onStatus)
                    return true
                }
                onStatus("Manifest chưa có link cập nhật (web_html_url / apkUrl)")
                return false
            }

            val currentVersion = getActiveWebVersion(context)
            if (remoteWebVersion.isNotBlank() &&
                remoteWebVersion == currentVersion &&
                File(context.filesDir, "ota_web/index.html").exists()
            ) {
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
            onStatus("Lỗi kết nối OTA: ${e.message ?: "Kiểm tra lại mạng / link manifest"}")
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
            connectTimeout = 15000
            readTimeout = 25000
            instanceFollowRedirects = true
            useCaches = false
            requestMethod = "GET"
            setRequestProperty("User-Agent", "SalonXeCu-Native-OTA")
            setRequestProperty("Cache-Control", "no-cache")
        }
        val code = conn.responseCode
        if (code !in 200..299) {
            throw IllegalStateException("HTTP $code")
        }
        return conn.inputStream.use { it.readBytes() }
    }

    private fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }
}
