package com.hieuwill.salonxecu

import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.appcompat.app.AppCompatDelegate

class SalonApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        applySavedNightMode()
        createNotificationChannels()
    }

    // Cho màn hình khởi động theo đúng giao diện sáng/tối bạn đã chọn trong app
    private fun applySavedNightMode() {
        val prefs = getSharedPreferences("salon_ui", Context.MODE_PRIVATE)
        if (!prefs.contains("theme_dark")) return
        AppCompatDelegate.setDefaultNightMode(
            if (prefs.getBoolean("theme_dark", false)) AppCompatDelegate.MODE_NIGHT_YES
            else AppCompatDelegate.MODE_NIGHT_NO
        )
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            val audioAttrs = AudioAttributes.Builder()
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT)
                .build()

            val channel = NotificationChannel(
                CHANNEL_REMINDERS,
                "Nhắc lịch khách hàng",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Thông báo và đổ chuông nhắc lịch gọi lại khách hàng"
                enableVibration(true)
                vibrationPattern = longArrayOf(0L, 450L, 200L, 450L)
                setSound(soundUri, audioAttrs)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }

            val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(channel)
        }
    }

    companion object {
        const val CHANNEL_REMINDERS = "salon_customer_reminders_v2"
    }
}
