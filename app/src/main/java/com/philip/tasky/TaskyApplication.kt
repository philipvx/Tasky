package com.philip.tasky

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import com.google.firebase.FirebaseApp

class TaskyApplication : Application() {

    companion object {
        lateinit var instance: TaskyApplication
            private set
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        
        // Initialize ThemeManager
        com.philip.tasky.ui.theme.ThemeManager.init(this)
        
        // Initialize Firebase
        FirebaseApp.initializeApp(this)
        
        // Create Notification Channel for Android O+
        createNotificationChannel()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channelId = "tasky_deadlines"
            val channelName = "Tasky Deadline Reminders"
            val channelDesc = "Notifies when your tasks/projects are close to deadline"
            val importance = NotificationManager.IMPORTANCE_HIGH
            
            val channel = NotificationChannel(channelId, channelName, importance).apply {
                description = channelDesc
            }
            
            val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            notificationManager.createNotificationChannel(channel)
        }
    }
}
