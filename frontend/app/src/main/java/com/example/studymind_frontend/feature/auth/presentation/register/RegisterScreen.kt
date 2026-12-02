package com.example.studymind_frontend.feature.auth.presentation.register

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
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
 * S03: Register Screen (Auth Graph — no Bottom Navigation Bar).
 */
@Composable
fun RegisterScreen(
    onNavigateBack: () -> Unit,
    onRegisterSuccess: (prefillEmail: String) -> Unit,
    viewModel: RegisterViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is RegisterEvent.NavigateToLogin -> onRegisterSuccess(event.prefillEmail)
            }
        }
    }

    RegisterContent(
        uiState = uiState,
        onNavigateBack = onNavigateBack,
        onFullNameChange = viewModel::onFullNameChange,
        onEmailChange = viewModel::onEmailChange,
        onPasswordChange = viewModel::onPasswordChange,
        onTogglePasswordVisibility = viewModel::onTogglePasswordVisibility,
        onSubmit = viewModel::onSubmit
    )
}

@Composable
internal fun RegisterContent(
    uiState: RegisterUiState,
    onNavigateBack: () -> Unit,
    onFullNameChange: (String) -> Unit,
    onEmailChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onTogglePasswordVisibility: () -> Unit,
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
                title = "Đăng ký tài khoản",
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
                    Text(
                        text = "Tạo tài khoản StudyMind",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Spacer(modifier = Modifier.height(spacing.xs))
                    Text(
                        text = "Quản lý giáo trình PDF, tóm tắt AI và hỏi đáp có trích dẫn trang.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Spacer(modifier = Modifier.height(spacing.xl))

                    if (!uiState.bannerError.isNullOrBlank()) {
                        InlineNoticeBanner(
                            message = uiState.bannerError,
                            tone = NoticeTone.ERROR
                        )
                        Spacer(modifier = Modifier.height(spacing.lg))
                    }

                    OutlinedTextField(
                        value = uiState.fullName,
                        onValueChange = onFullNameChange,
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !uiState.isSubmitting,
                        label = { Text("Họ và tên") },
                        placeholder = { Text("Nguyễn Văn A") },
                        singleLine = true,
                        isError = uiState.fullNameError != null,
                        supportingText = uiState.fullNameError?.let { errorText ->
                            { Text(text = errorText) }
                        },
                        shape = MaterialTheme.shapes.medium,
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Words,
                            imeAction = ImeAction.Next
                        ),
                        keyboardActions = KeyboardActions(
                            onNext = { focusManager.moveFocus(FocusDirection.Down) }
                        )
                    )

                    Spacer(modifier = Modifier.height(spacing.md))

                    OutlinedTextField(
                        value = uiState.email,
                        onValueChange = onEmailChange,
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !uiState.isSubmitting,
                        label = { Text("Email") },
                        placeholder = { Text("ten@truong.edu.vn") },
                        singleLine = true,
                        isError = uiState.emailError != null,
                        supportingText = uiState.emailError?.let { errorText ->
                            { Text(text = errorText) }
                        },
                        shape = MaterialTheme.shapes.medium,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Email,
                            imeAction = ImeAction.Next
                        ),
                        keyboardActions = KeyboardActions(
                            onNext = { focusManager.moveFocus(FocusDirection.Down) }
                        )
                    )

                    Spacer(modifier = Modifier.height(spacing.md))

                    OutlinedTextField(
                        value = uiState.password,
                        onValueChange = onPasswordChange,
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !uiState.isSubmitting,
                        label = { Text("Mật khẩu") },
                        singleLine = true,
                        isError = uiState.passwordError != null,
                        supportingText = uiState.passwordError?.let { errorText ->
                            { Text(text = errorText) }
                        },
                        shape = MaterialTheme.shapes.medium,
                        visualTransformation = if (uiState.isPasswordVisible) {
                            VisualTransformation.None
                        } else {
                            PasswordVisualTransformation()
                        },
                        trailingIcon = {
                            IconButton(
                                onClick = onTogglePasswordVisibility,
                                enabled = !uiState.isSubmitting
                            ) {
                                Icon(
                                    imageVector = if (uiState.isPasswordVisible) {
                                        Icons.Rounded.VisibilityOff
                                    } else {
                                        Icons.Rounded.Visibility
                                    },
                                    contentDescription = if (uiState.isPasswordVisible) {
                                        "Ẩn mật khẩu"
                                    } else {
                                        "Hiện mật khẩu"
                                    }
                                )
                            }
                        },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(
                            onDone = {
                                focusManager.clearFocus()
                                onSubmit()
                            }
                        )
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
                                text = "Tạo tài khoản",
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(spacing.md))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = "Đã có tài khoản?",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        TextButton(
                            onClick = onNavigateBack,
                            enabled = !uiState.isSubmitting
                        ) {
                            Text(
                                text = "Đăng nhập",
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                }
            }
        }
    }
}

@Preview(showBackground = true, name = "S03 Register Filling - Light")
@Composable
private fun RegisterLightPreview() {
    StudyMindTheme(themeMode = ThemeMode.LIGHT) {
        RegisterContent(
            uiState = RegisterUiState(
                fullName = "Nguyễn Minh Anh",
                email = "minhanh@studymind.edu.vn",
                password = "StudyMind@2026",
                passwordCriteria = AuthValidation.evaluatePassword("StudyMind@2026")
            ),
            onNavigateBack = {},
            onFullNameChange = {},
            onEmailChange = {},
            onPasswordChange = {},
            onTogglePasswordVisibility = {},
            onSubmit = {}
        )
    }
}

@Preview(showBackground = true, name = "S03 Register Duplicate Email - Dark")
@Composable
private fun RegisterDuplicateEmailDarkPreview() {
    StudyMindTheme(themeMode = ThemeMode.DARK) {
        RegisterContent(
            uiState = RegisterUiState(
                fullName = "Nguyễn Minh Anh",
                email = "minhanh@studymind.edu.vn",
                password = "weak",
                passwordCriteria = AuthValidation.evaluatePassword("weak"),
                emailError = "Email này đã được sử dụng cho một tài khoản khác."
            ),
            onNavigateBack = {},
            onFullNameChange = {},
            onEmailChange = {},
            onPasswordChange = {},
            onTogglePasswordVisibility = {},
            onSubmit = {}
        )
    }
}
