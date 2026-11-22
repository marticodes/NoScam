package com.example.noscam.data.model

import java.util.Date

object Role {
    const val GRANDMA = "grandma"
    const val GRANDDAUGHTER = "granddaughter"
}

/** Maps to users/{uid}. All defaults are required so Firestore can deserialize it. */
data class AppUser(
    val uid: String = "",
    val name: String = "",
    val email: String = "",
    val role: String = "",
    val phoneNumber: String = "",
    val familyGroupId: String? = null,
    val createdAt: Date? = null,
)
