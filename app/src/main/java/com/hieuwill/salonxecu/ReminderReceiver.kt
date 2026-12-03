package com.hieuwill.salonxecu

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import org.json.JSONArray
import org.json.JSONObject

class ReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action == Intent.ACTION_BOOT_COMPLETED ||
            action == Intent.ACTION_LOCKED_BOOT_COMPLETED ||
            action == Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            rescheduleAllStoredReminders(context)
            return
        }

        ensureReminderChannel(context)

        val reminderId = intent.getStringExtra(EXTRA_ID) ?: "crm_${System.currentTimeMillis()}"
        val title = intent.getStringExtra(EXTRA_TITLE) ?: "Nhắc lịch gọi lại khách hàng"
        val body = intent.getStringExtra(EXTRA_BODY) ?: "Đã đến giờ gọi lại khách hàng quan tâm xe"
        val targetTab = intent.getStringExtra(EXTRA_TAB) ?: "customers"

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra("open_tab", targetTab)
            putExtra("reminder_id", reminderId)
        }
        val piFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val pendingIntent = PendingIntent.getActivity(
            context,
            reminderId.hashCode(),
            openIntent,
            piFlags
        )

        val soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)

        val builder = NotificationCompat.Builder(context, SalonApplication.CHANNEL_REMINDERS)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setSound(soundUri)
            .setVibrate(longArrayOf(0L, 450L, 200L, 450L))
            .setDefaults(NotificationCompat.DEFAULT_LIGHTS)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)

        val notification = builder.build().apply {
            flags = flags or Notification.FLAG_SHOW_LIGHTS
        }

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(reminderId.hashCode(), notification)

        removeReminderFromStorage(context, reminderId)
    }

    companion object {
        const val ACTION_REMINDER_ALARM = "com.hieuwill.salonxecu.ACTION_REMINDER_ALARM"
        const val EXTRA_ID = "extra_reminder_id"
        const val EXTRA_TITLE = "extra_reminder_title"
        const val EXTRA_BODY = "extra_reminder_body"
        const val EXTRA_TAB = "extra_reminder_tab"
        private const val PREFS_NAME = "salon_xe_cu_reminders"
        private const val KEY_ITEMS = "scheduled_reminders_json"

        fun ensureReminderChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                if (nm.getNotificationChannel(SalonApplication.CHANNEL_REMINDERS) == null) {
                    val soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                    val audioAttrs = AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                    val channel = NotificationChannel(
                        SalonApplication.CHANNEL_REMINDERS,
                        "Nhắc lịch gọi lại khách hàng",
                        NotificationManager.IMPORTANCE_HIGH
                    ).apply {
                        description = "Thông báo nhắc hẹn gọi lại khách hàng CRM"
                        enableVibration(true)
                        vibrationPattern = longArrayOf(0L, 450L, 200L, 450L)
                        setSound(soundUri, audioAttrs)
                    }
                    nm.createNotificationChannel(channel)
                }
            }
        }

        fun scheduleReminder(
            context: Context,
            id: String,
            triggerAtMillis: Long,
            title: String,
            body: String,
            openTab: String = "customers"
        ) {
            ensureReminderChannel(context)
            val safeTime = maxOf(triggerAtMillis, System.currentTimeMillis() + 1000L)
            saveReminderToStorage(context, id, safeTime, title, body, openTab)

            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val intent = Intent(context, ReminderReceiver::class.java).apply {
                action = ACTION_REMINDER_ALARM
                putExtra(EXTRA_ID, id)
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_BODY, body)
                putExtra(EXTRA_TAB, openTab)
            }
            val piFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            val pendingIntent = PendingIntent.getBroadcast(
                context,
                id.hashCode(),
                intent,
                piFlags
            )

            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    if (alarmManager.canScheduleExactAlarms()) {
                        val showIntent = PendingIntent.getActivity(
                            context,
                            id.hashCode() + 1,
                            Intent(context, MainActivity::class.java),
                            piFlags
                        )
                        alarmManager.setAlarmClock(
                            AlarmManager.AlarmClockInfo(safeTime, showIntent),
                            pendingIntent
                        )
                    } else {
                        alarmManager.setAndAllowWhileIdle(
                            AlarmManager.RTC_WAKEUP,
                            safeTime,
                            pendingIntent
                        )
                    }
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    alarmManager.setExactAndAllowWhileIdle(
                        AlarmManager.RTC_WAKEUP,
                        safeTime,
                        pendingIntent
                    )
                } else {
                    @Suppress("DEPRECATION")
                    alarmManager.setExact(AlarmManager.RTC_WAKEUP, safeTime, pendingIntent)
                }
            } catch (_: Exception) {
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    safeTime,
                    pendingIntent
                )
            }
        }

        fun cancelReminder(context: Context, id: String) {
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val intent = Intent(context, ReminderReceiver::class.java).apply {
                action = ACTION_REMINDER_ALARM
            }
            val piFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            val pendingIntent = PendingIntent.getBroadcast(
                context,
                id.hashCode(),
                intent,
                piFlags
            )
            alarmManager.cancel(pendingIntent)
            removeReminderFromStorage(context, id)
        }

        private fun saveReminderToStorage(
            context: Context,
            id: String,
            triggerAtMillis: Long,
            title: String,
            body: String,
            openTab: String
        ) {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val arr = try {
                JSONArray(prefs.getString(KEY_ITEMS, "[]"))
            } catch (_: Exception) {
                JSONArray()
            }
            val nextArr = JSONArray()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                if (obj.optString("id") != id) {
                    nextArr.put(obj)
                }
            }
            val item = JSONObject().apply {
                put("id", id)
                put("triggerAtMillis", triggerAtMillis)
                put("title", title)
                put("body", body)
                put("openTab", openTab)
            }
            nextArr.put(item)
            prefs.edit().putString(KEY_ITEMS, nextArr.toString()).apply()
        }

        private fun removeReminderFromStorage(context: Context, id: String) {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val arr = try {
                JSONArray(prefs.getString(KEY_ITEMS, "[]"))
            } catch (_: Exception) {
                return
            }
            val nextArr = JSONArray()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                if (obj.optString("id") != id) {
                    nextArr.put(obj)
                }
            }
            prefs.edit().putString(KEY_ITEMS, nextArr.toString()).apply()
        }

        fun rescheduleAllStoredReminders(context: Context) {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val arr = try {
                JSONArray(prefs.getString(KEY_ITEMS, "[]"))
            } catch (_: Exception) {
                return
            }
            val now = System.currentTimeMillis()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id", "")
                val time = obj.optLong("triggerAtMillis", 0L)
                if (id.isNotBlank() && time > now) {
                    scheduleReminder(
                        context = context,
                        id = id,
                        triggerAtMillis = time,
                        title = obj.optString("title", "Nhắc lịch gọi lại khách hàng"),
                        body = obj.optString("body", "Đã đến giờ gọi lại khách hàng quan tâm xe"),
                        openTab = obj.optString("openTab", "customers")
                    )
                }
            }
        }
    }
}
