package com.example.noscam.audio

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class AudioRecorder {
    private var audioRecord: AudioRecord? = null
    private var recordingJob: Job? = null
    private val scope = CoroutineScope(Dispatchers.IO)

    @Volatile
    var isRecording: Boolean = false
        private set

    @SuppressLint("MissingPermission")
    fun startRecording(onSuccess: () -> Unit, onError: (String) -> Unit) {
        if (isRecording) return

        val sampleRate = 44100
        val channelConfig = AudioFormat.CHANNEL_IN_MONO
        val audioFormat = AudioFormat.ENCODING_PCM_16BIT

        val minBufferSize = AudioRecord.getMinBufferSize(sampleRate, channelConfig, audioFormat)
        if (minBufferSize == AudioRecord.ERROR || minBufferSize == AudioRecord.ERROR_BAD_VALUE) {
            onError("AudioRecord initialization failed: invalid buffer size.")
            return
        }

        try {
            audioRecord = AudioRecord(
                MediaRecorder.AudioSource.MIC,
                sampleRate,
                channelConfig,
                audioFormat,
                minBufferSize * 2
            )

            if (audioRecord?.state != AudioRecord.STATE_INITIALIZED) {
                onError("AudioRecord failed to initialize.")
                releaseRecorder()
                return
            }

            audioRecord?.startRecording()
            isRecording = true
            onSuccess()
            Log.d(TAG, "AudioRecord started recording successfully.")

            recordingJob = scope.launch {
                val buffer = ByteArray(minBufferSize)
                while (isActive && isRecording) {
                    val readBytes = audioRecord?.read(buffer, 0, buffer.size) ?: -1
                    if (readBytes < 0) {
                        Log.e(TAG, "AudioRecord read error code: $readBytes")
                        break
                    }
                    // Captured audio remains strictly in buffer and is not saved or transmitted.
                }
            }
        } catch (e: Exception) {
            isRecording = false
            releaseRecorder()
            Log.e(TAG, "Error starting AudioRecord: ${e.message}", e)
            onError("Recording error: ${e.localizedMessage ?: "Unknown error"}")
        }
    }

    fun stopRecording() {
        if (!isRecording && audioRecord == null) return
        isRecording = false
        recordingJob?.cancel()
        recordingJob = null
        try {
            if (audioRecord?.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                audioRecord?.stop()
            }
            Log.d(TAG, "AudioRecord stopped successfully.")
        } catch (e: Exception) {
            Log.e(TAG, "Error stopping AudioRecord: ${e.message}", e)
        } finally {
            releaseRecorder()
        }
    }

    private fun releaseRecorder() {
        try {
            audioRecord?.release()
        } catch (e: Exception) {
            Log.e(TAG, "Error releasing AudioRecord: ${e.message}", e)
        } finally {
            audioRecord = null
        }
    }

    companion object {
        private const val TAG = "AudioRecorder"
    }
}
