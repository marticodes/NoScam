@file:Suppress("unused", "UNUSED_PARAMETER", "RedundantSuppression", "DEPRECATION", "SameParameterValue")

package com.example.noscam.ui.grandma

import android.Manifest
import android.content.pm.PackageManager
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.noscam.data.repository.GptAnalysisRepository
import com.example.noscam.detection.RiskLevel
import com.example.noscam.detection.ScamAnalysisResult
import com.example.noscam.detection.ScamDetectionEngine
import com.example.noscam.speech.SpeechToTextManager
import com.example.noscam.telephony.CellularCallStateMonitor
import com.example.noscam.voice.CheckInManager
import com.example.noscam.voice.CheckInNotificationManager
import com.example.noscam.voice.ConversationTurn
import com.example.noscam.voice.NativeVoiceConversationManager
import com.example.noscam.voice.NativeVoiceState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.time.Duration.Companion.seconds
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

@Composable
fun GrandmaScreen(onSignOut: () -> Unit = {}) {
    var isListening by remember { mutableStateOf(false) }
    var speechError by remember { mutableStateOf<String?>(null) }

    var finalizedText by remember { mutableStateOf("") }
    var partialText by remember { mutableStateOf("") }

    val detectionEngine = remember { ScamDetectionEngine() }
    val analysisResult: ScamAnalysisResult = remember(finalizedText) {
        detectionEngine.analyze(finalizedText)
    }

    val gptAnalysis by GptAnalysisRepository.latestAnalysis.collectAsState()

    var consecutiveHighCount by remember { mutableIntStateOf(0) }
    var lastEvaluatedAnalysis by remember { mutableStateOf<com.example.noscam.data.repository.GptAnalysisResult?>(null) }
    var hasNotifiedForSession by remember { mutableStateOf(false) }

    var isGranddaughterNotified by remember { mutableStateOf(false) }
    var isSendingAlert by remember { mutableStateOf(false) }

    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    val currentEffectiveRisk = remember(gptAnalysis) {
        when (gptAnalysis?.riskLevel?.uppercase()) {
            "HIGH" -> RiskLevel.HIGH
            "MEDIUM" -> RiskLevel.MEDIUM
            else -> RiskLevel.LOW
        }
    }

    LaunchedEffect(gptAnalysis) {
        val current = gptAnalysis
        if (current != null && current != lastEvaluatedAnalysis) {
            lastEvaluatedAnalysis = current
            val level = current.riskLevel.uppercase()
            if (level == "HIGH") {
                consecutiveHighCount += 1
                Log.d("GrandmaScreen", "GPT returned HIGH ($consecutiveHighCount/2 consecutive)")
            } else {
                consecutiveHighCount = 0
                Log.d("GrandmaScreen", "GPT returned $level. Resetting consecutive HIGH count to 0")
            }
        }
    }

    // Register Grandma's FCM token
    LaunchedEffect(Unit) {
        try {
            com.google.firebase.messaging.FirebaseMessaging.getInstance().token.addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    val token = task.result
                    kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch {
                        try {
                            val url = URL("https://noscam-backend.onrender.com/register-token")
                            val conn = url.openConnection() as HttpURLConnection
                            conn.requestMethod = "POST"
                            conn.setRequestProperty("Content-Type", "application/json")
                            conn.doOutput = true
                            val json = JSONObject().apply {
                                put("token", token)
                                put("role", "GRANDMA")
                            }.toString()
                            conn.outputStream.use { it.write(json.toByteArray(Charsets.UTF_8)) }
                            conn.responseCode
                        } catch (_: Exception) {}
                    }
                }
            }
        } catch (_: Exception) {}
    }

    // Automatically send notification to Granddaughter ONLY after TWO consecutive GPT HIGH results
    LaunchedEffect(consecutiveHighCount, isSendingAlert, hasNotifiedForSession) {
        if (consecutiveHighCount >= 2 && !hasNotifiedForSession && !isSendingAlert) {
            val title = "Possibile tentativo di truffa"
            val body = gptAnalysis?.reason?.takeIf { it.isNotBlank() }
                ?: "Rilevata conversazione telefonica altamente sospetta con richiesta di denaro o dati personali."

            isSendingAlert = true
            scope.launch {
                val result = sendScamAlertApi(
                    title = title,
                    body = body,
                    riskLevel = "HIGH",
                    score = analysisResult.score
                )
                result.fold(
                    onSuccess = {
                        hasNotifiedForSession = true
                        isGranddaughterNotified = true
                        isSendingAlert = false
                        Log.d("GrandmaScreen", "Notification successfully sent after 2 consecutive HIGH results.")
                    },
                    onFailure = { error ->
                        isSendingAlert = false
                        Log.e("GrandmaScreen", "Failed to send alert notification: ${error.message}")
                    }
                )
            }
        }
    }

    val nativeVoiceManager = remember { NativeVoiceConversationManager(context) }
    val nativeVoiceState by nativeVoiceManager.state.collectAsState()
    val nativeVoiceError by nativeVoiceManager.errorMessage.collectAsState()
    val nativeVoiceTranscript by nativeVoiceManager.transcript.collectAsState()
    val isIncomingCheckIn by CheckInManager.incomingCheckIn.collectAsState()

    val callStateMonitor = remember {
        CellularCallStateMonitor(
            context = context,
            isMonitoringActive = { isListening },
            onCallEndedTrigger = {
                Log.d("GrandmaScreen", "Cellular call ended & 10s passed. Triggering check-in notification.")
                CheckInNotificationManager.showCheckInNotification(context)
                CheckInManager.triggerIncomingCheckIn()
            }
        ).apply {
            start()
        }
    }

    val speechManager = remember {
        SpeechToTextManager(context).apply {
            onPartialResult = { partial ->
                Log.d("GrandmaScreen", "onPartialResult callback: '$partial'")
                partialText = partial
            }
            onFinalResult = { text ->
                Log.d("GrandmaScreen", "onFinalResult callback: '$text'")
                finalizedText = if (finalizedText.isBlank()) text else "$finalizedText $text"
            }
            onErrorCallback = { err ->
                Log.e("GrandmaScreen", "onErrorCallback: '$err'")
                speechError = err
                Toast.makeText(context, err, Toast.LENGTH_SHORT).show()
            }
            onListeningStateChanged = { active ->
                Log.d("GrandmaScreen", "onListeningStateChanged: active=$active")
                isListening = active
                if (!active) {
                    isGranddaughterNotified = false
                    hasNotifiedForSession = false
                    consecutiveHighCount = 0
                    lastEvaluatedAnalysis = null
                }
            }
        }
    }

    var testingTriggerJob by remember { mutableStateOf<Job?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            testingTriggerJob?.cancel()
            callStateMonitor.stop()
            speechManager.destroy()
            nativeVoiceManager.destroy()
        }
    }

    LaunchedEffect(Unit) {
        CheckInManager.startVoiceCallEvent.collect {
            Log.d("GrandmaScreen", "Received startVoiceCallEvent. Starting native AI voice conversation.")
            val latestGpt = GptAnalysisRepository.latestAnalysis.value
            nativeVoiceManager.startConversation(latestGpt)
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val audioGranted = permissions[Manifest.permission.RECORD_AUDIO]
            ?: (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
        val phoneGranted = permissions[Manifest.permission.READ_PHONE_STATE]
            ?: (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED)

        if (audioGranted) {
            speechError = null
            speechManager.startListening()
            if (phoneGranted) {
                callStateMonitor.start()
            }
        } else {
            isListening = false
            speechError = "Microphone permission is required to recognize speech."
            Toast.makeText(context, "Microphone permission is required to recognize speech", Toast.LENGTH_SHORT).show()
        }
    }

    fun toggleListening() {
        if (isListening) {
            speechManager.stopListening()
            speechError = null
            isGranddaughterNotified = false
            hasNotifiedForSession = false
            consecutiveHighCount = 0
            lastEvaluatedAnalysis = null

            // TEMPORARY TESTING TRIGGER: Wait 10s after Stop Listening, then trigger post-call check-in & ringtone notification
            testingTriggerJob?.cancel()
            testingTriggerJob = scope.launch {
                Log.d("GrandmaScreen", "[TEST MODE] Stop Listening pressed. Waiting 10s before check-in notification...")
                Toast.makeText(context, "[TEST MODE] Stop Listening pressed. Check-in notification in 10s...", Toast.LENGTH_SHORT).show()
                delay(10.seconds)
                Log.d("GrandmaScreen", "[TEST MODE] 10s elapsed. Triggering check-in notification & ringtone.")
                CheckInNotificationManager.showCheckInNotification(context)
                CheckInManager.triggerIncomingCheckIn()
            }
        } else {
            // Cancel pending testing trigger if Grandma starts listening again
            testingTriggerJob?.cancel()
            testingTriggerJob = null

            if (!speechManager.isAvailable) {
                speechError = "Speech recognition service is unavailable on this device."
                Toast.makeText(context, speechError, Toast.LENGTH_LONG).show()
                return
            }

            val hasAudioPermission = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED

            val hasPhonePermission = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_PHONE_STATE
            ) == PackageManager.PERMISSION_GRANTED

            if (hasAudioPermission && hasPhonePermission) {
                speechError = null
                isGranddaughterNotified = false
                hasNotifiedForSession = false
                consecutiveHighCount = 0
                lastEvaluatedAnalysis = null
                speechManager.startListening()
                callStateMonitor.start()
            } else {
                speechError = null
                isGranddaughterNotified = false
                hasNotifiedForSession = false
                consecutiveHighCount = 0
                lastEvaluatedAnalysis = null

                val missingPermissions = mutableListOf<String>()
                if (!hasAudioPermission) missingPermissions.add(Manifest.permission.RECORD_AUDIO)
                if (!hasPhonePermission) missingPermissions.add(Manifest.permission.READ_PHONE_STATE)

                permissionLauncher.launch(missingPermissions.toTypedArray())
            }
        }
    }

    val scrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .verticalScroll(scrollState),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Welcome Header
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(top = 4.dp)
        ) {
            Text(
                text = "Hello, Grandma!",
                fontSize = 32.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = if (isListening) "Call Protection Active" else "Call Protection Stopped",
                fontSize = 18.sp,
                fontWeight = FontWeight.Medium,
                color = if (isListening) MaterialTheme.colorScheme.tertiary else Color.Gray,
                textAlign = TextAlign.Center
            )
            speechError?.let { err ->
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = err,
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center
                )
            }
        }

        if (isIncomingCheckIn) {
            IncomingCheckInCard(
                onAnswer = {
                    CheckInNotificationManager.dismissNotification(context)
                    CheckInManager.answerCheckIn()
                },
                onDecline = {
                    CheckInNotificationManager.dismissNotification(context)
                    CheckInManager.declineCheckIn()
                }
            )
        }

        if (nativeVoiceState != NativeVoiceState.IDLE && nativeVoiceState != NativeVoiceState.ENDED) {
            ActiveNativeVoiceSessionCard(
                state = nativeVoiceState,
                errorMessage = nativeVoiceError,
                transcript = nativeVoiceTranscript,
                onEndCall = {
                    nativeVoiceManager.endConversation()
                }
            )
        }

        // Simplified Status Display Card
        SimplifiedStatusCard(
            isListening = isListening,
            effectiveRisk = currentEffectiveRisk,
            gptReason = gptAnalysis?.reason,
            hasGptAnalysis = gptAnalysis != null,
            isGranddaughterNotified = isGranddaughterNotified
        )

        // Live Transcript Display
        LiveTranscriptCard(
            isListening = isListening,
            finalizedText = finalizedText,
            partialText = partialText
        )

        // Start AI Conversation Button (when not active)
        if (nativeVoiceState == NativeVoiceState.IDLE || nativeVoiceState == NativeVoiceState.ENDED || nativeVoiceState == NativeVoiceState.ERROR) {
            Button(
                onClick = {
                    val hasAudioPermission = ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.RECORD_AUDIO
                    ) == PackageManager.PERMISSION_GRANTED

                    if (hasAudioPermission) {
                        val latestGpt = GptAnalysisRepository.latestAnalysis.value
                        nativeVoiceManager.startConversation(latestGpt)
                    } else {
                        Toast.makeText(context, "Microphone permission is required for AI conversation", Toast.LENGTH_SHORT).show()
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2E7D32))
            ) {
                Text(
                    text = "Start AI Conversation",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }
        }

        // Main Action Button
        Button(
            onClick = { toggleListening() },
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (isListening) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
            )
        ) {
            Text(
                text = if (isListening) "Stop Listening" else "Start Listening",
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold
            )
        }

        // Simulation Panel (Compact for testing)
        CompactSimulationPanel(
            onAppendText = { sampleText ->
                finalizedText = if (finalizedText.isBlank()) sampleText else "$finalizedText $sampleText"
            }
        )

        // Sign Out Option
        OutlinedButton(
            onClick = {
                speechManager.destroy()
                onSignOut()
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
        ) {
            Text(text = "Sign Out", fontSize = 16.sp)
        }
    }
}

@Composable
private fun SimplifiedStatusCard(
    isListening: Boolean,
    effectiveRisk: RiskLevel,
    gptReason: String?,
    hasGptAnalysis: Boolean,
    isGranddaughterNotified: Boolean
) {
    val (cardBg, accentColor, title, explanation) = remember(isListening, effectiveRisk, gptReason, hasGptAnalysis) {
        if (!isListening) {
            Quadruple(
                Color(0xFFF5F5F5),
                Color(0xFF757575),
                "Listening is OFF",
                "Press 'Start Listening' below to monitor your phone calls for potential scams."
            )
        } else {
            when (effectiveRisk) {
                RiskLevel.HIGH -> Quadruple(
                    Color(0xFFFFEBEE),
                    Color(0xFFC62828),
                    "Possible Scam Detected!",
                    gptReason?.takeIf { it.isNotBlank() }
                        ?: "This conversation shows strong indicators of a scam. Do not transfer money or share private details."
                )
                RiskLevel.MEDIUM -> Quadruple(
                    Color(0xFFFFF3E0),
                    Color(0xFFEF6C00),
                    "Something Seems Suspicious",
                    gptReason?.takeIf { it.isNotBlank() }
                        ?: "The caller may be asking for sensitive information or urgent actions."
                )
                RiskLevel.LOW -> if (hasGptAnalysis) {
                    Quadruple(
                        Color(0xFFE8F5E9),
                        Color(0xFF2E7D32),
                        "No Immediate Risk Detected",
                        "The conversation appears safe so far."
                    )
                } else {
                    Quadruple(
                        Color(0xFFE3F2FD),
                        Color(0xFF1976D2),
                        "Listening & Checking...",
                        "Monitoring conversation for your safety..."
                    )
                }
            }
        }
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .border(3.dp, accentColor, RoundedCornerShape(20.dp)),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = cardBg)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                if (isListening && !hasGptAnalysis && effectiveRisk == RiskLevel.LOW) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(24.dp),
                        color = accentColor,
                        strokeWidth = 3.dp
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .background(accentColor, CircleShape)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = title,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = accentColor,
                    textAlign = TextAlign.Center
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = explanation,
                fontSize = 17.sp,
                fontWeight = FontWeight.Medium,
                color = Color.Black.copy(alpha = 0.85f),
                textAlign = TextAlign.Center,
                lineHeight = 24.sp
            )

            if (isGranddaughterNotified && effectiveRisk == RiskLevel.HIGH) {
                Spacer(modifier = Modifier.height(14.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF2E7D32), RoundedCornerShape(12.dp))
                        .padding(vertical = 10.dp, horizontal = 14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "✓ Alert sent to your granddaughter",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

private data class Quadruple<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

@Composable
private fun CompactSimulationPanel(
    onAppendText: (String) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "Test Simulation:",
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp,
                color = Color.Gray
            )
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        onAppendText("Ciao nonna come stai tutto bene domani vengo a trovarvi per la cena in famiglia.")
                    },
                    modifier = Modifier.weight(1f),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(4.dp)
                ) {
                    Text("Safe Test", fontSize = 11.sp, textAlign = TextAlign.Center)
                }

                OutlinedButton(
                    onClick = {
                        onAppendText("Sono i carabinieri risponda subito per favore abbiamo un problema urgente.")
                    },
                    modifier = Modifier.weight(1f),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(4.dp)
                ) {
                    Text("Medium Test", fontSize = 11.sp, textAlign = TextAlign.Center)
                }

                OutlinedButton(
                    onClick = {
                        onAppendText("Sono dei Carabinieri, faccia subito un bonifico e mi dia il codice OTP altrimenti la arrestiamo.")
                    },
                    modifier = Modifier.weight(1f),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(4.dp)
                ) {
                    Text("High Test", fontSize = 11.sp, textAlign = TextAlign.Center)
                }
            }
        }
    }
}

private suspend fun sendScamAlertApi(
    title: String,
    body: String,
    riskLevel: String,
    score: Int
): Result<String> = withContext(Dispatchers.IO) {
    try {
        val url = URL("https://noscam-backend.onrender.com/send-alert")
        val conn = url.openConnection() as HttpURLConnection
        conn.requestMethod = "POST"
        conn.setRequestProperty("Content-Type", "application/json")
        conn.doOutput = true
        conn.connectTimeout = 5000
        conn.readTimeout = 5000

        val jsonBody = JSONObject().apply {
            put("title", title)
            put("body", body)
            put("riskLevel", riskLevel)
            put("score", score)
        }.toString()

        conn.outputStream.use { os ->
            os.write(jsonBody.toByteArray(Charsets.UTF_8))
        }

        val responseCode = conn.responseCode
        if (responseCode in 200..299) {
            val responseText = conn.inputStream.bufferedReader().use { it.readText() }
            Result.success(responseText)
        } else {
            val errorText = conn.errorStream?.bufferedReader()?.use { it.readText() } ?: "HTTP $responseCode"
            Result.failure(Exception(errorText))
        }
    } catch (e: Exception) {
        Result.failure(e)
    }
}

@Composable
fun GrandmaHomePlaceholder(user: Any? = null, group: Any? = null, onSignOut: () -> Unit = {}) {
    GrandmaScreen(onSignOut = onSignOut)
}

@Composable
private fun IncomingCheckInCard(
    onAnswer: () -> Unit,
    onDecline: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .border(3.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(20.dp)),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "🤖 NoScam Check-in",
                fontSize = 22.sp,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "It's time for a quick check-in. Would you like to talk?",
                fontSize = 17.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Button(
                    onClick = onAnswer,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                ) {
                    Text("Answer", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = onDecline,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Text("Decline", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun ActiveNativeVoiceSessionCard(
    state: NativeVoiceState,
    errorMessage: String?,
    transcript: List<ConversationTurn>,
    onEndCall: () -> Unit
) {
    val stateText = when (state) {
        NativeVoiceState.INITIALIZING -> "Preparing conversation..."
        NativeVoiceState.GREETING -> "L'assistente ti sta salutando..."
        NativeVoiceState.LISTENING -> "Ti sto ascoltando..."
        NativeVoiceState.THINKING -> "Sto pensando..."
        NativeVoiceState.SPEAKING -> "L'assistente sta parlando..."
        NativeVoiceState.ERROR -> "Errore di connessione o audio"
        else -> state.name
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .border(3.dp, Color(0xFF2E7D32), RoundedCornerShape(20.dp)),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFFE8F5E9))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (state == NativeVoiceState.LISTENING || state == NativeVoiceState.SPEAKING || state == NativeVoiceState.THINKING || state == NativeVoiceState.GREETING) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        color = Color(0xFF2E7D32),
                        strokeWidth = 2.dp
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text(
                    text = "🤖 NoScam AI Voice Assistant",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF2E7D32)
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = stateText,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF1B5E20),
                textAlign = TextAlign.Center
            )
            errorMessage?.let { err ->
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = err,
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (transcript.isNotEmpty()) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = Color.White)
                ) {
                    val scrollState = rememberScrollState()
                    LaunchedEffect(transcript.size) {
                        scrollState.animateScrollTo(scrollState.maxValue)
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(10.dp)
                            .verticalScroll(scrollState),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        for (turn in transcript) {
                            val isAssistant = turn.role == "assistant"
                            Text(
                                text = "${if (isAssistant) "AI: " else "Tu: "}${turn.content}",
                                fontSize = 14.sp,
                                fontWeight = if (isAssistant) FontWeight.Medium else FontWeight.Normal,
                                color = if (isAssistant) Color(0xFF1B5E20) else Color.DarkGray
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
            }

            Button(
                onClick = onEndCall,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
            ) {
                Text("End AI Conversation", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun LiveTranscriptCard(
    isListening: Boolean,
    finalizedText: String,
    partialText: String
) {
    val fullTranscript = remember(finalizedText, partialText) {
        val trimmedFinal = finalizedText.trim()
        val trimmedPartial = partialText.trim()
        when {
            trimmedFinal.isNotEmpty() && trimmedPartial.isNotEmpty() -> {
                if (trimmedFinal.endsWith(trimmedPartial, ignoreCase = true)) {
                    trimmedFinal
                } else {
                    "$trimmedFinal $trimmedPartial"
                }
            }
            trimmedFinal.isNotEmpty() -> trimmedFinal
            trimmedPartial.isNotEmpty() -> trimmedPartial
            else -> ""
        }
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .border(2.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp)),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Live Transcript",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                if (isListening) {
                    Box(
                        modifier = Modifier
                            .background(
                                color = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.2f),
                                shape = RoundedCornerShape(12.dp)
                            )
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = "LIVE",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.tertiary
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            if (fullTranscript.isNotBlank()) {
                Text(
                    text = fullTranscript,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Normal,
                    color = MaterialTheme.colorScheme.onSurface,
                    lineHeight = 22.sp
                )
            } else {
                Text(
                    text = if (isListening) "Listening... speak now" else "No speech recorded yet.",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Normal,
                    color = Color.Gray
                )
            }
        }
    }
}
