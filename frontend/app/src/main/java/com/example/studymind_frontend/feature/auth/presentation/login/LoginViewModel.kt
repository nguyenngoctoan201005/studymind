package com.example.studymind_frontend.feature.auth.presentation.login

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.example.studymind_frontend.core.common.ApiErrorCode
import com.example.studymind_frontend.core.common.AppError
import com.example.studymind_frontend.core.common.AppResult
import com.example.studymind_frontend.core.common.UiErrorMapper
import com.example.studymind_frontend.feature.auth.domain.repository.AuthRepository
import com.example.studymind_frontend.feature.auth.domain.validation.AuthValidation
import com.example.studymind_frontend.ui.navigation.StudyMindRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class LoginUiState(
    val email: String = "",
    val password: String = "",
    val isPasswordVisible: Boolean = false,
    val emailError: String? = null,
    val passwordError: String? = null,
    val bannerError: String? = null,
    val isSubmitting: Boolean = false
)

sealed interface LoginEvent {
    data object NavigateToMain : LoginEvent
    data class ShowMessage(val message: String) : LoginEvent
}

@HiltViewModel
class LoginViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val authRepository: AuthRepository
) : ViewModel() {

    private val initialRoute: StudyMindRoute.Login = runCatching {
        savedStateHandle.toRoute<StudyMindRoute.Login>()
    }.getOrDefault(StudyMindRoute.Login())

    private val _uiState = MutableStateFlow(
        LoginUiState(email = initialRoute.prefillEmail.orEmpty())
    )
    val uiState: StateFlow<LoginUiState> = _uiState.asStateFlow()

    private val _events = Channel<LoginEvent>(Channel.BUFFERED)
    val events: Flow<LoginEvent> = _events.receiveAsFlow()

    init {
        if (initialRoute.registeredSuccess) {
            _events.trySend(LoginEvent.ShowMessage("Đăng ký thành công, vui lòng đăng nhập"))
        }
    }

    fun onEmailChange(value: String) {
        _uiState.update {
            it.copy(
                email = value,
                emailError = null,
                bannerError = null
            )
        }
    }

    fun onPasswordChange(value: String) {
        _uiState.update {
            it.copy(
                password = value,
                passwordError = null,
                bannerError = null
            )
        }
    }

    fun onTogglePasswordVisibility() {
        _uiState.update { it.copy(isPasswordVisible = !it.isPasswordVisible) }
    }

    fun onSubmit() {
        val current = _uiState.value
        if (current.isSubmitting) return

        val emailError = AuthValidation.validateEmail(current.email)
        val passwordError = AuthValidation.validateLoginPassword(current.password)

        if (emailError != null || passwordError != null) {
            _uiState.update {
                it.copy(
                    emailError = emailError,
                    passwordError = passwordError,
                    bannerError = null
                )
            }
            return
        }

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isSubmitting = true,
                    emailError = null,
                    passwordError = null,
                    bannerError = null
                )
            }

            when (val result = authRepository.login(current.email, current.password)) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(isSubmitting = false) }
                    _events.send(LoginEvent.NavigateToMain)
                }
                is AppResult.Error -> {
                    applyLoginError(result.error)
                }
            }
        }
    }

    private fun applyLoginError(error: AppError) {
        val uiError = UiErrorMapper.map(error)
        val apiError = error as? AppError.Api
        val hasFieldErrors = apiError?.errorCode == ApiErrorCode.VALIDATION_ERROR &&
            uiError.fieldErrors.isNotEmpty()

        val mappedEmailError = if (hasFieldErrors && uiError.fieldErrors.containsKey("email")) {
            AuthValidation.validateEmail(_uiState.value.email) ?: uiError.fieldErrors["email"]
        } else {
            null
        }
        val mappedPasswordError = if (hasFieldErrors && uiError.fieldErrors.containsKey("password")) {
            AuthValidation.validateLoginPassword(_uiState.value.password) ?: uiError.fieldErrors["password"]
        } else {
            null
        }

        val bannerMessage = if (mappedEmailError != null || mappedPasswordError != null) {
            null
        } else {
            uiError.message
        }

        _uiState.update {
            it.copy(
                isSubmitting = false,
                emailError = mappedEmailError,
                passwordError = mappedPasswordError,
                bannerError = bannerMessage
            )
        }
    }
}
