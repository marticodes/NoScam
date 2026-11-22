package com.example.noscam.data.repository

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class GptAnalysisResult(
    val success: Boolean,
    val riskLevel: String, // "LOW", "MEDIUM", "HIGH"
    val confidence: Double,
    val reason: String,
    val indicators: List<String>,
    val errorMessage: String? = null
)

class ConversationAnalysisService {

    suspend fun analyzeConversation(conversationHistory: List<String>): Result<GptAnalysisResult> {
        return withContext(Dispatchers.IO) {
            try {
                if (conversationHistory.isEmpty()) {
                    return@withContext Result.success(
                        GptAnalysisResult(
                            success = true,
                            riskLevel = "LOW",
                            confidence = 1.0,
                            reason = "Conversation history is empty.",
                            indicators = emptyList()
                        )
                    )
                }

                val url = URL("https://noscam-backend.onrender.com/analyze-conversation")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    setRequestProperty("Content-Type", "application/json")
                    doOutput = true
                    connectTimeout = 5000
                    readTimeout = 10000
                }

                val jsonPayload = JSONObject().apply {
                    val jArray = JSONArray()
                    conversationHistory.forEach { jArray.put(it) }
                    put("conversationHistory", jArray)
                }.toString()

                conn.outputStream.use { os ->
                    os.write(jsonPayload.toByteArray(Charsets.UTF_8))
                }

                val responseCode = conn.responseCode
                val responseString = if (responseCode in 200..299) {
                    conn.inputStream.bufferedReader().use { it.readText() }
                } else {
                    conn.errorStream?.bufferedReader()?.use { it.readText() } ?: "HTTP error $responseCode"
                }

                if (responseCode !in 200..299) {
                    Log.w(TAG, "Backend returned error $responseCode: $responseString")
                    return@withContext Result.success(
                        GptAnalysisResult(
                            success = false,
                            riskLevel = "LOW",
                            confidence = 0.0,
                            reason = "Backend error ($responseCode): $responseString",
                            indicators = emptyList(),
                            errorMessage = "Backend error ($responseCode)"
                        )
                    )
                }

                val jsonResp = JSONObject(responseString)
                val success = jsonResp.optBoolean("success", true)
                val analysisObj = jsonResp.optJSONObject("analysis")

                if (analysisObj != null) {
                    val riskLevel = analysisObj.optString("risk_level", "LOW")
                    val confidence = analysisObj.optDouble("confidence", 0.0)
                    val reason = analysisObj.optString("reason", "No reason provided.")
                    val indicatorsJson = analysisObj.optJSONArray("indicators")
                    val indicators = mutableListOf<String>()
                    if (indicatorsJson != null) {
                        for (i in 0 until indicatorsJson.length()) {
                            indicators.add(indicatorsJson.getString(i))
                        }
                    }

                    Result.success(
                        GptAnalysisResult(
                            success = success,
                            riskLevel = riskLevel,
                            confidence = confidence,
                            reason = reason,
                            indicators = indicators
                        )
                    )
                } else {
                    val errorMsg = jsonResp.optString("error", "Invalid response format from server.")
                    Result.success(
                        GptAnalysisResult(
                            success = false,
                            riskLevel = "LOW",
                            confidence = 0.0,
                            reason = errorMsg,
                            indicators = emptyList(),
                            errorMessage = errorMsg
                        )
                    )
                }

            } catch (e: Exception) {
                Log.e(TAG, "Exception during conversation analysis request: ${e.message}", e)
                Result.failure(e)
            }
        }
    }

    companion object {
        private const val TAG = "ConversationAnalysisService"
    }
}
