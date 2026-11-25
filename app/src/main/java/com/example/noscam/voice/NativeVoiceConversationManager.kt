@file:Suppress("unused", "UNUSED_PARAMETER", "RedundantSuppression", "DEPRECATION", "SameParameterValue")

package com.example.noscam.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import com.example.noscam.data.repository.GptAnalysisRepository
import com.example.noscam.data.repository.GptAnalysisResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

enum class NativeVoiceState {
    IDLE,
    INITIALIZING,
    GREETING,
    LISTENING,
    THINKING,
    SPEAKING,
    ENDED,
    ERROR
}

data class ConversationTurn(
    val role: String, // "user" or "assistant"
    val content: String,
)

class NativeVoiceConversationManager(context: Context) {
    private val applicationContext = context.applicationContext
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private val mainHandler = Handler(Looper.getMainLooper())

    private var tts: TextToSpeech? = null
    private var speechRecognizer: SpeechRecognizer? = null

    private val _state = MutableStateFlow(NativeVoiceState.IDLE)
    val state: StateFlow<NativeVoiceState> = _state.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private val _transcript = MutableStateFlow<List<ConversationTurn>>(emptyList())
    val transcript: StateFlow<List<ConversationTurn>> = _transcript.asStateFlow()

    private var isDestroyed = false
    private var sessionId = 0L

    private val initialGreeting = "Ciao! Sono qui con te. Ho saputo che hai ricevuto una telefonata un po' preoccupante. Come ti senti?"

    fun startConversation(analysis: GptAnalysisResult? = GptAnalysisRepository.latestAnalysis.value) {
        if (isDestroyed) return
        if ((_state.value != NativeVoiceState.IDLE) && (_state.value != NativeVoiceState.ENDED) && (_state.value != NativeVoiceState.ERROR)) {
            Log.w(TAG, "Conversation already active.")
            return
        }

        sessionId++
        val currentSessionId = sessionId

        _state.value = NativeVoiceState.INITIALIZING
        _errorMessage.value = null
        _transcript.value = emptyList()

        Log.d(TAG, "Initializing native voice conversation (session $currentSessionId)...")

        initTextToSpeech(currentSessionId, analysis)
    }

    private fun initTextToSpeech(currentSessionId: Long, analysis: GptAnalysisResult?) {
        if (currentSessionId != sessionId || isDestroyed) return

        try {
            tts?.stop()
            tts?.shutdown()
        } catch (_: Exception) {}
        tts = null

        tts = TextToSpeech(applicationContext) { status ->
            if (currentSessionId != sessionId || isDestroyed) return@TextToSpeech

            if (status == TextToSpeech.SUCCESS) {
                val result = tts?.setLanguage(Locale.ITALIAN)
                if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                    Log.w(TAG, "Italian locale missing or not supported in TTS, falling back to default.")
                }

                tts?.setOnUtteranceProgressListener(
                    object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {}

                        override fun onDone(utteranceId: String?) {
                            mainHandler.post {
                                if (currentSessionId == sessionId && !isDestroyed) {
                                    startListening(currentSessionId)
                                }
                            }
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            mainHandler.post {
                                if (currentSessionId == sessionId && !isDestroyed) {
                                    Log.e(TAG, "TTS playback error for utterance $utteranceId")
                                    startListening(currentSessionId)
                                }
                            }
                        }
                    }
                )

                initSpeechRecognizer(currentSessionId, analysis)
            } else {
                handleError(currentSessionId, "Failed to initialize TextToSpeech.")
            }
        }
    }

    private fun initSpeechRecognizer(currentSessionId: Long, analysis: GptAnalysisResult?) {
        if (currentSessionId != sessionId || isDestroyed) return

        try {
            speechRecognizer?.destroy()
        } catch (_: Exception) {}
        speechRecognizer = null

        if (!SpeechRecognizer.isRecognitionAvailable(applicationContext)) {
            handleError(currentSessionId, "Speech recognition is not available on this device.")
            return
        }

        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(applicationContext).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    Log.d(TAG, "SpeechRecognizer ready for speech.")
                }

                override fun onBeginningOfSpeech() {
                    Log.d(TAG, "Speech started.")
                }

                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {
                    Log.d(TAG, "Speech ended.")
                }

                override fun onError(error: Int) {
                    val msg = getSpeechErrorMessage(error)
                    Log.w(TAG, "SpeechRecognizer error ($error): $msg")
                    if (currentSessionId != sessionId || isDestroyed) return

                    when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH,
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                            if (_state.value == NativeVoiceState.LISTENING) {
                                startListening(currentSessionId)
                            }
                        }
                        else -> {
                            if (_state.value == NativeVoiceState.LISTENING) {
                                mainHandler.postDelayed({
                                    if (currentSessionId == sessionId && !isDestroyed) {
                                        startListening(currentSessionId)
                                    }
                                }, 1000L)
                            }
                        }
                    }
                }

                override fun onResults(results: Bundle?) {
                    if (currentSessionId != sessionId || isDestroyed) return
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val text = matches?.firstOrNull()?.trim()
                    if (!text.isNullOrBlank()) {
                        Log.d(TAG, "Recognized user speech: $text")
                        handleUserUtterance(currentSessionId, text, analysis)
                    } else {
                        startListening(currentSessionId)
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
        }

        speakGreeting(currentSessionId, analysis)
    }

    private fun speakGreeting(currentSessionId: Long, analysis: GptAnalysisResult?) {
        if (currentSessionId != sessionId || isDestroyed) return

        _state.value = NativeVoiceState.GREETING
        val greeting = initialGreeting

        val currentList = _transcript.value.toMutableList()
        currentList.add(ConversationTurn("assistant", greeting))
        _transcript.value = currentList

        speakText(currentSessionId, greeting)
    }

    private fun speakText(currentSessionId: Long, text: String) {
        if (currentSessionId != sessionId || isDestroyed) return

        _state.value = NativeVoiceState.SPEAKING
        try {
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, UTTERANCE_ID)
        } catch (e: Exception) {
            Log.e(TAG, "Error speaking text: ${e.message}", e)
            startListening(currentSessionId)
        }
    }

    private fun startListening(currentSessionId: Long) {
        if (currentSessionId != sessionId || isDestroyed) return
        if (_state.value == NativeVoiceState.ENDED || _state.value == NativeVoiceState.ERROR) return

        try {
            speechRecognizer?.stopListening()
        } catch (_: Exception) {}

        _state.value = NativeVoiceState.LISTENING

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "it-IT")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "it-IT")
            putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, "it-IT")
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }

        try {
            speechRecognizer?.startListening(intent)
            Log.d(TAG, "SpeechRecognizer started listening.")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start listening: ${e.message}", e)
            mainHandler.postDelayed({
                if (currentSessionId == sessionId && !isDestroyed && _state.value == NativeVoiceState.LISTENING) {
                    startListening(currentSessionId)
                }
            }, 1500L)
        }
    }

    private fun handleUserUtterance(currentSessionId: Long, userText: String, analysis: GptAnalysisResult?) {
        if (currentSessionId != sessionId || isDestroyed) return

        try {
            speechRecognizer?.stopListening()
        } catch (_: Exception) {}

        _state.value = NativeVoiceState.THINKING

        val currentList = _transcript.value.toMutableList()
        currentList.add(ConversationTurn("user", userText))
        _transcript.value = currentList

        val historyArray = JSONArray().apply {
            for ((role, content) in currentList) {
                put(JSONObject().apply {
                    put("role", role)
                    put("content", content)
                })
            }
        }

        scope.launch(Dispatchers.IO) {
            try {
                val responseText = sendVoiceResponseRequest(userText, historyArray, analysis)
                if (currentSessionId != sessionId || isDestroyed) return@launch

                withContext(Dispatchers.Main) {
                    if (currentSessionId != sessionId || isDestroyed) return@withContext

                    val updatedList = _transcript.value.toMutableList()
                    updatedList.add(ConversationTurn("assistant", responseText))
                    _transcript.value = updatedList

                    speakText(currentSessionId, responseText)
                }
            } catch (e: Exception) {
                if (currentSessionId != sessionId || isDestroyed) return@launch
                Log.e(TAG, "Failed to get voice response from backend: ${e.message}", e)
                withContext(Dispatchers.Main) {
                    if (currentSessionId != sessionId || isDestroyed) return@withContext
                    val fallback = "Capisco. Vorrei aiutarti nel migliore dei modi. Vuoi che contattiamo un familiare insieme?"
                    val updatedList = _transcript.value.toMutableList()
                    updatedList.add(ConversationTurn("assistant", fallback))
                    _transcript.value = updatedList
                    speakText(currentSessionId, fallback)
                }
            }
        }
    }

    private suspend fun sendVoiceResponseRequest(
        message: String,
        history: JSONArray,
        analysis: GptAnalysisResult?
    ): String = withContext(Dispatchers.IO) {
        var conn: HttpURLConnection? = null
        try {
            val url = URL(BACKEND_URL)
            conn = url.openConnection() as HttpURLConnection
            conn.requestMethod = "POST"
            conn.setRequestProperty("Content-Type", "application/json")
            conn.doOutput = true
            conn.connectTimeout = 8000
            conn.readTimeout = 12000

            val jsonPayload = JSONObject().apply {
                put("message", message)
                put("conversationHistory", history)
                put("language", "it")
                analysis?.let { gpt ->
                    put("caseContext", JSONObject().apply {
                        put("risk_level", gpt.riskLevel)
                        put("reason", gpt.reason)
                        put("indicators", JSONArray(gpt.indicators))
                        put("confidence", gpt.confidence)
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
                throw Exception("Backend error HTTP $responseCode: $errorBody")
            }

            val jsonResponse = JSONObject(responseText)
            if (!jsonResponse.optBoolean("success", true)) {
                throw Exception(jsonResponse.optString("error", "Backend returned failure"))
            }

            val response = jsonResponse.optString("response")
            if (response.isBlank()) {
                throw Exception("Backend response missing AI reply")
            }

            response
        } finally {
            conn?.disconnect()
        }
    }

    fun endConversation() {
        Log.d(TAG, "Ending native voice conversation.")
        sessionId++
        cleanup()
    }

    private fun cleanup() {
        _state.value = NativeVoiceState.ENDED
        try {
            speechRecognizer?.stopListening()
            speechRecognizer?.destroy()
        } catch (e: Exception) {
            Log.w(TAG, "Error destroying speechRecognizer: ${e.message}")
        } finally {
            speechRecognizer = null
        }

        try {
            tts?.stop()
            tts?.shutdown()
        } catch (e: Exception) {
            Log.w(TAG, "Error shutting down tts: ${e.message}")
        } finally {
            tts = null
        }
    }

    private fun handleError(currentSessionId: Long, msg: String) {
        if (currentSessionId != sessionId || isDestroyed) return
        Log.e(TAG, "Voice conversation error: $msg")
        _errorMessage.value = msg
        _state.value = NativeVoiceState.ERROR
        cleanup()
    }

    private fun getSpeechErrorMessage(error: Int): String {
        return when (error) {
            SpeechRecognizer.ERROR_AUDIO -> "Audio recording error"
            SpeechRecognizer.ERROR_CLIENT -> "Client error"
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Insufficient permissions"
            SpeechRecognizer.ERROR_NETWORK -> "Network error"
            SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Network timeout"
            SpeechRecognizer.ERROR_NO_MATCH -> "No speech match"
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Recognizer busy"
            SpeechRecognizer.ERROR_SERVER -> "Server error"
            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Speech timeout"
            else -> "Speech recognition error ($error)"
        }
    }

    fun destroy() {
        isDestroyed = true
        endConversation()
        scope.cancel()
    }

    companion object {
        private const val TAG = "NativeVoiceManager"
        private const val BACKEND_URL = "https://noscam-backend.onrender.com/voice-response"
        private const val UTTERANCE_ID = "NoScamUtterance"
    }
}
