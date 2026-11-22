package com.example.noscam.ui.granddaughter

import android.content.Intent
import android.net.Uri
import android.util.Log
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.noscam.data.repository.AlertRepository
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

@Composable
fun GranddaughterScreen(onSignOut: () -> Unit = {}) {
    val alertData by AlertRepository.latestAlert.collectAsStateWithLifecycle()
    var highRiskAcknowledged by remember { mutableStateOf(false) }

    val context = LocalContext.current

    // Register FCM token and poll backend as fallback
    LaunchedEffect(Unit) {
        // 1. Register FCM token
        try {
            FirebaseMessaging.getInstance().token.addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    val token = task.result
                    val masked = if (token != null && token.length > 12) "${token.take(6)}...${token.takeLast(6)}" else (token ?: "null")
                    Log.d("GranddaughterScreen", "Fetched FCM token: $masked")
                    CoroutineScope(Dispatchers.IO).launch {
                        try {
                            val url = URL("https://noscam-backend.onrender.com/register-token")
                            val conn = url.openConnection() as HttpURLConnection
                            conn.requestMethod = "POST"
                            conn.setRequestProperty("Content-Type", "application/json")
                            conn.doOutput = true
                            val json = JSONObject().apply {
                                put("token", token)
                                put("role", "GRANDDAUGHTER")
                            }.toString()
                            conn.outputStream.use { it.write(json.toByteArray(Charsets.UTF_8)) }
                            conn.responseCode
                        } catch (_: Exception) {}
                    }
                }
            }
        } catch (_: Exception) {}

        // 2. Poll backend /latest-alert as secondary fallback
        while (true) {
            try {
                withContext(Dispatchers.IO) {
                    val url = URL("https://noscam-backend.onrender.com/latest-alert")
                    val conn = url.openConnection() as HttpURLConnection
                    conn.requestMethod = "GET"
                    conn.connectTimeout = 3000
                    conn.readTimeout = 3000

                    if (conn.responseCode == 200) {
                        val responseText = conn.inputStream.bufferedReader().use { it.readText() }
                        val json = JSONObject(responseText)
                        if (json.optBoolean("success", false)) {
                            val alert = json.optJSONObject("alert")
                            if (alert != null) {
                                val newRisk = alert.optString("riskLevel", "LOW")
                                val newScore = alert.optInt("score", 0)
                                val newTitle = alert.optString("title", "Scam Alert")
                                val newBody = alert.optString("body", "Potential scam detected.")

                                if (newRisk != alertData.riskLevel || newScore != alertData.score) {
                                    AlertRepository.updateAlert(newTitle, newBody, newRisk, newScore)
                                }
                            }
                        }
                    }
                }
            } catch (_: Exception) {
                // Ignore network polling exceptions
            }
            delay(3000L)
        }
    }

    if (alertData.riskLevel != "HIGH") {
        highRiskAcknowledged = false
    }

    val showHighRiskPopup = alertData.riskLevel == "HIGH" && !highRiskAcknowledged

    if (showHighRiskPopup) {
        AlertDialog(
            onDismissRequest = { /* Urgent warning cannot be dismissed by tapping outside */ },
            containerColor = Color(0xFFFFEBEE),
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .background(Color(0xFFC62828), CircleShape)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = "🚨 ALTO PERICOLO TRUFFA (NONNA)!",
                        color = Color(0xFFB71C1C),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = alertData.title,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.Black
                    )
                    Text(
                        text = alertData.body,
                        fontSize = 15.sp,
                        color = Color(0xFFB71C1C),
                        lineHeight = 22.sp
                    )
                }
            },
            confirmButton = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = {
                            try {
                                val intent = Intent(Intent.ACTION_DIAL).apply {
                                    data = Uri.parse("tel:")
                                }
                                context.startActivity(intent)
                            } catch (e: Exception) {
                                Log.e("GranddaughterScreen", "Error opening dialer: ${e.message}")
                            }
                            highRiskAcknowledged = true
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFC62828)),
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    ) {
                        Text(text = "CHIAMA SUBITO NONNA", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    }

                    OutlinedButton(
                        onClick = { highRiskAcknowledged = true },
                        modifier = Modifier.fillMaxWidth().height(44.dp)
                    ) {
                        Text(text = "Ho letto - Chiudi avviso", fontSize = 14.sp)
                    }
                }
            }
        )
    }

    val (cardBg, badgeBg, textColor) = when (alertData.riskLevel) {
        "MEDIUM" -> Triple(Color(0xFFFFF3E0), Color(0xFFEF6C00), Color(0xFFE65100))
        "HIGH" -> Triple(Color(0xFFFFEBEE), Color(0xFFC62828), Color(0xFFB71C1C))
        else -> Triple(Color(0xFFE8F5E9), Color(0xFF2E7D32), Color(0xFF1B5E20))
    }

    val scrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp)
            .verticalScroll(scrollState),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth()
        ) {
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = "Granddaughter Dashboard",
                fontSize = 32.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Monitoring Grandma's Safety in Real-Time",
                fontSize = 16.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(24.dp))

            // Status Card
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(2.dp, badgeBg, RoundedCornerShape(16.dp)),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = cardBg)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(16.dp)
                                    .background(badgeBg, CircleShape)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Grandma's Call Status:",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.Black
                            )
                        }

                        Box(
                            modifier = Modifier
                                .background(badgeBg, RoundedCornerShape(20.dp))
                                .padding(horizontal = 14.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = alertData.riskLevel,
                                color = Color.White,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 16.sp
                            )
                        }
                    }

                    Text(
                        text = alertData.title,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.Black
                    )

                    Text(
                        text = alertData.body,
                        fontSize = 15.sp,
                        color = textColor,
                        lineHeight = 22.sp
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        // Sign Out Option
        OutlinedButton(
            onClick = onSignOut,
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
        ) {
            Text(text = "Sign Out", fontSize = 18.sp)
        }
    }
}

@Composable
fun GranddaughterDashboardPlaceholder(user: Any? = null, group: Any? = null, onSignOut: () -> Unit = {}) {
    GranddaughterScreen(onSignOut = onSignOut)
}
