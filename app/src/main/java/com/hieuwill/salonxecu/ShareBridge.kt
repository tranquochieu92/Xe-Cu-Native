package com.hieuwill.salonxecu

import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.util.Base64
import android.webkit.JavascriptInterface
import android.widget.Toast
import androidx.core.content.FileProvider
import org.json.JSONArray
import java.io.File

/**
 * Cầu nối cho phép trang web trong app gọi hộp chia sẻ của Android.
 * Web gọi: ShareBridge.shareImages(jsonArrayChuaAnhDataUrl, tieuDe)
 */
class ShareBridge(private val activity: MainActivity) {

    // Web báo cỡ chữ (phần trăm) để phần Android phóng chữ
    @JavascriptInterface
    fun setTextZoom(percent: Int) {
        activity.onTextZoomFromWeb(percent)
    }

    // Web báo giao diện sáng/tối để phần Android đổi màu nền cho khớp
    @JavascriptInterface
    fun setAppTheme(isDark: Boolean) {
        activity.onThemeChangedFromWeb(isDark)
    }

    @JavascriptInterface
    fun shareImages(jsonArray: String?, title: String?) {
        try {
            val arr = JSONArray(jsonArray ?: "[]")
            val dir = File(activity.cacheDir, "shared_photos")
            if (!dir.exists()) dir.mkdirs()
            // Dọn ảnh của lần chia sẻ trước
            dir.listFiles()?.forEach { it.delete() }

            val uris = ArrayList<Uri>()
            for (i in 0 until arr.length()) {
                val src = arr.optString(i, "")
                val comma = src.indexOf(',')
                if (!src.startsWith("data:") || comma < 0) continue

                val header = src.substring(0, comma).lowercase()
                val ext = when {
                    header.contains("png") -> "png"
                    header.contains("webp") -> "webp"
                    else -> "jpg"
                }
                val bytes = Base64.decode(src.substring(comma + 1), Base64.DEFAULT)
                val file = File(dir, "anh-${i + 1}.$ext")
                file.writeBytes(bytes)
                uris.add(
                    FileProvider.getUriForFile(
                        activity,
                        "${activity.packageName}.shareprovider",
                        file
                    )
                )
            }

            if (uris.isEmpty()) {
                showToast("Không có ảnh để chia sẻ")
                return
            }
            activity.runOnUiThread { launchChooser(uris, title) }
        } catch (e: Exception) {
            showToast("Không chia sẻ được ảnh: ${e.message ?: "lỗi không rõ"}")
        }
    }

    private fun launchChooser(uris: ArrayList<Uri>, title: String?) {
        try {
            val send = if (uris.size == 1) {
                Intent(Intent.ACTION_SEND).apply {
                    putExtra(Intent.EXTRA_STREAM, uris[0])
                }
            } else {
                Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                    putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                }
            }
            send.type = "image/*"
            send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)

            val clip = ClipData.newRawUri("photos", uris[0])
            for (i in 1 until uris.size) {
                clip.addItem(ClipData.Item(uris[i]))
            }
            send.clipData = clip

            val label = if (title.isNullOrBlank()) "Chia sẻ ảnh" else title
            val chooser = Intent.createChooser(send, label)
            chooser.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            activity.startActivity(chooser)
        } catch (e: Exception) {
            showToast("Không mở được hộp chia sẻ: ${e.message ?: "lỗi không rõ"}")
        }
    }

    private fun showToast(msg: String) {
        activity.runOnUiThread {
            Toast.makeText(activity, msg, Toast.LENGTH_LONG).show()
        }
    }
}
