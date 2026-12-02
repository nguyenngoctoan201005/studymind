package com.example.studymind_frontend.feature.auth.presentation.splash

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.studymind_frontend.feature.auth.domain.model.SessionCheckResult
import com.example.studymind_frontend.feature.auth.domain.repository.AuthRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface SplashUiState {
    data object Checking : SplashUiState
    data class NetworkError(val message: String) : SplashUiState
}

sealed interface SplashEvent {
    data object NavigateToMain : SplashEvent
    data object NavigateToLogin : SplashEvent
}

@HiltViewModel
class SplashViewModel @Inject constructor(
    private val authRepository: AuthRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow<SplashUiState>(SplashUiState.Checking)
    val uiState: StateFlow<SplashUiState> = _uiState.asStateFlow()

    private val _events = Channel<SplashEvent>(Channel.BUFFERED)
    val events: Flow<SplashEvent> = _events.receiveAsFlow()

    init {
        checkSession()
    }

    fun checkSession() {
        viewModelScope.launch {
            _uiState.value = SplashUiState.Checking
            when (val result = authRepository.checkAndRestoreSession()) {
                is SessionCheckResult.Authenticated -> {
                    _events.send(SplashEvent.NavigateToMain)
                }
                SessionCheckResult.Unauthenticated -> {
                    _events.send(SplashEvent.NavigateToLogin)
                }
                is SessionCheckResult.TransientFailure -> {
                    _uiState.value = SplashUiState.NetworkError(result.message)
                }
            }
        }
    }
}
