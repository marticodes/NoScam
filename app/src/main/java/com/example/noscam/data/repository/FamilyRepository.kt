package com.example.noscam.data.repository

import com.example.noscam.data.model.FamilyGroup
import com.example.noscam.data.model.FamilyStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

val MOCK_FAMILY_GROUP = FamilyGroup(
    familyGroupId = "family-123",
    grandmaUid = "grandma-123",
    granddaughterUid = "granddaughter-456",
    memberUids = listOf("grandma-123", "granddaughter-456"),
    inviteCode = "LOVE88",
    status = FamilyStatus.CONNECTED
)

class FamilyRepository {
    fun observeGroup(familyGroupId: String): Flow<FamilyGroup?> = flowOf(MOCK_FAMILY_GROUP)
}
