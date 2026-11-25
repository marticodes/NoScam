@file:Suppress("unused", "RedundantSuppression", "DEPRECATION", "SameParameterValue", "UNUSED_PARAMETER")

package com.example.noscam.speech

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import com.example.noscam.data.repository.ConversationAnalysisService
import com.example.noscam.data.repository.GptAnalysisRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class SpeechToTextManager(private val context: Context) {
    private var speechRecognizer: SpeechRecognizer? = null
    private var isListeningState = false
    private val mainHandler = Handler(Looper.getMainLooper())
    private var consecutiveNetworkErrors = 0
    private var preferOnDevice = true

    var onPartialResult: ((String) -> Unit)? = null
    var onFinalResult: ((String) -> Unit)? = null
    var onErrorCallback: ((String) -> Unit)? = null
    var onListeningStateChanged: ((Boolean) -> Unit)? = null

    val isAvailable: Boolean
        get() = (SpeechRecognizer.isRecognitionAvailable(context)) ||
                ((Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) && SpeechRecognizer.isOnDeviceRecognitionAvailable(context))

    @Suppress("unused")
    val conversationHistory: List<String>
        get() = ConversationHistoryManager.history

    private val analysisService = ConversationAnalysisService()
    private val analysisScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var lastAnalyzedWordCount = 0
    private var isAnalysisRunning = false
    private var currentPartialText = ""

    fun startListening() {
        mainHandler.post {
            if (!isAvailable) {
                onErrorCallback?.invoke("Speech recognition service is unavailable on this device.")
                return@post
            }

            if (isListeningState) return@post

            ConversationHistoryManager.clear()
            GptAnalysisRepository.clear()
            lastAnalyzedWordCount = 0
            isAnalysisRunning = false
            currentPartialText = ""

            isListeningState = true
            consecutiveNetworkErrors = 0
            onListeningStateChanged?.invoke(true)

            if (speechRecognizer == null) {
                setupRecognizer()
            }
            startRecognitionIntentInternal()
        }
    }

    private fun startRecognitionIntentInternal() {
        if (!isListeningState) return

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "it-IT")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "it-IT")
            putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, "it-IT")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            if (preferOnDevice) {
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            }
        }

        try {
            speechRecognizer?.startListening(intent)
            Log.d(TAG, "SpeechRecognizer startListening called (preferOnDevice=$preferOnDevice).")
        } catch (t: Throwable) {
            Log.e(TAG, "Error calling startListening: ${t.message}", t)
            scheduleResetAndRestart(500)
        }
    }

    private fun setupRecognizer() {
        destroyInternal(keepState = true)
        try {
            if (preferOnDevice && (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)) {
                if (SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) {
                    try {
                        speechRecognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
                        Log.d(TAG, "Created OnDeviceSpeechRecognizer successfully.")
                    } catch (t: Throwable) {
                        Log.w(TAG, "Failed to create OnDeviceSpeechRecognizer, fallback to default: ${t.message}")
                    }
                }
            }

            if (speechRecognizer == null) {
                speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context)
                Log.d(TAG, "Created standard SpeechRecognizer.")
            }

            speechRecognizer?.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    Log.d(TAG, "SpeechRecognizer ready for speech.")
                }

                override fun onBeginningOfSpeech() {
                    Log.d(TAG, "Speech started.")
                    consecutiveNetworkErrors = 0
                }

                override fun onRmsChanged(rmsdB: Float) {}

                override fun onBufferReceived(buffer: ByteArray?) {}

                override fun onEndOfSpeech() {
                    Log.d(TAG, "Speech ended.")
                }

                override fun onError(error: Int) {
                    val message = getErrorMessage(error)
                    Log.w(TAG, "SpeechRecognizer error ($error): $message")

                    if (!isListeningState) return

                    currentPartialText = ""

                    when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH,
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT,
                        -> {
                            onPartialResult?.invoke("")
                            consecutiveNetworkErrors = 0
                            scheduleRestart(150)
                        }
                        SpeechRecognizer.ERROR_RECOGNIZER_BUSY,
                        SpeechRecognizer.ERROR_CLIENT,
                        -> {
                            Log.w(TAG, "Recognizer busy/client error. Resetting recognizer...")
                            onPartialResult?.invoke("")
                            scheduleResetAndRestart(300)
                        }
                        SpeechRecognizer.ERROR_NETWORK,
                        SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
                        SpeechRecognizer.ERROR_SERVER,
                        -> {
                            onPartialResult?.invoke("")
                            consecutiveNetworkErrors++
                            Log.w(TAG, "Network/Server speech error ($error), consecutive count: $consecutiveNetworkErrors")

                            if (consecutiveNetworkErrors >= MAX_NETWORK_RETRIES) {
                                Log.e(TAG, "Reached max network retries ($MAX_NETWORK_RETRIES). Toggling recognizer type...")
                                preferOnDevice = !preferOnDevice
                                consecutiveNetworkErrors = 0
                                scheduleResetAndRestart(1000)
                            } else {
                                val delay = if (consecutiveNetworkErrors > 2) 800L else 400L
                                scheduleResetAndRestart(delay)
                            }
                        }
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                            onErrorCallback?.invoke(message)
                            stopListeningInternal()
                        }
                        SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
                        SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE,
                        -> {
                            Log.w(TAG, "Offline language pack missing or unsupported (error $error). Switching to standard speech recognizer...")
                            preferOnDevice = false
                            onPartialResult?.invoke("")
                            scheduleResetAndRestart(300)
                        }
                        else -> {
                            Log.w(TAG, "Unhandled speech recognizer error ($error): $message. Retrying...")
                            onPartialResult?.invoke("")
                            scheduleResetAndRestart(500)
                        }
                    }
                }

                override fun onResults(results: Bundle?) {
                    consecutiveNetworkErrors = 0
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val text = matches?.firstOrNull()
                    Log.d(TAG, "onResults called. Matches count: ${matches?.size ?: 0}, text: '$text'")
                    if (!text.isNullOrBlank()) {
                        Log.d(TAG, "Final result: $text")
                        ConversationHistoryManager.addSegment(text)
                        onFinalResult?.invoke(text)
                    }
                    currentPartialText = ""
                    onPartialResult?.invoke("")
                    checkAndTriggerGptAnalysis()

                    if (isListeningState) {
                        scheduleRestart(150)
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    consecutiveNetworkErrors = 0
                    val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val text = matches?.firstOrNull() ?: ""
                    Log.d(TAG, "onPartialResults called. Matches count: ${matches?.size ?: 0}, text: '$text'")
                    if (text.isNotBlank()) {
                        Log.d(TAG, "Partial result: $text")
                        currentPartialText = text.trim()
                        onPartialResult?.invoke(currentPartialText)
                        checkAndTriggerGptAnalysis()
                    }
                }

                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to setup SpeechRecognizer: ${t.message}", t)
            onErrorCallback?.invoke("Failed to initialize speech recognizer.")
        }
    }

    @Suppress("SameParameterValue")
    private fun scheduleRestart(delayMs: Long) {
        mainHandler.removeCallbacksAndMessages(null)
        mainHandler.postDelayed({
            if (isListeningState) {
                startRecognitionIntentInternal()
            }
        }, delayMs)
    }

    private fun scheduleResetAndRestart(delayMs: Long) {
        mainHandler.removeCallbacksAndMessages(null)
        mainHandler.postDelayed({
            if (isListeningState) {
                setupRecognizer()
                startRecognitionIntentInternal()
            }
        }, delayMs)
    }

    fun stopListening() {
        mainHandler.post {
            stopListeningInternal()
        }
    }

    private fun stopListeningInternal() {
        isListeningState = false
        consecutiveNetworkErrors = 0
        mainHandler.removeCallbacksAndMessages(null)
        onListeningStateChanged?.invoke(false)
        try {
            speechRecognizer?.stopListening()
        } catch (t: Throwable) {
            Log.w(TAG, "Error stopping SpeechRecognizer: ${t.message}")
        }
    }

    fun destroy() {
        mainHandler.post {
            destroyInternal(keepState = false)
        }
    }

    private fun destroyInternal(keepState: Boolean = false) {
        if (!keepState) {
            isListeningState = false
            consecutiveNetworkErrors = 0
            mainHandler.removeCallbacksAndMessages(null)
        }
        try {
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
        } catch (t: Throwable) {
            Log.w(TAG, "Error destroying SpeechRecognizer: ${t.message}")
        } finally {
            speechRecognizer = null
        }
    }

    private fun getErrorMessage(error: Int): String {
        return when (error) {
            SpeechRecognizer.ERROR_AUDIO -> "Audio recording error"
            SpeechRecognizer.ERROR_CLIENT -> "Speech recognizer client error"
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission missing"
            SpeechRecognizer.ERROR_NETWORK -> "Network error during speech recognition"
            SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Network timeout"
            SpeechRecognizer.ERROR_NO_MATCH -> "No speech match found"
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Speech recognizer is busy"
            SpeechRecognizer.ERROR_SERVER -> "Server error during speech recognition"
            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech input detected"
            SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED -> "Language not supported"
            SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> "Offline language pack missing"
            else -> "Speech recognition error ($error)"
        }
    }

    private fun countWords(text: String): Int {
        if (text.isBlank()) return 0
        return text.trim().split(Regex("\\s+")).size
    }

    private fun countTotalWords(segments: List<String>): Int {
        return segments.sumOf { countWords(it) }
    }

    private fun checkAndTriggerGptAnalysis() {
        if (isAnalysisRunning) return

        val history = ConversationHistoryManager.history
        val finalizedWordCount = countTotalWords(history)
        val partialWordCount = countWords(currentPartialText)
        val totalWordCount = finalizedWordCount + partialWordCount
        val newWordsCount = totalWordCount - lastAnalyzedWordCount

        if (newWordsCount >= WORD_THRESHOLD) {
            isAnalysisRunning = true
            lastAnalyzedWordCount = totalWordCount
            val snapshotHistory = if (currentPartialText.isNotBlank()) {
                history + currentPartialText
            } else {
                history.toList()
            }
            Log.d(GPT_TAG, "GPT analysis started for total word count: $totalWordCount (new words: $newWordsCount)")
            analysisScope.launch {
                try {
                    val result = analysisService.analyzeConversation(snapshotHistory)
                    result.fold(
                        { gptResult ->
                            if (gptResult.success) {
                                GptAnalysisRepository.updateAnalysis(gptResult)
                                Log.d(
                                    GPT_TAG,
                                    "GPT analysis finished successfully: risk_level=${gptResult.riskLevel}, " +
                                            "confidence=${gptResult.confidence}, reason=${gptResult.reason}, " +
                                            "indicators=${gptResult.indicators}",
                                )
                            } else {
                                Log.e(GPT_TAG, "GPT analysis failed: ${gptResult.reason}")
                            }
                        },
                        { err ->
                            Log.e(GPT_TAG, "GPT analysis failed with error: ${err.message}", err)
                        },
                    )
                } catch (t: Throwable) {
                    Log.e(GPT_TAG, "GPT analysis failed with exception: ${t.message}", t)
                } finally {
                    Log.d(GPT_TAG, "GPT analysis finished")
                    mainHandler.post {
                        isAnalysisRunning = false
                        checkAndTriggerGptAnalysis()
                    }
                }
            }
        }
    }

    companion object {
        private const val TAG = "SpeechToTextManager"
        private const val GPT_TAG = "GPT_ANALYSIS"
        private const val MAX_NETWORK_RETRIES = 4
        private const val WORD_THRESHOLD = 40
    }
}
