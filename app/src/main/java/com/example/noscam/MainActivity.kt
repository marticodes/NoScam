package com.example.noscam

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import com.example.noscam.data.repository.AlertRepository
import com.example.noscam.ui.navigation.AppRoot
import com.example.noscam.ui.theme.SafetyCheckInTheme
import com.example.noscam.voice.CheckInManager
import com.example.noscam.voice.CheckInNotificationManager
import com.google.firebase.messaging.FirebaseMessaging

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        handleIntentData(intent)

        FirebaseMessaging.getInstance().token.addOnCompleteListener { task ->
            if (!task.isSuccessful) {
                Log.w("FCM_TOKEN", "Fetching FCM registration token failed", task.exception)
                return@addOnCompleteListener
            }
            val token = task.result
            Log.d("FCM_TOKEN", "FCM Registration Token: $token")
        }

        val container = (application as SafetyApp).container
        setContent {
            SafetyCheckInTheme {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    val permissionLauncher = rememberLauncherForActivityResult(
                        contract = ActivityResultContracts.RequestPermission(),
                    ) { _ -> }
                    LaunchedEffect(Unit) {
                        permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
                AppRoot(container)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntentData(intent)
    }

    private fun handleIntentData(intent: Intent?) {
        val action = intent?.action
        if (action == CheckInNotificationManager.ACTION_ANSWER) {
            CheckInNotificationManager.dismissNotification(this)
            CheckInManager.answerCheckIn()
        } else if (action == CheckInNotificationManager.ACTION_DECLINE) {
            CheckInNotificationManager.dismissNotification(this)
            CheckInManager.declineCheckIn()
        }

        val title = intent?.getStringExtra("title")
        val body = intent?.getStringExtra("body")
        val riskLevel = intent?.getStringExtra("riskLevel")
        val score = intent?.getIntExtra("score", 0) ?: 0
        if (!title.isNullOrBlank() && !body.isNullOrBlank()) {
            AlertRepository.updateAlert(title, body, riskLevel ?: "HIGH", score)
        }
    }
}
