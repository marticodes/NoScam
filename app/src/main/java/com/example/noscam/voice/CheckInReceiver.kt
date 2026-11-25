package com.example.noscam.voice

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

class CheckInReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        Log.d("CheckInReceiver", "Broadcast received with action: ${intent?.action}")
        if (intent?.action == CheckInNotificationManager.ACTION_DECLINE) {
            CheckInNotificationManager.dismissNotification(context)
            CheckInManager.declineCheckIn()
        }
    }
}
