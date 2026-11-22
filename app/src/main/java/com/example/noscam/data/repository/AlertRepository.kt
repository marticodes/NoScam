package com.example.noscam.data.repository

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class AlertData(
    val title: String,
    val body: String,
    val riskLevel: String,
    val score: Int
)

object AlertRepository {
    private val _latestAlert = MutableStateFlow(
        AlertData(
            title = "No Active Threats",
            body = "Grandma is safe. Waiting for updates...",
            riskLevel = "LOW",
            score = 0
        )
    )
    val latestAlert: StateFlow<AlertData> = _latestAlert.asStateFlow()

    fun updateAlert(title: String, body: String, riskLevel: String, score: Int) {
        _latestAlert.value = AlertData(title, body, riskLevel, score)
    }
}
