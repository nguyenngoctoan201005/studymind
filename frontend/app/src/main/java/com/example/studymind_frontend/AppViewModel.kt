package com.example.studymind_frontend

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.studymind_frontend.core.security.SessionEvent
import com.example.studymind_frontend.core.security.SessionManager
import com.example.studymind_frontend.core.storage.ThemeMode
import com.example.studymind_frontend.core.storage.ThemePreferences
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@HiltViewModel
class AppViewModel @Inject constructor(
    themePreferences: ThemePreferences,
    sessionManager: SessionManager
) : ViewModel() {

    val themeMode: StateFlow<ThemeMode> = themePreferences.themeMode.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = ThemeMode.SYSTEM
    )

    val sessionEvents: SharedFlow<SessionEvent> = sessionManager.sessionEvents
}
