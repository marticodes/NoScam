package com.example.noscam.voice

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import com.example.noscam.MainActivity
import com.example.noscam.R

object CheckInNotificationManager {
    const val CHANNEL_ID = "noscam_checkin_channel_v2"
    const val NOTIFICATION_ID = 2001

    const val ACTION_ANSWER = "com.example.noscam.ACTION_ANSWER_CHECK_IN"
    const val ACTION_DECLINE = "com.example.noscam.ACTION_DECLINE_CHECK_IN"

    @Volatile
    private var activeRingtone: Ringtone? = null

    fun createNotificationChannel(context: Context) {
        val name = "NoScam Check-in Notifications"
        val descriptionText = "Notifications for post-call safety check-ins"
        val importance = NotificationManager.IMPORTANCE_HIGH

        val ringtoneUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
        val audioAttributes = AudioAttributes.Builder()
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
            .build()

        val channel = NotificationChannel(CHANNEL_ID, name, importance).apply {
            description = descriptionText
            setSound(ringtoneUri, audioAttributes)
        }
        val notificationManager =
            context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.createNotificationChannel(channel)
    }

    @Synchronized
    fun playRingtone(context: Context) {
        try {
            stopRingtone()
            val ringtoneUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            val ringtone = RingtoneManager.getRingtone(context.applicationContext, ringtoneUri)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                ringtone?.isLooping = true
            }
            ringtone?.play()
            activeRingtone = ringtone
            Log.d("CheckInNotificationManager", "Started ringtone playback.")
        } catch (e: Exception) {
            Log.w("CheckInNotificationManager", "Error playing ringtone: ${e.message}")
        }
    }

    @Synchronized
    fun stopRingtone() {
        try {
            activeRingtone?.let { r ->
                if (r.isPlaying) {
                    r.stop()
                }
                Log.d("CheckInNotificationManager", "Stopped ringtone playback.")
            }
        } catch (e: Exception) {
            Log.w("CheckInNotificationManager", "Error stopping ringtone: ${e.message}")
        } finally {
            activeRingtone = null
        }
    }

    fun showCheckInNotification(context: Context) {
        createNotificationChannel(context)

        val ringtoneUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)

        val answerIntent = Intent(context, MainActivity::class.java).apply {
            action = ACTION_ANSWER
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val answerPendingIntent = PendingIntent.getActivity(
            context,
            0,
            answerIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val declineIntent = Intent(context, CheckInReceiver::class.java).apply {
            action = ACTION_DECLINE
        }
        val declinePendingIntent = PendingIntent.getBroadcast(
            context,
            1,
            declineIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("NoScam Check-in")
            .setContentText("It's time for a quick check-in. Would you like to talk?")
            .setStyle(NotificationCompat.BigTextStyle().bigText("It's time for a quick check-in. Would you like to talk?"))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setSound(ringtoneUri)
            .setAutoCancel(true)
            .setContentIntent(answerPendingIntent)
            .addAction(0, "Answer", answerPendingIntent)
            .addAction(0, "Decline", declinePendingIntent)
            .build()

        val notificationManager =
            context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.notify(NOTIFICATION_ID, notification)

        playRingtone(context)
    }

    fun dismissNotification(context: Context) {
        stopRingtone()
        val notificationManager =
            context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.cancel(NOTIFICATION_ID)
    }
}
