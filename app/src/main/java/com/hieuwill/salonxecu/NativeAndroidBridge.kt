package com.hieuwill.salonxecu

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Base64
import android.webkit.JavascriptInterface
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

class NativeAndroidBridge(
    private val activity: MainActivity
) {
    @JavascriptInterface
    fun showToast(message: String?) {
        val msg = message?.takeIf { it.isNotBlank() } ?: return
        activity.runOnUiThread {
            Toast.makeText(activity, msg, Toast.LENGTH_SHORT).show()
        }
    }

    @JavascriptInterface
    fun vibrate(milliseconds: Long) {
        val ms = milliseconds.coerceIn(10L, 1000L)
        activity.runOnUiThread {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val vm = activity.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
                    vm.defaultVibrator.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))
                } else {
                    @Suppress("DEPRECATION")
                    val vib = activity.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        vib.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))
                    } else {
                        @Suppress("DEPRECATION")
                        vib.vibrate(ms)
                    }
                }
            } catch (_: Exception) {}
        }
    }

    @JavascriptInterface
    fun copyToClipboard(label: String?, text: String?) {
        val content = text ?: return
        activity.runOnUiThread {
            val cm = activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText(label ?: "SalonXeCu", content))
            Toast.makeText(activity, "Đã sao chép vào bộ nhớ tạm", Toast.LENGTH_SHORT).show()
        }
    }

    @JavascriptInterface
    fun isNetworkConnected(): Boolean {
        return try {
            val cm = activity.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val net = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(net) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (_: Exception) {
            true
        }
    }

    @JavascriptInterface
    fun setFullscreen(enabled: Boolean) {
        activity.runOnUiThread {
            activity.setImmersiveFullscreen(enabled)
        }
    }

    @JavascriptInterface
    fun isFullscreen(): Boolean {
        return activity.isCurrentlyImmersive()
    }

    @JavascriptInterface
    fun scheduleCustomerReminder(
        id: String?,
        triggerAtMillis: Long,
        title: String?,
        body: String?
    ) {
        val reminderId = id?.takeIf { it.isNotBlank() } ?: "reminder_${System.currentTimeMillis()}"
        val safeTitle = title?.takeIf { it.isNotBlank() } ?: "Nhắc lịch gọi lại khách hàng"
        val safeBody = body?.takeIf { it.isNotBlank() } ?: "Đã đến thời gian gọi lại khách hàng quan tâm xe"

        activity.runOnUiThread {
            try {
                activity.requestNotificationPermissionIfNeeded()
                ReminderReceiver.scheduleReminder(
                    context = activity.applicationContext,
                    id = reminderId,
                    triggerAtMillis = triggerAtMillis,
                    title = safeTitle,
                    body = safeBody,
                    openTab = "customers"
                )
            } catch (_: Exception) {}
        }
    }

    @JavascriptInterface
    fun cancelCustomerReminder(id: String?) {
        val reminderId = id?.takeIf { it.isNotBlank() } ?: return
        try {
            ReminderReceiver.cancelReminder(activity.applicationContext, reminderId)
        } catch (_: Exception) {}
    }

    @JavascriptInterface
    fun triggerCustomerReminderNotification(id: String?, title: String?, body: String?) {
        activity.runOnUiThread {
            try {
                activity.requestNotificationPermissionIfNeeded()
                val intent = Intent(activity, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    putExtra("open_tab", "customers")
                }
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                val pi = PendingIntent.getActivity(activity, (id ?: "crm").hashCode(), intent, flags)

                val builder = NotificationCompat.Builder(activity, SalonApplication.CHANNEL_REMINDERS)
                    .setSmallIcon(R.mipmap.ic_launcher)
                    .setContentTitle(title ?: "Nhắc lịch gọi lại khách hàng")
                    .setContentText(body ?: "Đến hẹn gọi lại khách hàng quan tâm xe")
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .setAutoCancel(true)
                    .setContentIntent(pi)

                val nm = activity.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                nm.notify((id ?: System.currentTimeMillis().toString()).hashCode(), builder.build())
            } catch (_: Exception) {}
        }
    }

    @JavascriptInterface
    fun checkAndApplyOta(manifestUrl: String?, reloadWhenUpdated: Boolean) {
        val url = manifestUrl?.trim().orEmpty()
        Thread {
            val updated = OtaUpdateManager.checkAndApplyWebOta(
                context = activity.applicationContext,
                manifestUrl = url,
                onStatus = { statusMsg ->
                    activity.runOnUiThread {
                        Toast.makeText(activity, statusMsg, Toast.LENGTH_SHORT).show()
                    }
                }
            )
            if (updated && reloadWhenUpdated) {
                activity.reloadWebViewFromCurrentSource()
            }
        }.start()
    }

    @JavascriptInterface
    fun downloadApkUpdate(apkUrl: String?, fileName: String?) {
        val url = apkUrl?.trim().orEmpty()
        if (url.isEmpty()) return
        val name = fileName?.takeIf { it.isNotBlank() } ?: "SalonXeCu-Update.apk"
        Thread {
            OtaUpdateManager.downloadAndInstallApk(
                context = activity.applicationContext,
                apkUrl = url,
                fileName = name,
                onStatus = { statusMsg ->
                    activity.runOnUiThread {
                        Toast.makeText(activity, statusMsg, Toast.LENGTH_SHORT).show()
                    }
                }
            )
        }.start()
    }

    @JavascriptInterface
    fun resetOtaToBundled() {
        OtaUpdateManager.resetToBundledWeb(activity.applicationContext)
        activity.reloadWebViewFromCurrentSource()
    }

    @JavascriptInterface
    fun getOtaStatusJson(): String {
        return JSONObject().apply {
            put("webVersion", OtaUpdateManager.getActiveWebVersion(activity.applicationContext))
            put("manifestUrl", OtaUpdateManager.getManifestUrl(activity.applicationContext))
            put("entryUrl", OtaUpdateManager.getWebEntryUrl(activity.applicationContext))
        }.toString()
    }

    @JavascriptInterface
    fun saveBase64FileAndShare(fileName: String?, mimeType: String?, base64Data: String?) {
        if (base64Data.isNullOrBlank()) return
        activity.runOnUiThread {
            try {
                val cleanB64 = base64Data.substringAfter("base64,", base64Data)
                val bytes = Base64.decode(cleanB64, Base64.DEFAULT)
                val safeName = (fileName ?: "export.bin").replace(Regex("[^a-zA-Z0-9._ -]"), "_")

                val downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                if (!downloadsDir.exists()) downloadsDir.mkdirs()
                val dlFile = File(downloadsDir, safeName)
                FileOutputStream(dlFile).use { it.write(bytes) }

                val cacheDir = File(activity.cacheDir, "exports").apply { if (!exists()) mkdirs() }
                val sharedFile = File(cacheDir, safeName)
                FileOutputStream(sharedFile).use { it.write(bytes) }

                val uri: Uri = FileProvider.getUriForFile(
                    activity,
                    "${activity.packageName}.fileprovider",
                    sharedFile
                )
                val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, mimeType ?: "application/octet-stream")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                val chooser = Intent.createChooser(viewIntent, "Mở / Chia sẻ tệp $safeName").apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                Toast.makeText(activity, "Đã lưu tệp vào thư mục Download/$safeName", Toast.LENGTH_LONG).show()
                activity.startActivity(chooser)
            } catch (e: Exception) {
                Toast.makeText(activity, "Lưu tệp: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    @JavascriptInterface
    fun dialPhone(phone: String?) {
        val raw = phone?.trim()?.replace(Regex("[^0-9+]"), "") ?: return
        if (raw.isEmpty()) return
        activity.runOnUiThread {
            try {
                val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$raw"))
                activity.startActivity(intent)
            } catch (_: Exception) {}
        }
    }

    @JavascriptInterface
    fun saveNativeStateMirror(jsonPayload: String?) {
        if (jsonPayload == null) return
        try {
            activity.getSharedPreferences("salon_xe_cu_native_mirror", Context.MODE_PRIVATE)
                .edit()
                .putString("latest_state_json", jsonPayload)
                .apply()
        } catch (_: Exception) {}
    }

    @JavascriptInterface
    fun readNativeStateMirror(): String {
        return try {
            activity.getSharedPreferences("salon_xe_cu_native_mirror", Context.MODE_PRIVATE)
                .getString("latest_state_json", "") ?: ""
        } catch (_: Exception) {
            ""
        }
    }
}
