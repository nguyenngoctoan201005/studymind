package com.example.studymind_frontend.feature.account.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.studymind_frontend.core.common.ApiErrorCode
import com.example.studymind_frontend.core.common.AppError
import com.example.studymind_frontend.core.common.AppResult
import com.example.studymind_frontend.core.common.UiErrorMapper
import com.example.studymind_frontend.core.storage.ReminderPreferences
import com.example.studymind_frontend.core.storage.ThemeMode
import com.example.studymind_frontend.core.storage.ThemePreferences
import com.example.studymind_frontend.feature.auth.domain.model.UserProfile
import com.example.studymind_frontend.feature.auth.domain.repository.AuthRepository
import com.example.studymind_frontend.feature.auth.domain.validation.AuthValidation
import com.example.studymind_frontend.feature.flashcard.reminder.FlashcardReminderScheduler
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

sealed interface AccountProfileState {
    data object Loading : AccountProfileState
    data class Content(val profile: UserProfile) : AccountProfileState
    data class Error(val message: String) : AccountProfileState
}

data class EditProfileSheetState(
    val isVisible: Boolean = false,
    val fullName: String = "",
    val email: String = "",
    val fullNameError: String? = null,
    val bannerError: String? = null,
    val isSaving: Boolean = false
)

data class AccountUiState(
    val profileState: AccountProfileState = AccountProfileState.Loading,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val flashcardReminderEnabled: Boolean = false,
    val editSheet: EditProfileSheetState = EditProfileSheetState(),
    val isLogoutDialogVisible: Boolean = false,
    val isLoggingOut: Boolean = false
)

sealed interface AccountEvent {
    data class ShowSnackbar(val message: String) : AccountEvent
}

@HiltViewModel
class AccountViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val themePreferences: ThemePreferences,
    private val reminderPreferences: ReminderPreferences,
    private val reminderScheduler: FlashcardReminderScheduler
) : ViewModel() {

    private val _uiState = MutableStateFlow(AccountUiState())
    val uiState: StateFlow<AccountUiState> = _uiState.asStateFlow()

    private val _events = Channel<AccountEvent>(Channel.BUFFERED)
    val events: Flow<AccountEvent> = _events.receiveAsFlow()

    private var isProfileFetchInFlight = false

    init {
        viewModelScope.launch {
            themePreferences.themeMode.collect { mode ->
                _uiState.update { it.copy(themeMode = mode) }
            }
        }
        viewModelScope.launch {
            reminderPreferences.flashcardReminderEnabled.collect { enabled ->
                _uiState.update { it.copy(flashcardReminderEnabled = enabled) }
            }
        }
        loadProfile()
    }

    fun loadProfile() {
        if (isProfileFetchInFlight) return
        isProfileFetchInFlight = true
        viewModelScope.launch {
            _uiState.update { it.copy(profileState = AccountProfileState.Loading) }
            try {
                when (val result = authRepository.getCurrentUser()) {
                    is AppResult.Success -> {
                        _uiState.update {
                            it.copy(profileState = AccountProfileState.Content(result.data))
                        }
                    }
                    is AppResult.Error -> {
                        val uiError = UiErrorMapper.map(result.error)
                        _uiState.update {
                            it.copy(profileState = AccountProfileState.Error(uiError.message))
                        }
                    }
                }
            } finally {
                isProfileFetchInFlight = false
            }
        }
    }

    fun onThemeModeSelected(mode: ThemeMode) {
        if (_uiState.value.themeMode == mode) return
        _uiState.update { it.copy(themeMode = mode) }
        viewModelScope.launch {
            themePreferences.setThemeMode(mode)
        }
    }

    fun onToggleFlashcardReminder(enabled: Boolean) {
        if (_uiState.value.flashcardReminderEnabled == enabled) return
        _uiState.update { it.copy(flashcardReminderEnabled = enabled) }
        viewModelScope.launch {
            reminderPreferences.setFlashcardReminderEnabled(enabled)
            if (enabled) {
                reminderScheduler.scheduleDailyReminder()
                _events.send(AccountEvent.ShowSnackbar("Đã bật nhắc ôn tập Flashcards hằng ngày."))
            } else {
                reminderScheduler.cancelDailyReminder()
                _events.send(AccountEvent.ShowSnackbar("Đã tắt nhắc ôn tập Flashcards."))
            }
        }
    }

    fun onOpenEditProfile() {
        val content = _uiState.value.profileState as? AccountProfileState.Content ?: return
        _uiState.update {
            it.copy(
                editSheet = EditProfileSheetState(
                    isVisible = true,
                    fullName = content.profile.fullName,
                    email = content.profile.email
                )
            )
        }
    }

    fun onDismissEditProfile() {
        if (_uiState.value.editSheet.isSaving) return
        _uiState.update { it.copy(editSheet = EditProfileSheetState()) }
    }

    fun onEditFullNameChange(value: String) {
        _uiState.update { state ->
            state.copy(
                editSheet = state.editSheet.copy(
                    fullName = value,
                    fullNameError = null,
                    bannerError = null
                )
            )
        }
    }

    fun onSubmitEditProfile() {
        val currentSheet = _uiState.value.editSheet
        if (!currentSheet.isVisible || currentSheet.isSaving) return

        val validationError = AuthValidation.validateFullName(currentSheet.fullName)
        if (validationError != null) {
            _uiState.update { state ->
                state.copy(
                    editSheet = state.editSheet.copy(
                        fullNameError = validationError,
                        bannerError = null
                    )
                )
            }
            return
        }

        val trimmed = currentSheet.fullName.trim()
        viewModelScope.launch {
            _uiState.update { state ->
                state.copy(
                    editSheet = state.editSheet.copy(
                        isSaving = true,
                        fullNameError = null,
                        bannerError = null
                    )
                )
            }

            when (val result = authRepository.updateProfile(trimmed)) {
                is AppResult.Success -> {
                    _uiState.update { state ->
                        state.copy(
                            profileState = AccountProfileState.Content(result.data),
                            editSheet = EditProfileSheetState()
                        )
                    }
                    _events.send(AccountEvent.ShowSnackbar("Đã cập nhật hồ sơ."))
                }
                is AppResult.Error -> {
                    applyEditProfileError(result.error)
                }
            }
        }
    }

    fun onRequestLogout() {
        if (_uiState.value.isLoggingOut) return
        _uiState.update { it.copy(isLogoutDialogVisible = true) }
    }

    fun onDismissLogout() {
        if (_uiState.value.isLoggingOut) return
        _uiState.update { it.copy(isLogoutDialogVisible = false) }
    }

    fun onConfirmLogout() {
        if (_uiState.value.isLoggingOut) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoggingOut = true,
                    isLogoutDialogVisible = true
                )
            }
            try {
                authRepository.logout()
            } finally {
                _uiState.update {
                    it.copy(
                        isLoggingOut = false,
                        isLogoutDialogVisible = false
                    )
                }
            }
        }
    }

    private fun applyEditProfileError(error: AppError) {
        val uiError = UiErrorMapper.map(error)
        val apiError = error as? AppError.Api
        val fullNameFieldError = if (
            apiError?.errorCode == ApiErrorCode.VALIDATION_ERROR &&
            uiError.fieldErrors.containsKey("fullName")
        ) {
            AuthValidation.validateFullName(_uiState.value.editSheet.fullName)
                ?: uiError.fieldErrors["fullName"]
        } else {
            null
        }

        _uiState.update { state ->
            state.copy(
                editSheet = state.editSheet.copy(
                    isSaving = false,
                    fullNameError = fullNameFieldError,
                    bannerError = if (fullNameFieldError != null) null else uiError.message
                )
            )
        }
    }
}
