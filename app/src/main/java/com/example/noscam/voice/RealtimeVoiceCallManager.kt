@file:Suppress("unused", "UNUSED_PARAMETER", "RedundantSuppression", "DEPRECATION", "SameParameterValue")

package com.example.noscam.voice

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import com.example.noscam.data.repository.GptAnalysisRepository
import com.example.noscam.data.repository.GptAnalysisResult
import org.webrtc.AudioSource
import org.webrtc.AudioTrack
import org.webrtc.DataChannel
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpTransceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.util.concurrent.atomic.AtomicBoolean

enum class CallState {
    IDLE,
    CONNECTING,
    CONNECTED,
    DISCONNECTED,
    ERROR
}

class RealtimeVoiceCallManager(context: Context) {

    private val applicationContext: Context = context.applicationContext
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val mainHandler = Handler(Looper.getMainLooper())

    private var factory: PeerConnectionFactory? = null
    private var peerConnection: PeerConnection? = null
    private var audioSource: AudioSource? = null
    private var localAudioTrack: AudioTrack? = null

    private val audioManager = applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private var originalAudioMode: Int = AudioManager.MODE_NORMAL
    private var originalSpeakerOn: Boolean = false

    @Volatile
    private var isDestroyed = false

    @Volatile
    private var isCleaningUp = false

    @Volatile
    private var startingCallId = 0L

    @Volatile
    private var currentCallId = 0L

    private var startCallJob: Job? = null

    @Volatile
    private var activeBackendConnection: HttpURLConnection? = null

    @Volatile
    private var iceGatheringListener: ((PeerConnection.IceGatheringState) -> Unit)? = null

    private val terminalCallbackGuard = AtomicBoolean(false)

    @Volatile
    private var pendingOnSuccess: (() -> Unit)? = null

    @Volatile
    private var pendingOnError: ((String) -> Unit)? = null

    private var connectionTimeoutRunnable: Runnable? = null
    private var disconnectionRecoveryRunnable: Runnable? = null

    private val _callState = MutableStateFlow(CallState.IDLE)
    val callState: StateFlow<CallState> = _callState.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    @Synchronized
    fun startCall(
        analysis: GptAnalysisResult? = GptAnalysisRepository.latestAnalysis.value,
        onSuccess: (() -> Unit)? = null,
        onError: ((String) -> Unit)? = null
    ) {
        if (isDestroyed) {
            Log.e(TAG, "Cannot start call: RealtimeVoiceCallManager is permanently destroyed.")
            val msg = "Manager is permanently destroyed."
            mainHandler.post { onError?.invoke(msg) }
            return
        }

        if (isCleaningUp || startingCallId != 0L || _callState.value == CallState.CONNECTING || _callState.value == CallState.CONNECTED) {
            Log.w(TAG, "Cannot start call: Previous call active, connecting, or cleaning up.")
            val msg = "Call is already active, connecting, or cleaning up."
            mainHandler.post { onError?.invoke(msg) }
            return
        }

        val callId = ++currentCallId
        startingCallId = callId
        _callState.value = CallState.CONNECTING
        _errorMessage.value = null

        terminalCallbackGuard.set(false)
        pendingOnSuccess = onSuccess
        pendingOnError = onError

        startCallJob = scope.launch {
            try {
                verifyCallSession(callId)
                checkMicrophonePermission()
                configureAudioMode()
                initializePeerConnectionFactory()

                verifyCallSession(callId)
                createPeerConnection(callId)

                verifyCallSession(callId)
                val initialOffer = generateSdpOffer(callId)

                verifyCallSession(callId)
                setLocalDescription(callId, initialOffer)

                verifyCallSession(callId)
                val gatheredOffer = waitForIceGathering(callId)

                verifyCallSession(callId)
                val answerSdpText = sendSdpOfferToBackend(gatheredOffer.description, analysis)
                val answerSdp = SessionDescription(SessionDescription.Type.ANSWER, answerSdpText)

                verifyCallSession(callId)
                setRemoteDescription(callId, answerSdp)

                verifyCallSession(callId)

                Log.d(TAG, "Remote SDP answer applied for session $callId. Starting ICE connection establishment timer (${ICE_CONNECTION_TIMEOUT_MS}ms)...")
                scheduleConnectionTimeout(callId)

            } catch (e: CancellationException) {
                Log.d(TAG, "Startup coroutine cancelled for session $callId.")
                cleanupResources(callId)
                throw e
            } catch (e: Exception) {
                if (!isActive) {
                    // The user ended the call while startup was in progress (e.g. the backend
                    // request was aborted by stopCall). This is not an error to report.
                    Log.d(TAG, "Startup for session $callId ended after cancellation: ${e.message}")
                    cleanupResources(callId)
                    return@launch
                }
                if (callId == currentCallId) {
                    Log.e(TAG, "Failed to start voice call (session $callId): ${e.message}", e)
                    val msg = if (e is SocketTimeoutException) {
                        "The server did not respond in time (it may be waking up). Please try again."
                    } else {
                        e.localizedMessage ?: "Failed to establish voice call."
                    }
                    _errorMessage.value = msg
                    _callState.value = CallState.ERROR
                    fireErrorCallback(msg)
                    cleanupResources(callId)
                }
            } finally {
                synchronized(this@RealtimeVoiceCallManager) {
                    if (startingCallId == callId) {
                        startingCallId = 0L
                    }
                }
            }
        }
    }

    /**
     * Ends the current call.
     *
     * @param userInitiated true when the user pressed End/Close. After cleanup the state returns
     * to IDLE so the UI hides the session card and shows the start button again. Internal
     * teardowns (timeouts, ICE failures) pass false so the ERROR/DISCONNECTED state and its
     * message stay visible until the user dismisses them.
     */
    @Synchronized
    fun stopCall(userInitiated: Boolean = true) {
        val callId = currentCallId
        Log.d(TAG, "Stopping WebRTC voice call (session $callId, userInitiated=$userInitiated).")

        isCleaningUp = true

        val jobToCancel = startCallJob
        startCallJob = null
        jobToCancel?.cancel()
        abortBackendRequest()

        cancelTimers()
        if (_callState.value != CallState.DISCONNECTED && _callState.value != CallState.ERROR) {
            _callState.value = CallState.DISCONNECTED
        }

        mainHandler.post {
            cleanupResources(callId)
            if (userInitiated && callId == currentCallId) {
                _callState.value = CallState.IDLE
                _errorMessage.value = null
            }
        }
    }

    /**
     * A blocking HTTP read is not interrupted by coroutine cancellation, so with a long
     * read timeout the startup coroutine could keep the manager busy for up to a minute
     * after the user ends the call. Disconnecting the connection aborts the read.
     * disconnect() closes the socket, so it is done off the main thread.
     */
    private fun abortBackendRequest() {
        val conn = activeBackendConnection ?: return
        activeBackendConnection = null
        Thread {
            try {
                conn.disconnect()
            } catch (e: Exception) {
                Log.w(TAG, "Error aborting backend request: ${e.message}")
            }
        }.start()
    }

    @Synchronized
    fun destroy() {
        Log.d(TAG, "Permanently destroying RealtimeVoiceCallManager.")
        isDestroyed = true
        val callId = currentCallId

        val jobToCancel = startCallJob
        startCallJob = null
        jobToCancel?.cancel()
        abortBackendRequest()

        cancelTimers()
        cleanupResources(callId)

        try {
            factory?.dispose()
            factory = null
        } catch (e: Exception) {
            Log.w(TAG, "Error disposing PeerConnectionFactory: ${e.message}")
        }

        scope.cancel()
    }

    private fun verifyCallSession(callId: Long) {
        if (callId != currentCallId || isDestroyed || !scope.isActive) {
            throw CancellationException("Call session $callId is no longer active.")
        }
    }

    private fun fireSuccessCallback() {
        if (terminalCallbackGuard.compareAndSet(false, true)) {
            val cb = pendingOnSuccess
            pendingOnSuccess = null
            pendingOnError = null
            if (cb != null) {
                mainHandler.post { cb.invoke() }
            }
        }
    }

    private fun fireErrorCallback(msg: String) {
        if (terminalCallbackGuard.compareAndSet(false, true)) {
            val cb = pendingOnError
            pendingOnError = null
            pendingOnSuccess = null
            if (cb != null) {
                mainHandler.post { cb.invoke(msg) }
            }
        }
    }

    private fun scheduleConnectionTimeout(callId: Long) {
        cancelConnectionTimeout()
        val runnable = Runnable {
            if (callId == currentCallId && _callState.value != CallState.CONNECTED) {
                Log.e(TAG, "ICE connection establishment timed out after ${ICE_CONNECTION_TIMEOUT_MS}ms for session $callId.")
                val msg = "Connection timed out waiting for media session."
                _errorMessage.value = msg
                _callState.value = CallState.ERROR
                fireErrorCallback(msg)
                scope.launch {
                    stopCall(userInitiated = false)
                }
            }
        }
        connectionTimeoutRunnable = runnable
        mainHandler.postDelayed(runnable, ICE_CONNECTION_TIMEOUT_MS)
    }

    private fun cancelConnectionTimeout() {
        connectionTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }
        connectionTimeoutRunnable = null
    }

    private fun scheduleDisconnectionRecovery(callId: Long) {
        cancelDisconnectionRecovery()
        val runnable = Runnable {
            if (callId == currentCallId && _callState.value != CallState.CONNECTED) {
                Log.w(TAG, "ICE disconnection recovery timed out after ${ICE_DISCONNECT_RECOVERY_TIMEOUT_MS}ms for session $callId.")
                val msg = "Call disconnected due to network interruption."
                _errorMessage.value = msg
                _callState.value = CallState.DISCONNECTED
                scope.launch {
                    stopCall(userInitiated = false)
                }
            }
        }
        disconnectionRecoveryRunnable = runnable
        mainHandler.postDelayed(runnable, ICE_DISCONNECT_RECOVERY_TIMEOUT_MS)
    }

    private fun cancelDisconnectionRecovery() {
        disconnectionRecoveryRunnable?.let { mainHandler.removeCallbacks(it) }
        disconnectionRecoveryRunnable = null
    }

    private fun cancelTimers() {
        cancelConnectionTimeout()
        cancelDisconnectionRecovery()
    }

    private fun checkMicrophonePermission() {
        val hasPermission = ContextCompat.checkSelfPermission(
            applicationContext,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        if (!hasPermission) {
            throw SecurityException("Microphone permission (android.permission.RECORD_AUDIO) is missing.")
        }
    }

    @Suppress("DEPRECATION")
    private fun configureAudioMode() {
        try {
            audioManager?.let { am ->
                originalAudioMode = am.mode
                originalSpeakerOn = am.isSpeakerphoneOn
                am.mode = AudioManager.MODE_IN_COMMUNICATION

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    try {
                        val devices = am.availableCommunicationDevices
                        val speakerDevice = devices.find { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                        if (speakerDevice != null) {
                            val success = am.setCommunicationDevice(speakerDevice)
                            Log.d(TAG, "Set communication device to speaker: $success")
                        } else {
                            am.isSpeakerphoneOn = true
                        }
                    } catch (t: Throwable) {
                        Log.w(TAG, "Failed to set communication device: ${t.message}")
                        am.isSpeakerphoneOn = true
                    }
                } else {
                    am.isSpeakerphoneOn = true
                }
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Error configuring audio mode: ${t.message}", t)
        }
    }

    @Suppress("DEPRECATION")
    private fun restoreAudioMode() {
        try {
            audioManager?.let { am ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    try {
                        am.clearCommunicationDevice()
                    } catch (_: Throwable) {}
                }
                am.isSpeakerphoneOn = originalSpeakerOn
                am.mode = originalAudioMode
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Error restoring audio mode: ${t.message}")
        }
    }

    private fun initializePeerConnectionFactory() {
        if (factory != null) return

        val initOptions = PeerConnectionFactory.InitializationOptions.builder(applicationContext)
            .setEnableInternalTracer(false)
            .createInitializationOptions()
        PeerConnectionFactory.initialize(initOptions)

        val options = PeerConnectionFactory.Options()
        factory = PeerConnectionFactory.builder()
            .setOptions(options)
            .createPeerConnectionFactory()
    }

    private fun createPeerConnection(activeCallId: Long) {
        val pcf = factory ?: throw IllegalStateException("PeerConnectionFactory is not initialized")

        val iceServers = listOf(
            PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer(),
            PeerConnection.IceServer.builder("stun:stun1.l.google.com:19302").createIceServer(),
            PeerConnection.IceServer.builder("stun:stun.stunprotocol.org:3478").createIceServer()
        )
        val rtcConfig = PeerConnection.RTCConfiguration(iceServers).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
        }

        val observer = object : PeerConnection.Observer {
            override fun onSignalingChange(state: PeerConnection.SignalingState?) {
                Log.d(TAG, "SignalingState changed: $state")
            }

            override fun onIceConnectionChange(state: PeerConnection.IceConnectionState?) {
                Log.d(TAG, "IceConnectionState changed: $state (session $activeCallId)")
                if (activeCallId != currentCallId) return

                when (state) {
                    PeerConnection.IceConnectionState.CONNECTED,
                    PeerConnection.IceConnectionState.COMPLETED -> {
                        cancelConnectionTimeout()
                        cancelDisconnectionRecovery()
                        _callState.value = CallState.CONNECTED
                        fireSuccessCallback()
                    }
                    PeerConnection.IceConnectionState.CHECKING -> {
                        _callState.value = CallState.CONNECTING
                    }
                    PeerConnection.IceConnectionState.DISCONNECTED -> {
                        Log.w(TAG, "ICE entered DISCONNECTED. Starting recovery grace period (${ICE_DISCONNECT_RECOVERY_TIMEOUT_MS}ms)...")
                        scheduleDisconnectionRecovery(activeCallId)
                    }
                    PeerConnection.IceConnectionState.FAILED,
                    PeerConnection.IceConnectionState.CLOSED -> {
                        cancelTimers()
                        if (_callState.value != CallState.DISCONNECTED && _callState.value != CallState.IDLE) {
                            val msg = "ICE connection failed."
                            _errorMessage.value = msg
                            _callState.value = CallState.ERROR
                            fireErrorCallback(msg)
                            scope.launch {
                                stopCall(userInitiated = false)
                            }
                        }
                    }
                    else -> {}
                }
            }

            override fun onIceConnectionReceivingChange(receiving: Boolean) {}

            override fun onIceGatheringChange(state: PeerConnection.IceGatheringState?) {
                Log.d(TAG, "IceGatheringState changed: $state (session $activeCallId)")
                if (activeCallId != currentCallId) return
                if (state != null) {
                    // Do not take the manager lock here. This runs on WebRTC's signaling thread,
                    // and another thread may hold the lock while calling into PeerConnection
                    // (which waits for this same signaling thread), causing a deadlock.
                    // iceGatheringListener is @Volatile, so reading it without the lock is safe.
                    val listener = iceGatheringListener
                    listener?.invoke(state)
                }
            }

            override fun onIceCandidate(candidate: IceCandidate?) {
                Log.d(TAG, "New ICE candidate generated.")
            }

            override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>?) {}

            override fun onAddStream(stream: MediaStream?) {}

            override fun onRemoveStream(stream: MediaStream?) {}

            override fun onDataChannel(channel: DataChannel?) {}

            override fun onRenegotiationNeeded() {}

            override fun onTrack(transceiver: RtpTransceiver?) {
                val track = transceiver?.receiver?.track()
                Log.d(TAG, "Remote track received: kind=${track?.kind()}, id=${track?.id()}")
                if (track is AudioTrack) {
                    track.setEnabled(true)
                    Log.d(TAG, "Remote AudioTrack enabled.")
                }
            }
        }

        val createdPc = pcf.createPeerConnection(rtcConfig, observer)
            ?: throw IllegalStateException("Failed to create PeerConnection")

        synchronized(this@RealtimeVoiceCallManager) {
            if (activeCallId != currentCallId || isDestroyed) {
                createdPc.close()
                createdPc.dispose()
                throw CancellationException("Session $activeCallId was cancelled during PeerConnection creation.")
            }
            peerConnection = createdPc
        }

        val audioConstraints = MediaConstraints().apply {
            mandatory.add(MediaConstraints.KeyValuePair("googEchoCancellation", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("googAutoGainControl", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("googHighpassFilter", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("googNoiseSuppression", "true"))
        }
        audioSource = pcf.createAudioSource(audioConstraints)
        localAudioTrack = pcf.createAudioTrack(AUDIO_TRACK_ID, audioSource).apply {
            setEnabled(true)
        }

        peerConnection?.addTrack(localAudioTrack, listOf(STREAM_ID))
    }

    private fun <T> safeResumeContinuation(
        cont: CancellableContinuation<T>,
        resumedGuard: AtomicBoolean,
        result: Result<T>
    ) {
        if (resumedGuard.compareAndSet(false, true)) {
            if (cont.isActive) {
                cont.resumeWith(result)
            }
        }
    }

    private suspend fun generateSdpOffer(activeCallId: Long): SessionDescription = suspendCancellableCoroutine { cont ->
        verifyCallSession(activeCallId)
        val guard = AtomicBoolean(false)
        val pc = peerConnection
        if (pc == null) {
            safeResumeContinuation(cont, guard, Result.failure(IllegalStateException("PeerConnection is null")))
            return@suspendCancellableCoroutine
        }

        val mediaConstraints = MediaConstraints().apply {
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", "false"))
        }

        pc.createOffer(object : SimpleSdpObserver() {
            override fun onCreateSuccess(sdp: SessionDescription?) {
                if (sdp != null) {
                    safeResumeContinuation(cont, guard, Result.success(sdp))
                } else {
                    safeResumeContinuation(cont, guard, Result.failure(Exception("Generated SDP offer is null")))
                }
            }

            override fun onCreateFailure(reason: String?) {
                safeResumeContinuation(cont, guard, Result.failure(Exception("Failed to create SDP offer: $reason")))
            }
        }, mediaConstraints)
    }

    private suspend fun setLocalDescription(activeCallId: Long, sdp: SessionDescription): Unit = suspendCancellableCoroutine { cont ->
        verifyCallSession(activeCallId)
        val guard = AtomicBoolean(false)
        val pc = peerConnection
        if (pc == null) {
            safeResumeContinuation(cont, guard, Result.failure(IllegalStateException("PeerConnection is null")))
            return@suspendCancellableCoroutine
        }

        pc.setLocalDescription(object : SimpleSdpObserver() {
            override fun onSetSuccess() {
                safeResumeContinuation(cont, guard, Result.success(Unit))
            }

            override fun onSetFailure(reason: String?) {
                safeResumeContinuation(cont, guard, Result.failure(Exception("Failed to set local description: $reason")))
            }
        }, sdp)
    }

    private suspend fun waitForIceGathering(activeCallId: Long): SessionDescription = suspendCancellableCoroutine { cont ->
        verifyCallSession(activeCallId)
        val guard = AtomicBoolean(false)
        val pc = peerConnection
        if (pc == null) {
            safeResumeContinuation(cont, guard, Result.failure(IllegalStateException("PeerConnection is null")))
            return@suspendCancellableCoroutine
        }

        var timeoutRunnable: Runnable? = null

        fun completeGathering(result: Result<SessionDescription>) {
            timeoutRunnable?.let { mainHandler.removeCallbacks(it) }
            synchronized(this@RealtimeVoiceCallManager) {
                iceGatheringListener = null
            }
            safeResumeContinuation(cont, guard, result)
        }

        val runnable = Runnable {
            val currentSdp = pc.localDescription
            if (currentSdp != null) {
                Log.d(TAG, "ICE gathering timed out, proceeding with gathered candidates.")
                completeGathering(Result.success(currentSdp))
            } else {
                completeGathering(Result.failure(Exception("ICE gathering timed out and local description is null.")))
            }
        }
        timeoutRunnable = runnable

        synchronized(this@RealtimeVoiceCallManager) {
            iceGatheringListener = { state ->
                if (state == PeerConnection.IceGatheringState.COMPLETE) {
                    val currentSdp = pc.localDescription
                    if (currentSdp != null) {
                        completeGathering(Result.success(currentSdp))
                    } else {
                        completeGathering(Result.failure(IllegalStateException("Local description is null after ICE gathering.")))
                    }
                }
            }
        }

        // Called outside the manager lock: PeerConnection calls block until WebRTC's signaling
        // thread answers, and that thread may itself be waiting for the lock (deadlock).
        // If gathering completes between registering the listener and this check, both paths
        // call completeGathering, and the guard makes sure the continuation resumes only once.
        if (pc.iceGatheringState() == PeerConnection.IceGatheringState.COMPLETE) {
            val currentSdp = pc.localDescription
            if (currentSdp != null) {
                completeGathering(Result.success(currentSdp))
            } else {
                completeGathering(Result.failure(IllegalStateException("Local description is null")))
            }
            return@suspendCancellableCoroutine
        }

        mainHandler.postDelayed(runnable, ICE_GATHERING_TIMEOUT_MS)

        cont.invokeOnCancellation {
            mainHandler.removeCallbacks(runnable)
            synchronized(this@RealtimeVoiceCallManager) {
                iceGatheringListener = null
            }
        }
    }

    private suspend fun setRemoteDescription(activeCallId: Long, sdp: SessionDescription): Unit = suspendCancellableCoroutine { cont ->
        verifyCallSession(activeCallId)
        val guard = AtomicBoolean(false)
        val pc = peerConnection
        if (pc == null) {
            safeResumeContinuation(cont, guard, Result.failure(IllegalStateException("PeerConnection is null")))
            return@suspendCancellableCoroutine
        }

        pc.setRemoteDescription(object : SimpleSdpObserver() {
            override fun onSetSuccess() {
                safeResumeContinuation(cont, guard, Result.success(Unit))
            }

            override fun onSetFailure(reason: String?) {
                safeResumeContinuation(cont, guard, Result.failure(Exception("Failed to set remote description: $reason")))
            }
        }, sdp)
    }

    private suspend fun sendSdpOfferToBackend(
        offerSdpText: String,
        analysis: GptAnalysisResult? = null
    ): String = withContext(Dispatchers.IO) {
        var conn: HttpURLConnection? = null
        try {
            val url = URL(BACKEND_URL)
            conn = url.openConnection() as HttpURLConnection
            activeBackendConnection = conn
            conn.requestMethod = "POST"
            conn.setRequestProperty("Content-Type", "application/json")
            conn.doOutput = true
            conn.connectTimeout = 5000
            // The backend runs on Render's free tier, which sleeps when idle and takes
            // ~30-60s to wake up. A short read timeout fails every call made while it sleeps.
            conn.readTimeout = BACKEND_READ_TIMEOUT_MS

            val jsonPayload = JSONObject().apply {
                put("sdp", offerSdpText)
                analysis?.let { gpt ->
                    put("context", JSONObject().apply {
                        put("riskLevel", gpt.riskLevel)
                        put("reason", gpt.reason)
                        put("indicators", JSONArray(gpt.indicators))
                        put("confidence", gpt.confidence)
                    })
                    // The backend's /live-session reads `caseContext` with snake_case keys
                    // (see sanitizeCaseContext in backend/server.js) and ignores `context`.
                    put("caseContext", JSONObject().apply {
                        put("risk_level", gpt.riskLevel)
                        put("reason", gpt.reason)
                        put("indicators", JSONArray(gpt.indicators))
                    })
                }
            }.toString()

            conn.outputStream.use { os ->
                os.write(jsonPayload.toByteArray(Charsets.UTF_8))
            }

            val responseCode = conn.responseCode
            val responseText = if (responseCode in 200..299) {
                conn.inputStream.bufferedReader().use { it.readText() }
            } else {
                val errorBody = conn.errorStream?.bufferedReader()?.use { it.readText() } ?: ""
                throw Exception("Backend negotiation error HTTP $responseCode: $errorBody")
            }

            val jsonResponse = JSONObject(responseText)
            val success = jsonResponse.optBoolean("success", true)

            if (!success) {
                val errorMsg = jsonResponse.optString("error", "Backend returned failure")
                throw Exception("Backend error: $errorMsg")
            }

            val transportObj = jsonResponse.optJSONObject("transport")
            val answerSdp = transportObj?.optString("sdp") ?: jsonResponse.optString("sdp")

            if (answerSdp.isNullOrBlank()) {
                throw Exception("Backend response missing remote SDP answer")
            }

            answerSdp
        } finally {
            if (activeBackendConnection === conn) {
                activeBackendConnection = null
            }
            conn?.disconnect()
        }
    }

    @Synchronized
    private fun cleanupResources(forCallId: Long = currentCallId) {
        if (forCallId != currentCallId && forCallId != 0L) {
            Log.d(TAG, "Ignoring cleanup for obsolete call session $forCallId (current is $currentCallId)")
            return
        }

        if (peerConnection == null && audioSource == null && localAudioTrack == null) {
            Log.d(TAG, "Resources already cleaned up for session $forCallId.")
            synchronized(this) {
                if (startingCallId == forCallId) {
                    startingCallId = 0L
                }
            }
            isCleaningUp = false
            return
        }

        try {
            cancelTimers()
            synchronized(this) {
                iceGatheringListener = null
            }

            try {
                localAudioTrack?.setEnabled(false)
                localAudioTrack?.dispose()
            } catch (e: Exception) {
                Log.w(TAG, "Error disposing localAudioTrack: ${e.message}")
            } finally {
                localAudioTrack = null
            }

            try {
                audioSource?.dispose()
            } catch (e: Exception) {
                Log.w(TAG, "Error disposing audioSource: ${e.message}")
            } finally {
                audioSource = null
            }

            try {
                peerConnection?.close()
                peerConnection?.dispose()
            } catch (e: Exception) {
                Log.w(TAG, "Error closing PeerConnection: ${e.message}")
            } finally {
                peerConnection = null
            }

            restoreAudioMode()
        } finally {
            synchronized(this) {
                if (startingCallId == forCallId) {
                    startingCallId = 0L
                }
            }
            isCleaningUp = false
        }
    }

    private open class SimpleSdpObserver : SdpObserver {
        override fun onCreateSuccess(sdp: SessionDescription?) {}
        override fun onSetSuccess() {}
        override fun onCreateFailure(reason: String?) {}
        override fun onSetFailure(reason: String?) {}
    }

    companion object {
        private const val TAG = "RealtimeVoiceCallManager"
        private const val BACKEND_URL = "https://noscam-backend.onrender.com/live-session"
        private const val AUDIO_TRACK_ID = "ARDAMSa0"
        private const val STREAM_ID = "ARDAMS"
        private const val BACKEND_READ_TIMEOUT_MS = 60_000
        private const val ICE_GATHERING_TIMEOUT_MS = 5000L
        private const val ICE_CONNECTION_TIMEOUT_MS = 15000L
        private const val ICE_DISCONNECT_RECOVERY_TIMEOUT_MS = 5000L
    }
}
