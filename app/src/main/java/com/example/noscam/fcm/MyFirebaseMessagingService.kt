package com.example.noscam.fcm

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.util.Log
import androidx.core.app.NotificationCompat
import com.example.noscam.MainActivity
import com.example.noscam.R
import com.example.noscam.data.repository.AlertRepository
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class MyFirebaseMessagingService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        Log.d("FCM_TOKEN", "Refreshed FCM token: ${maskToken(token)}")
        registerTokenWithBackend(token)
    }

    private fun maskToken(token: String?): String {
        if (token.isNullOrBlank()) return "null"
        if (token.length <= 12) return token
        return "${token.take(6)}...${token.takeLast(6)}"
    }

    private fun registerTokenWithBackend(token: String) {
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val url = URL("https://noscam-backend.onrender.com/register-token")
                val conn = url.openConnection() as HttpURLConnection
                conn.requestMethod = "POST"
                conn.setRequestProperty("Content-Type", "application/json")
                conn.doOutput = true
                conn.connectTimeout = 3000
                conn.readTimeout = 3000

                val json = JSONObject().apply {
                    put("token", token)
                    put("role", "GRANDDAUGHTER")
                }.toString()

                conn.outputStream.use { os ->
                    os.write(json.toByteArray(Charsets.UTF_8))
                }

                if (conn.responseCode in 200..299) {
                    Log.d(TAG, "Successfully registered FCM token (${maskToken(token)}) with backend as GRANDDAUGHTER")
                } else {
                    Log.w(TAG, "Failed to register FCM token with backend: HTTP ${conn.responseCode}")
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error registering FCM token with backend: ${e.message}")
            }
        }
    }

    override fun onMessageReceived(remoteMessage: RemoteMessage) {
        super.onMessageReceived(remoteMessage)
        Log.d(TAG, "================ FCM MESSAGE RECEIVED ================")
        Log.d(TAG, "From: ${remoteMessage.from}")
        Log.d(TAG, "Message ID: ${remoteMessage.messageId}")
        Log.d(TAG, "Data payload: ${remoteMessage.data}")

        val rawTitle = remoteMessage.data["title"]
            ?: remoteMessage.notification?.title
        val title = if (rawTitle.isNullOrBlank() || rawTitle == "Scam Alert Notice" || rawTitle == "NoScam") {
            "Possibile tentativo di truffa"
        } else {
            rawTitle
        }

        val message = remoteMessage.data["body"]
            ?: remoteMessage.notification?.body
            ?: remoteMessage.data["message"]
            ?: "Rilevata conversazione telefonica altamente sospetta con richiesta di denaro o dati personali."

        val riskLevel = remoteMessage.data["riskLevel"] ?: "HIGH"
        val score = remoteMessage.data["score"]?.toIntOrNull() ?: 0

        Log.d(TAG, "Extracted Notification Title: '$title'")
        Log.d(TAG, "Extracted Notification Body: '$message'")
        Log.d(TAG, "Extracted Risk Level: '$riskLevel', Score: $score")

        // Update in-memory AlertRepository so Granddaughter UI triggers warning popup instantly
        AlertRepository.updateAlert(title, message, riskLevel, score)

        showNotification(title, message, riskLevel, score)
    }

    private fun showNotification(title: String, message: String, riskLevel: String = "HIGH", score: Int = 0) {
        val notificationManager =
            getSystemService(NOTIFICATION_SERVICE) as NotificationManager

        if (!notificationManager.areNotificationsEnabled()) {
            Log.w(TAG, "WARNING: Notifications are DISABLED for this app in Android System Settings!")
        }

        val channel = NotificationChannel(
            CHANNEL_ID,
            "Default Notifications",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Channel for FCM notifications"
            enableVibration(true)
            lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
        }
        notificationManager.createNotificationChannel(channel)
        Log.d(TAG, "Notification Channel '$CHANNEL_ID' ensured/created.")

        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra("title", title)
            putExtra("body", message)
            putExtra("riskLevel", riskLevel)
            putExtra("score", score)
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_ONE_SHOT or PendingIntent.FLAG_IMMUTABLE
        )

        val notificationBuilder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setContentIntent(pendingIntent)

        try {
            val notificationId = System.currentTimeMillis().toInt()
            notificationManager.notify(notificationId, notificationBuilder.build())
            Log.d(TAG, "Successfully posted notification ID: $notificationId with Title: '$title'")
        } catch (e: SecurityException) {
            Log.e(TAG, "SecurityException posting notification (POST_NOTIFICATIONS permission missing?): ${e.message}", e)
        } catch (e: Exception) {
            Log.e(TAG, "Exception posting notification: ${e.message}", e)
        }
        Log.d(TAG, "======================================================")
    }

    companion object {
        private const val TAG = "FCMService"
        private const val CHANNEL_ID = "default_notification_channel"
    }
}
