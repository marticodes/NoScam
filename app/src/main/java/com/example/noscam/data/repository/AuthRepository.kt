package com.example.noscam.data.repository

import androidx.annotation.StringRes
import com.example.noscam.R
import com.example.noscam.data.model.AppUser
import com.example.noscam.data.model.Role
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** An error whose message is already a string resource. */
class UserFacingException(@StringRes val messageRes: Int) : Exception()

sealed interface SessionState {
    data object Loading : SessionState
    data object SignedOut : SessionState
    data class SignedIn(val user: AppUser) : SessionState
}

val MOCK_GRANDMA = AppUser(
    uid = "grandma-123",
    name = "Nonna Maria",
    email = "grandma@safety.com",
    role = Role.GRANDMA,
    phoneNumber = "",
    familyGroupId = "family-123"
)

val MOCK_GRANDDAUGHTER = AppUser(
    uid = "granddaughter-456",
    name = "Giulia",
    email = "granddaughter@safety.com",
    role = Role.GRANDDAUGHTER,
    phoneNumber = "",
    familyGroupId = "family-123"
)

class AuthRepository {
    private val _session = MutableStateFlow<SessionState>(SessionState.SignedOut)
    val session: Flow<SessionState> = _session.asStateFlow()

    suspend fun signIn(email: String, password: String) {
        val lowerEmail = email.trim().lowercase()
        val trimmedPassword = password.trim()

        if (lowerEmail.isBlank() || trimmedPassword.isBlank()) {
            throw UserFacingException(R.string.error_fill_all_fields)
        }

        if (trimmedPassword.length < 4) {
            throw UserFacingException(R.string.error_wrong_credentials)
        }

        if (lowerEmail.contains("grandma") || lowerEmail.contains("nonna")) {
            _session.value = SessionState.SignedIn(MOCK_GRANDMA.copy(email = lowerEmail))
        } else if (lowerEmail.contains("granddaughter") || lowerEmail.contains("nipote") || lowerEmail.contains("child")) {
            _session.value = SessionState.SignedIn(MOCK_GRANDDAUGHTER.copy(email = lowerEmail))
        } else {
            throw UserFacingException(R.string.error_wrong_credentials)
        }
    }

    fun signOut() {
        _session.value = SessionState.SignedOut
    }

    suspend fun registerGrandma(name: String, phone: String, email: String, password: String) {
        val user = MOCK_GRANDMA.copy(
            name = if (name.isNotBlank()) name else "Nonna Maria",
            email = if (email.isNotBlank()) email else "grandma@safety.com"
        )
        _session.value = SessionState.SignedIn(user)
    }

    suspend fun registerGranddaughter(
        name: String,
        phone: String,
        email: String,
        password: String,
        inviteCode: String,
    ) {
        val user = MOCK_GRANDDAUGHTER.copy(
            name = if (name.isNotBlank()) name else "Giulia",
            email = if (email.isNotBlank()) email else "granddaughter@safety.com"
        )
        _session.value = SessionState.SignedIn(user)
    }
}
