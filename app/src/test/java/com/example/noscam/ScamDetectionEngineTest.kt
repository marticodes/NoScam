package com.example.noscam

import com.example.noscam.detection.RiskLevel
import com.example.noscam.detection.ScamDetectionEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ScamDetectionEngineTest {

    private lateinit var engine: ScamDetectionEngine

    @Before
    fun setUp() {
        engine = ScamDetectionEngine()
    }

    @Test
    fun testEmptyTextIsLowRisk() {
        val result = engine.analyze("")
        assertEquals(RiskLevel.LOW, result.riskLevel)
        assertEquals(0, result.score)
        assertTrue(result.detectedIndicators.isEmpty())
    }

    @Test
    fun testLowRiskScore() {
        // "subito" (+1 urgency) -> Score 1 -> LOW
        val result = engine.analyze("Ciao la ringrazio per la risposta subito")
        assertEquals(RiskLevel.LOW, result.riskLevel)
        assertEquals(1, result.score)
        assertEquals(1, result.detectedIndicators.size)
    }

    @Test
    fun testMediumRiskScore() {
        // "carabinieri" (+2 authority) + "subito" (+1 urgency) -> Score 3 -> MEDIUM
        val result = engine.analyze("Sono i carabinieri risponda subito per favore")
        assertEquals(RiskLevel.MEDIUM, result.riskLevel)
        assertEquals(3, result.score)
        assertEquals(2, result.detectedIndicators.size)
    }

    @Test
    fun testHighRiskScore() {
        val result = engine.analyze("Sono dei Carabinieri, faccia subito un bonifico di sicurezza")
        assertEquals(RiskLevel.HIGH, result.riskLevel)
        assertTrue(result.score >= 7)
    }

    @Test
    fun testRepeatedIndicatorNotCountedMultipleTimes() {
        // "carabinieri" (+2) repeated 3 times in transcript -> Score 2 (NOT 6)
        val text = "Sono i carabinieri! I carabinieri stanno arrivando, sono i carabinieri."
        val result = engine.analyze(text)
        assertEquals(2, result.score)
        assertEquals(RiskLevel.LOW, result.riskLevel)
        assertEquals(1, result.detectedIndicators.size)
    }

    @Test
    fun testCaseInsensitiveAndMultiWordMatching() {
        val text = "Mi dia il CODICE OTP e NON DIRE A NESSUNO di questa chiamata"
        val result = engine.analyze(text)
        assertEquals(RiskLevel.HIGH, result.riskLevel)
        assertTrue(result.score >= 7)
    }
}
