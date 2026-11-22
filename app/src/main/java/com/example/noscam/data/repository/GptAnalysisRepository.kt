package com.example.noscam.data.repository

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object GptAnalysisRepository {
    private val _latestAnalysis = MutableStateFlow<GptAnalysisResult?>(null)
    val latestAnalysis: StateFlow<GptAnalysisResult?> = _latestAnalysis.asStateFlow()

    fun updateAnalysis(result: GptAnalysisResult) {
        if (result.success) {
            _latestAnalysis.value = result
        }
    }

    fun clear() {
        _latestAnalysis.value = null
    }
}
