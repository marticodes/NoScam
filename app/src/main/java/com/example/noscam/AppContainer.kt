package com.example.noscam

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import com.example.noscam.data.repository.AuthRepository
import com.example.noscam.data.repository.FamilyRepository

/** Dependency container initializing mock repositories. */
class AppContainer {
    val authRepository = AuthRepository()
    val familyRepository = FamilyRepository()
}

class SafetyApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer()
        createNotificationChannel()
    }

    private fun createNotificationChannel() {
        val name = "Default Notifications"
        val descriptionText = "Channel for safety and scam alert notifications"
        val importance = NotificationManager.IMPORTANCE_HIGH
        val channel = NotificationChannel("default_notification_channel", name, importance).apply {
            description = descriptionText
            enableVibration(true)
            lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
        }
        val notificationManager: NotificationManager =
            getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.createNotificationChannel(channel)
    }
}
