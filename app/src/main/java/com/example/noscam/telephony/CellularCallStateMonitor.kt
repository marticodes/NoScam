@file:Suppress("DEPRECATION")

package com.example.noscam.telephony

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.telephony.PhoneStateListener
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.seconds

class CellularCallStateMonitor(
    private val context: Context,
    private val isMonitoringActive: () -> Boolean,
    private val onCallEndedTrigger: () -> Unit,
) {
    private val telephonyManager = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    private var previousCallState = TelephonyManager.CALL_STATE_IDLE
    private var pendingTimerJob: Job? = null
    private var isRegistered = false

    @RequiresApi(Build.VERSION_CODES.S)
    private var telephonyCallback: TelephonyCallback? = null

    private var legacyPhoneStateListener: PhoneStateListener? = null

    fun start() {
        if (isRegistered) return

        val hasPermission = ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.READ_PHONE_STATE,
        ) == PackageManager.PERMISSION_GRANTED

        if (!hasPermission) {
            Log.w(TAG, "Cannot start CellularCallStateMonitor: READ_PHONE_STATE permission missing.")
            return
        }

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val callback = object : TelephonyCallback(), TelephonyCallback.CallStateListener {
                    override fun onCallStateChanged(state: Int) {
                        handleCallStateChange(state)
                    }
                }
                telephonyCallback = callback
                telephonyManager?.registerTelephonyCallback(context.mainExecutor, callback)
            } else {
                val listener = object : PhoneStateListener() {
                    @Deprecated("Deprecated in Java")
                    override fun onCallStateChanged(state: Int, incomingNumber: String?) {
                        handleCallStateChange(state)
                    }
                }
                legacyPhoneStateListener = listener
                telephonyManager?.listen(listener, PhoneStateListener.LISTEN_CALL_STATE)
            }
            isRegistered = true
            Log.d(TAG, "CellularCallStateMonitor started.")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to register call state listener: ${e.message}", e)
        }
    }

    fun stop() {
        if (!isRegistered) return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                telephonyCallback?.let { callback ->
                    telephonyManager?.unregisterTelephonyCallback(callback)
                }
                telephonyCallback = null
            } else {
                legacyPhoneStateListener?.let { listener ->
                    telephonyManager?.listen(listener, PhoneStateListener.LISTEN_NONE)
                }
                legacyPhoneStateListener = null
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error unregistering call state listener: ${e.message}")
        }
        pendingTimerJob?.cancel()
        pendingTimerJob = null
        isRegistered = false
        Log.d(TAG, "CellularCallStateMonitor stopped.")
    }

    private fun handleCallStateChange(newState: Int) {
        Log.d(TAG, "Call state changed: previous=$previousCallState, new=$newState")

        if ((newState == TelephonyManager.CALL_STATE_OFFHOOK) || (newState == TelephonyManager.CALL_STATE_RINGING)) {
            if (pendingTimerJob?.isActive == true) {
                Log.d(TAG, "New call started (state=$newState); cancelling pending 10s post-call timer.")
                pendingTimerJob?.cancel()
                pendingTimerJob = null
            }
        }

        if ((previousCallState == TelephonyManager.CALL_STATE_OFFHOOK) && (newState == TelephonyManager.CALL_STATE_IDLE)) {
            val wasMonitoring = isMonitoringActive()
            Log.d(TAG, "Call ended (OFFHOOK -> IDLE). Was monitoring: $wasMonitoring")
            if (wasMonitoring) {
                pendingTimerJob?.cancel()
                pendingTimerJob = scope.launch {
                    Log.d(TAG, "Starting 10-second post-call timer...")
                    delay(10.seconds)
                    Log.d(TAG, "10-second post-call timer completed. Triggering post-call action (AI voice call placeholder).")
                    onCallEndedTrigger()
                }
            }
        }

        previousCallState = newState
    }

    companion object {
        private const val TAG = "CellularCallStateMonitor"
    }
}
