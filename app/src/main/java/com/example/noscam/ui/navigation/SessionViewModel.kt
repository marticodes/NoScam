package com.example.noscam.ui.navigation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.noscam.data.repository.AuthRepository
import com.example.noscam.data.repository.SessionState
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn

class SessionViewModel(private val repo: AuthRepository) : ViewModel() {

    val session: StateFlow<SessionState> = repo.session.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SessionState.Loading,
    )

    fun signOut() = repo.signOut()
}
