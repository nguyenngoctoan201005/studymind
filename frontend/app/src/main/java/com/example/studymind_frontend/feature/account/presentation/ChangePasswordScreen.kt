package com.example.studymind_frontend.feature.account.presentation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.studymind_frontend.core.storage.ThemeMode
import com.example.studymind_frontend.feature.auth.domain.validation.AuthValidation
import com.example.studymind_frontend.ui.components.InlineNoticeBanner
import com.example.studymind_frontend.ui.components.NoticeTone
import com.example.studymind_frontend.ui.components.PasswordStrengthChecklist
import com.example.studymind_frontend.ui.components.StudyMindTopBar
import com.example.studymind_frontend.ui.theme.StudyMindTheme
import com.example.studymind_frontend.ui.theme.StudyMindThemeDefaults

/**
 * S10: Change Password Screen (pushed from S09 Account, no Bottom Navigation Bar).
 * Reuses PasswordStrengthChecklist and AuthValidation from Stage 2.
 */
@Composable
fun ChangePasswordScreen(
    onNavigateBack: () -> Unit,
    viewModel: ChangePasswordViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    ChangePasswordContent(
        uiState = uiState,
        onNavigateBack = onNavigateBack,
        onCurrentPasswordChange = viewModel::onCurrentPasswordChange,
        onNewPasswordChange = viewModel::onNewPasswordChange,
        onConfirmPasswordChange = viewModel::onConfirmPasswordChange,
        onToggleCurrentPasswordVisibility = viewModel::onToggleCurrentPasswordVisibility,
        onToggleNewPasswordVisibility = viewModel::onToggleNewPasswordVisibility,
        onToggleConfirmPasswordVisibility = viewModel::onToggleConfirmPasswordVisibility,
        onSubmit = viewModel::onSubmit
    )
}

@Composable
internal fun ChangePasswordContent(
    uiState: ChangePasswordUiState,
    onNavigateBack: () -> Unit,
    onCurrentPasswordChange: (String) -> Unit,
    onNewPasswordChange: (String) -> Unit,
    onConfirmPasswordChange: (String) -> Unit,
    onToggleCurrentPasswordVisibility: () -> Unit,
    onToggleNewPasswordVisibility: () -> Unit,
    onToggleConfirmPasswordVisibility: () -> Unit,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier
) {
    val spacing = StudyMindThemeDefaults.spacing
    val focusManager = LocalFocusManager.current
    val scrollState = rememberScrollState()

    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            StudyMindTopBar(
                title = "Đổi mật khẩu",
                onNavigateBack = if (uiState.isSubmitting) null else onNavigateBack
            )

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .navigationBarsPadding()
                    .imePadding()
                    .verticalScroll(scrollState)
                    .padding(horizontal = spacing.xl, vertical = spacing.lg),
                contentAlignment = Alignment.TopCenter
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 420.dp)
                ) {
                    // Matches Backend AuthService.changePassword -> revokeAllUserTokens(userId)
                    InlineNoticeBanner(
                        message = "Sau khi đổi mật khẩu, toàn bộ phiên đăng nhập trên tất cả thiết bị sẽ bị thu hồi và bạn sẽ cần đăng nhập lại.",
                        tone = NoticeTone.WARNING
                    )

                    Spacer(modifier = Modifier.height(spacing.lg))

                    if (!uiState.bannerError.isNullOrBlank()) {
                        InlineNoticeBanner(
                            message = uiState.bannerError,
                            tone = NoticeTone.ERROR
                        )
                        Spacer(modifier = Modifier.height(spacing.lg))
                    }

                    PasswordInputField(
                        value = uiState.currentPassword,
                        onValueChange = onCurrentPasswordChange,
                        label = "Mật khẩu hiện tại",
                        isVisible = uiState.isCurrentPasswordVisible,
                        onToggleVisibility = onToggleCurrentPasswordVisibility,
                        errorText = uiState.currentPasswordError,
                        enabled = !uiState.isSubmitting,
                        imeAction = ImeAction.Next,
                        onImeAction = { focusManager.moveFocus(FocusDirection.Down) }
                    )

                    Spacer(modifier = Modifier.height(spacing.md))

                    PasswordInputField(
                        value = uiState.newPassword,
                        onValueChange = onNewPasswordChange,
                        label = "Mật khẩu mới",
                        isVisible = uiState.isNewPasswordVisible,
                        onToggleVisibility = onToggleNewPasswordVisibility,
                        errorText = uiState.newPasswordError,
                        enabled = !uiState.isSubmitting,
                        imeAction = ImeAction.Next,
                        onImeAction = { focusManager.moveFocus(FocusDirection.Down) }
                    )

                    Spacer(modifier = Modifier.height(spacing.md))

                    PasswordInputField(
                        value = uiState.confirmPassword,
                        onValueChange = onConfirmPasswordChange,
                        label = "Xác nhận mật khẩu mới",
                        isVisible = uiState.isConfirmPasswordVisible,
                        onToggleVisibility = onToggleConfirmPasswordVisibility,
                        errorText = uiState.confirmPasswordError,
                        enabled = !uiState.isSubmitting,
                        imeAction = ImeAction.Done,
                        onImeAction = {
                            focusManager.clearFocus()
                            onSubmit()
                        }
                    )

                    Spacer(modifier = Modifier.height(spacing.md))

                    PasswordStrengthChecklist(criteria = uiState.passwordCriteria)

                    Spacer(modifier = Modifier.height(spacing.xl))

                    Button(
                        onClick = {
                            focusManager.clearFocus()
                            onSubmit()
                        },
                        enabled = !uiState.isSubmitting,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                    ) {
                        if (uiState.isSubmitting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        } else {
                            Text(
                                text = "Cập nhật mật khẩu",
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(spacing.lg))
                }
            }
        }
    }
}

@Composable
private fun PasswordInputField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    isVisible: Boolean,
    onToggleVisibility: () -> Unit,
    errorText: String?,
    enabled: Boolean,
    imeAction: ImeAction,
    onImeAction: () -> Unit
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier.fillMaxWidth(),
        enabled = enabled,
        label = { Text(label) },
        singleLine = true,
        isError = errorText != null,
        supportingText = errorText?.let { text -> { Text(text = text) } },
        shape = MaterialTheme.shapes.medium,
        visualTransformation = if (isVisible) {
            VisualTransformation.None
        } else {
            PasswordVisualTransformation()
        },
        trailingIcon = {
            IconButton(
                onClick = onToggleVisibility,
                enabled = enabled
            ) {
                Icon(
                    imageVector = if (isVisible) {
                        Icons.Rounded.VisibilityOff
                    } else {
                        Icons.Rounded.Visibility
                    },
                    contentDescription = if (isVisible) "Ẩn mật khẩu" else "Hiện mật khẩu"
                )
            }
        },
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Password,
            imeAction = imeAction
        ),
        keyboardActions = KeyboardActions(
            onNext = { onImeAction() },
            onDone = { onImeAction() }
        )
    )
}

@Preview(showBackground = true, name = "S10 Change Password Filling - Light")
@Composable
private fun ChangePasswordLightPreview() {
    StudyMindTheme(themeMode = ThemeMode.LIGHT) {
        ChangePasswordContent(
            uiState = ChangePasswordUiState(
                currentPassword = "OldPassword@1",
                newPassword = "NewStrong@2026",
                confirmPassword = "NewStrong@2026",
                passwordCriteria = AuthValidation.evaluatePassword("NewStrong@2026")
            ),
            onNavigateBack = {},
            onCurrentPasswordChange = {},
            onNewPasswordChange = {},
            onConfirmPasswordChange = {},
            onToggleCurrentPasswordVisibility = {},
            onToggleNewPasswordVisibility = {},
            onToggleConfirmPasswordVisibility = {},
            onSubmit = {}
        )
    }
}

@Preview(showBackground = true, name = "S10 Change Password Error - Dark")
@Composable
private fun ChangePasswordErrorDarkPreview() {
    StudyMindTheme(themeMode = ThemeMode.DARK) {
        ChangePasswordContent(
            uiState = ChangePasswordUiState(
                currentPassword = "WrongPassword@1",
                newPassword = "weak",
                confirmPassword = "mismatch",
                passwordCriteria = AuthValidation.evaluatePassword("weak"),
                currentPasswordError = "Mật khẩu hiện tại không đúng.",
                confirmPasswordError = "Mật khẩu xác nhận không khớp."
            ),
            onNavigateBack = {},
            onCurrentPasswordChange = {},
            onNewPasswordChange = {},
            onConfirmPasswordChange = {},
            onToggleCurrentPasswordVisibility = {},
            onToggleNewPasswordVisibility = {},
            onToggleConfirmPasswordVisibility = {},
            onSubmit = {}
        )
    }
}
