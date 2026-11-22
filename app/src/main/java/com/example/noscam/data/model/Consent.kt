package com.example.noscam.data.model

import java.util.Date

/** Maps to consent/{uid}. Every flag starts as false: consent must be explicit. */
data class Consent(
    val uid: String = "",
    val audioCaptureConsent: Boolean = false,
    val aiCheckInConsent: Boolean = false,
    val familyNotificationConsent: Boolean = false,
    val monitoringEnabled: Boolean = false,
    val updatedAt: Date? = null,
)
