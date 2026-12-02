package com.example.studymind_frontend.feature.auth.presentation.register

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.studymind_frontend.core.common.ApiErrorCode
import com.example.studymind_frontend.core.common.AppError
import com.example.studymind_frontend.core.common.AppResult
import com.example.studymind_frontend.core.common.UiErrorMapper
import com.example.studymind_frontend.feature.auth.domain.repository.AuthRepository
import com.example.studymind_frontend.feature.auth.domain.validation.AuthValidation
import com.example.studymind_frontend.feature.auth.domain.validation.PasswordCriteriaState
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

data class RegisterUiState(
    val fullName: String = "",
    val email: String = "",
    val password: String = "",
    val isPasswordVisible: Boolean = false,
    val passwordCriteria: PasswordCriteriaState = AuthValidation.evaluatePassword(""),
    val fullNameError: String? = null,
    val emailError: String? = null,
    val passwordError: String? = null,
    val bannerError: String? = null,
    val isSubmitting: Boolean = false
)

sealed interface RegisterEvent {
    data class NavigateToLogin(val prefillEmail: String) : RegisterEvent
}

@HiltViewModel
class RegisterViewModel @Inject constructor(
    private val authRepository: AuthRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(RegisterUiState())
    val uiState: StateFlow<RegisterUiState> = _uiState.asStateFlow()

    private val _events = Channel<RegisterEvent>(Channel.BUFFERED)
    val events: Flow<RegisterEvent> = _events.receiveAsFlow()

    fun onFullNameChange(value: String) {
        _uiState.update {
            it.copy(
                fullName = value,
                fullNameError = null,
                bannerError = null
            )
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
                passwordCriteria = AuthValidation.evaluatePassword(value),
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

        val fullNameError = AuthValidation.validateFullName(current.fullName)
        val emailError = AuthValidation.validateEmail(current.email)
        val passwordError = AuthValidation.validateRegisterPassword(current.password)

        if (fullNameError != null || emailError != null || passwordError != null) {
            _uiState.update {
                it.copy(
                    fullNameError = fullNameError,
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
                    fullNameError = null,
                    emailError = null,
                    passwordError = null,
                    bannerError = null
                )
            }

            when (val result = authRepository.register(current.fullName, current.email, current.password)) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(isSubmitting = false) }
                    _events.send(RegisterEvent.NavigateToLogin(prefillEmail = result.data.email))
                }
                is AppResult.Error -> {
                    applyRegisterError(result.error)
                }
            }
        }
    }

    private fun applyRegisterError(error: AppError) {
        val uiError = UiErrorMapper.map(error)
        val apiError = error as? AppError.Api

        // 409 USER_409 attaches directly below the Email field per specification.
        if (apiError?.errorCode == ApiErrorCode.USER_ALREADY_EXISTS) {
            _uiState.update {
                it.copy(
                    isSubmitting = false,
                    emailError = uiError.message,
                    bannerError = null
                )
            }
            return
        }

        val hasFieldErrors = apiError?.errorCode == ApiErrorCode.VALIDATION_ERROR &&
            uiError.fieldErrors.isNotEmpty()

        val mappedFullNameError = if (hasFieldErrors && uiError.fieldErrors.containsKey("fullName")) {
            AuthValidation.validateFullName(_uiState.value.fullName) ?: uiError.fieldErrors["fullName"]
        } else {
            null
        }
        val mappedEmailError = if (hasFieldErrors && uiError.fieldErrors.containsKey("email")) {
            AuthValidation.validateEmail(_uiState.value.email) ?: uiError.fieldErrors["email"]
        } else {
            null
        }
        val mappedPasswordError = if (hasFieldErrors && uiError.fieldErrors.containsKey("password")) {
            AuthValidation.validateRegisterPassword(_uiState.value.password) ?: uiError.fieldErrors["password"]
        } else {
            null
        }

        val hasAnyFieldError = mappedFullNameError != null ||
            mappedEmailError != null ||
            mappedPasswordError != null

        _uiState.update {
            it.copy(
                isSubmitting = false,
                fullNameError = mappedFullNameError,
                emailError = mappedEmailError,
                passwordError = mappedPasswordError,
                bannerError = if (hasAnyFieldError) null else uiError.message
            )
        }
    }
}
