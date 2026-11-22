package com.example.noscam.data.model

import java.util.Date

object FamilyStatus {
    const val WAITING = "waiting"
    const val CONNECTED = "connected"
}

/** Maps to familyGroups/{familyGroupId}. */
data class FamilyGroup(
    val familyGroupId: String = "",
    val grandmaUid: String = "",
    val granddaughterUid: String? = null,
    val memberUids: List<String> = emptyList(),
    val inviteCode: String = "",
    val relationship: String = "grandmother-granddaughter",
    val status: String = FamilyStatus.WAITING,
    val createdAt: Date? = null,
)
