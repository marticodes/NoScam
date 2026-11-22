package com.example.noscam.ui.auth

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.noscam.R
import com.example.noscam.data.model.Role
import com.example.noscam.data.repository.AuthRepository
import com.example.noscam.data.repository.UserFacingException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class AuthUiState(
    val isLoading: Boolean = false,
    @StringRes val errorRes: Int? = null,
)

class AuthViewModel(private val repo: AuthRepository) : ViewModel() {

    private val _state = MutableStateFlow(AuthUiState())
    val state: StateFlow<AuthUiState> = _state.asStateFlow()

    fun clearError() {
        _state.value = AuthUiState()
    }

    fun login(email: String, password: String) {
        launchAuth { repo.signIn(email, password) }
    }

    fun register(
        role: String,
        name: String,
        phone: String,
        email: String,
        password: String,
        inviteCode: String,
    ) {
        val missing = name.isBlank() || email.isBlank() || password.isBlank()
        if (missing) {
            _state.value = AuthUiState(errorRes = R.string.error_fill_all_fields)
            return
        }
        launchAuth {
            if (role == Role.GRANDMA) {
                repo.registerGrandma(name, phone, email, password)
            } else {
                repo.registerGranddaughter(name, phone, email, password, inviteCode)
            }
        }
    }

    private fun launchAuth(block: suspend () -> Unit) {
        viewModelScope.launch {
            _state.value = AuthUiState(isLoading = true)
            try {
                block()
                _state.value = AuthUiState()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.value = AuthUiState(errorRes = e.toErrorRes())
            }
        }
    }

    private fun Exception.toErrorRes(): Int = when (this) {
        is UserFacingException -> messageRes
        else -> R.string.error_generic
    }
}
