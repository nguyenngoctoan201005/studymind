package com.example.studymind_frontend.feature.account.presentation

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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ChangePasswordUiState(
    val currentPassword: String = "",
    val newPassword: String = "",
    val confirmPassword: String = "",
    val isCurrentPasswordVisible: Boolean = false,
    val isNewPasswordVisible: Boolean = false,
    val isConfirmPasswordVisible: Boolean = false,
    val passwordCriteria: PasswordCriteriaState = AuthValidation.evaluatePassword(""),
    val currentPasswordError: String? = null,
    val newPasswordError: String? = null,
    val confirmPasswordError: String? = null,
    val bannerError: String? = null,
    val isSubmitting: Boolean = false
)

@HiltViewModel
class ChangePasswordViewModel @Inject constructor(
    private val authRepository: AuthRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(ChangePasswordUiState())
    val uiState: StateFlow<ChangePasswordUiState> = _uiState.asStateFlow()

    fun onCurrentPasswordChange(value: String) {
        _uiState.update {
            it.copy(
                currentPassword = value,
                currentPasswordError = null,
                bannerError = null
            )
        }
    }

    fun onNewPasswordChange(value: String) {
        _uiState.update {
            it.copy(
                newPassword = value,
                passwordCriteria = AuthValidation.evaluatePassword(value),
                newPasswordError = null,
                confirmPasswordError = if (it.confirmPasswordError != null && value == it.confirmPassword) {
                    null
                } else {
                    it.confirmPasswordError
                },
                bannerError = null
            )
        }
    }

    fun onConfirmPasswordChange(value: String) {
        _uiState.update {
            it.copy(
                confirmPassword = value,
                confirmPasswordError = null,
                bannerError = null
            )
        }
    }

    fun onToggleCurrentPasswordVisibility() {
        _uiState.update { it.copy(isCurrentPasswordVisible = !it.isCurrentPasswordVisible) }
    }

    fun onToggleNewPasswordVisibility() {
        _uiState.update { it.copy(isNewPasswordVisible = !it.isNewPasswordVisible) }
    }

    fun onToggleConfirmPasswordVisibility() {
        _uiState.update { it.copy(isConfirmPasswordVisible = !it.isConfirmPasswordVisible) }
    }

    fun onSubmit() {
        val current = _uiState.value
        if (current.isSubmitting) return

        val currentPasswordError = AuthValidation.validateCurrentPassword(current.currentPassword)
        val newPasswordError = AuthValidation.validateNewPassword(
            newPassword = current.newPassword,
            currentPassword = current.currentPassword
        )
        val confirmPasswordError = AuthValidation.validateConfirmPassword(
            newPassword = current.newPassword,
            confirmPassword = current.confirmPassword
        )

        if (currentPasswordError != null || newPasswordError != null || confirmPasswordError != null) {
            _uiState.update {
                it.copy(
                    currentPasswordError = currentPasswordError,
                    newPasswordError = newPasswordError,
                    confirmPasswordError = confirmPasswordError,
                    bannerError = null
                )
            }
            return
        }

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isSubmitting = true,
                    currentPasswordError = null,
                    newPasswordError = null,
                    confirmPasswordError = null,
                    bannerError = null
                )
            }

            when (val result = authRepository.changePassword(current.currentPassword, current.newPassword)) {
                is AppResult.Success -> {
                    // Clear sensitive password strings from memory; AuthRepository already clears
                    // session and triggers navigation back to S02 with full backstack wipe.
                    _uiState.value = ChangePasswordUiState()
                }
                is AppResult.Error -> {
                    applyChangePasswordError(result.error)
                }
            }
        }
    }

    private fun applyChangePasswordError(error: AppError) {
        val uiError = UiErrorMapper.map(error)
        val apiError = error as? AppError.Api

        when (apiError?.errorCode) {
            ApiErrorCode.INVALID_CURRENT_PASSWORD -> {
                _uiState.update {
                    it.copy(
                        isSubmitting = false,
                        currentPasswordError = uiError.message,
                        bannerError = null
                    )
                }
                return
            }

            ApiErrorCode.PASSWORD_REUSE_NOT_ALLOWED -> {
                _uiState.update {
                    it.copy(
                        isSubmitting = false,
                        newPasswordError = uiError.message,
                        bannerError = null
                    )
                }
                return
            }

            ApiErrorCode.VALIDATION_ERROR -> {
                if (uiError.fieldErrors.isNotEmpty()) {
                    val mappedCurrent = if (uiError.fieldErrors.containsKey("currentPassword")) {
                        AuthValidation.validateCurrentPassword(_uiState.value.currentPassword)
                            ?: uiError.fieldErrors["currentPassword"]
                    } else {
                        null
                    }
                    val mappedNew = if (uiError.fieldErrors.containsKey("newPassword")) {
                        AuthValidation.validateNewPassword(
                            newPassword = _uiState.value.newPassword,
                            currentPassword = _uiState.value.currentPassword
                        ) ?: uiError.fieldErrors["newPassword"]
                    } else {
                        null
                    }
                    val hasAnyFieldError = mappedCurrent != null || mappedNew != null
                    _uiState.update {
                        it.copy(
                            isSubmitting = false,
                            currentPasswordError = mappedCurrent,
                            newPasswordError = mappedNew,
                            bannerError = if (hasAnyFieldError) null else uiError.message
                        )
                    }
                    return
                }
            }

            else -> Unit
        }

        _uiState.update {
            it.copy(
                isSubmitting = false,
                bannerError = uiError.message
            )
        }
    }
}
