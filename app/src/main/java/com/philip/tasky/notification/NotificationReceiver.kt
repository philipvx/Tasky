package com.philip.tasky.notification

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.app.NotificationCompat
import com.philip.tasky.MainActivity
import com.philip.tasky.data.FirestoreRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class NotificationReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        val taskId = intent.getStringExtra("TASK_ID") ?: ""
        val userId = intent.getStringExtra("USER_ID") ?: ""
        val taskTitle = intent.getStringExtra("TASK_TITLE") ?: "Task Reminder"
        val taskDesc = intent.getStringExtra("TASK_DESC") ?: ""

        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        // Handle Mark Done Action Click
        if (action == "com.philip.tasky.ACTION_MARK_DONE") {
            notificationManager.cancel(taskId.hashCode())
            stopRingtone()

            if (taskId.isNotEmpty() && userId.isNotEmpty()) {
                val pendingResult = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        val repo = FirestoreRepository()
                        repo.toggleTaskCompletion(taskId, userId, true)
                    } catch (e: Exception) {
                        e.printStackTrace()
                    } finally {
                        pendingResult.finish()
                    }
                }
            }
            return
        }

        // Handle Snooze 5 Minutes Action Click
        if (action == "com.philip.tasky.ACTION_SNOOZE") {
            notificationManager.cancel(taskId.hashCode())
            stopRingtone()

            if (taskId.isNotEmpty()) {
                snoozeAlarm(context, taskId, userId, taskTitle, taskDesc)
            }
            return
        }

        // Default Behavior: Ring and Show Floating Notification
        playAlarmRingtone(context)
        showNotification(context, taskId, userId, taskTitle, taskDesc)
    }

    private fun playAlarmRingtone(context: Context) {
        stopRingtone()
        try {
            val alarmUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            val ringtone = RingtoneManager.getRingtone(context, alarmUri)
            
            val audioAttributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            ringtone.audioAttributes = audioAttributes
            
            activeRingtone = ringtone
            ringtone.play()

            // Stop ringing after 15 seconds
            Handler(Looper.getMainLooper()).postDelayed({
                stopRingtone()
            }, 15000)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun snoozeAlarm(context: Context, taskId: String, userId: String, title: String, desc: String) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val snoozeIntent = Intent(context, NotificationReceiver::class.java).apply {
            putExtra("TASK_ID", taskId)
            putExtra("USER_ID", userId)
            putExtra("TASK_TITLE", title)
            putExtra("TASK_DESC", desc)
        }

        val pendingIntent = PendingIntent.getBroadcast(
            context,
            taskId.hashCode(),
            snoozeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val triggerTime = System.currentTimeMillis() + (5 * 60 * 1000) // 5 minutes snooze

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarmManager.canScheduleExactAlarms()) {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerTime, pendingIntent)
            } else {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerTime, pendingIntent)
            }
        } catch (_: SecurityException) {
            alarmManager.set(AlarmManager.RTC_WAKEUP, triggerTime, pendingIntent)
        }
    }

    private fun showNotification(context: Context, taskId: String, userId: String, title: String, message: String) {
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channelId = "tasky_deadlines"
        val alarmUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        val channel = NotificationChannel(
            channelId,
            "Tasky Deadline Alarms",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Rings and notifies when task deadlines are reached"
            setSound(alarmUri, audioAttributes)
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 1000, 500, 1000, 500, 1000)
        }
        notificationManager.createNotificationChannel(channel)

        // Intent for clicking the notification itself (opens Main Screen)
        val mainIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            putExtra("TASK_ID", taskId)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            taskId.hashCode(),
            mainIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Intent for marking completed action button
        val doneIntent = Intent(context, NotificationReceiver::class.java).apply {
            action = "com.philip.tasky.ACTION_MARK_DONE"
            putExtra("TASK_ID", taskId)
            putExtra("USER_ID", userId)
        }
        val donePendingIntent = PendingIntent.getBroadcast(
            context,
            (taskId + "_done").hashCode(),
            doneIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Intent for snooze action button
        val snoozeIntent = Intent(context, NotificationReceiver::class.java).apply {
            action = "com.philip.tasky.ACTION_SNOOZE"
            putExtra("TASK_ID", taskId)
            putExtra("USER_ID", userId)
            putExtra("TASK_TITLE", title)
            putExtra("TASK_DESC", message)
        }
        val snoozePendingIntent = PendingIntent.getBroadcast(
            context,
            (taskId + "_snooze").hashCode(),
            snoozeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(title)
            .setContentText(message)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setSound(alarmUri)
            .setVibrate(longArrayOf(0, 1000, 500, 1000, 500, 1000))
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .addAction(android.R.drawable.checkbox_on_background, "Mark Done", donePendingIntent)
            .addAction(android.R.drawable.ic_menu_recent_history, "Snooze 5 Min", snoozePendingIntent)
            .build()

        notificationManager.notify(taskId.hashCode(), notification)
    }

    companion object {
        private var activeRingtone: Ringtone? = null

        fun stopRingtone() {
            try {
                activeRingtone?.let {
                    if (it.isPlaying) {
                        it.stop()
                    }
                }
                activeRingtone = null
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }
}
