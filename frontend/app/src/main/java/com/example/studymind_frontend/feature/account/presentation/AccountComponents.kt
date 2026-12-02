package com.example.studymind_frontend.feature.account.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.studymind_frontend.core.storage.ThemeMode
import com.example.studymind_frontend.feature.auth.domain.validation.AuthValidation
import com.example.studymind_frontend.ui.components.InlineNoticeBanner
import com.example.studymind_frontend.ui.components.NoticeTone
import com.example.studymind_frontend.ui.theme.StudyMindTheme
import com.example.studymind_frontend.ui.theme.StudyMindThemeDefaults
import java.util.Locale

/**
 * Extracts 1–2 uppercase initials from a user's full name for the S09 profile avatar.
 */
fun extractInitials(fullName: String): String {
    val words = fullName.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    return when {
        words.isEmpty() -> "?"
        words.size == 1 -> words[0].take(2).uppercase(Locale.getDefault())
        else -> {
            val first = words.first().first()
            val last = words.last().first()
            "$first$last".uppercase(Locale.getDefault())
        }
    }
}

/**
 * BS08: Edit Profile Modal Bottom Sheet.
 * Matches Backend PATCH /api/v1/users/me (UpdateProfileRequest: only fullName 2..150 is editable).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditProfileBottomSheet(
    state: EditProfileSheetState,
    onFullNameChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        confirmValueChange = { !state.isSaving }
    )

    ModalBottomSheet(
        onDismissRequest = {
            if (!state.isSaving) {
                onDismiss()
            }
        },
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        EditProfileSheetContent(
            state = state,
            onFullNameChange = onFullNameChange,
            onSubmit = onSubmit,
            onDismiss = onDismiss
        )
    }
}

@Composable
internal fun EditProfileSheetContent(
    state: EditProfileSheetState,
    onFullNameChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val spacing = StudyMindThemeDefaults.spacing
    val focusManager = LocalFocusManager.current
    val trimmedLength = state.fullName.trim().length

    Column(
        modifier = modifier
            .fillMaxWidth()
            .imePadding()
            .navigationBarsPadding()
            .padding(horizontal = spacing.xl)
            .padding(bottom = spacing.xl)
    ) {
        Text(
            text = "Chỉnh sửa hồ sơ",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(modifier = Modifier.height(spacing.xs))
        Text(
            text = "Cập nhật họ và tên hiển thị cho tài khoản của bạn.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(modifier = Modifier.height(spacing.lg))

        if (!state.bannerError.isNullOrBlank()) {
            InlineNoticeBanner(
                message = state.bannerError,
                tone = NoticeTone.ERROR
            )
            Spacer(modifier = Modifier.height(spacing.md))
        }

        OutlinedTextField(
            value = state.fullName,
            onValueChange = onFullNameChange,
            modifier = Modifier.fillMaxWidth(),
            enabled = !state.isSaving,
            label = { Text("Họ và tên") },
            placeholder = { Text("Nguyễn Văn A") },
            singleLine = true,
            isError = state.fullNameError != null,
            supportingText = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = state.fullNameError
                            ?: "Từ ${AuthValidation.FULL_NAME_MIN_LENGTH} đến ${AuthValidation.FULL_NAME_MAX_LENGTH} ký tự",
                        modifier = Modifier.weight(1f)
                    )
                    if (trimmedLength >= 120) {
                        Spacer(modifier = Modifier.width(spacing.sm))
                        Text("$trimmedLength/${AuthValidation.FULL_NAME_MAX_LENGTH}")
                    }
                }
            },
            shape = MaterialTheme.shapes.medium,
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Words,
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

        OutlinedTextField(
            value = state.email,
            onValueChange = {},
            modifier = Modifier.fillMaxWidth(),
            enabled = false,
            readOnly = true,
            label = { Text("Email") },
            supportingText = { Text("Email dùng để đăng nhập và không thể thay đổi.") },
            singleLine = true,
            shape = MaterialTheme.shapes.medium
        )

        Spacer(modifier = Modifier.height(spacing.xl))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.md)
        ) {
            OutlinedButton(
                onClick = onDismiss,
                enabled = !state.isSaving,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
            ) {
                Text("Hủy")
            }

            Button(
                onClick = {
                    focusManager.clearFocus()
                    onSubmit()
                },
                enabled = !state.isSaving,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
            ) {
                if (state.isSaving) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                } else {
                    Text("Lưu thay đổi")
                }
            }
        }
    }
}

/**
 * DG08: Logout Confirmation Dialog.
 * Reflects Backend POST /api/v1/auth/logout single-device token revocation.
 */
@Composable
fun LogoutConfirmDialog(
    isLoggingOut: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = {
            if (!isLoggingOut) {
                onDismiss()
            }
        },
        title = {
            Text(
                text = "Đăng xuất?",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Text(
                text = "Bạn sẽ thoát phiên đăng nhập trên thiết bị này và xóa dữ liệu PDF tạm trong bộ nhớ đệm. Các thiết bị khác vẫn giữ nguyên trạng thái đăng nhập.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isLoggingOut
            ) {
                Text("Hủy")
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                enabled = !isLoggingOut,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                )
            ) {
                if (isLoggingOut) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onError
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text("Đăng xuất")
            }
        }
    )
}

@Preview(showBackground = true, name = "BS08 Edit Profile - Light")
@Composable
private fun EditProfileSheetLightPreview() {
    StudyMindTheme(themeMode = ThemeMode.LIGHT) {
        Surface(color = MaterialTheme.colorScheme.surface) {
            EditProfileSheetContent(
                state = EditProfileSheetState(
                    isVisible = true,
                    fullName = "Nguyễn Minh Anh",
                    email = "minhanh@studymind.edu.vn"
                ),
                onFullNameChange = {},
                onSubmit = {},
                onDismiss = {},
                modifier = Modifier.padding(top = 16.dp)
            )
        }
    }
}

@Preview(showBackground = true, name = "BS08 Edit Profile Error - Dark")
@Composable
private fun EditProfileSheetErrorDarkPreview() {
    StudyMindTheme(themeMode = ThemeMode.DARK) {
        Surface(color = MaterialTheme.colorScheme.surface) {
            EditProfileSheetContent(
                state = EditProfileSheetState(
                    isVisible = true,
                    fullName = "A",
                    email = "minhanh@studymind.edu.vn",
                    fullNameError = "Họ và tên phải có ít nhất 2 ký tự."
                ),
                onFullNameChange = {},
                onSubmit = {},
                onDismiss = {},
                modifier = Modifier.padding(top = 16.dp)
            )
        }
    }
}

@Preview(showBackground = true, name = "DG08 Logout Dialog - Light")
@Composable
private fun LogoutConfirmDialogPreview() {
    StudyMindTheme(themeMode = ThemeMode.LIGHT) {
        LogoutConfirmDialog(
            isLoggingOut = false,
            onConfirm = {},
            onDismiss = {}
        )
    }
}
