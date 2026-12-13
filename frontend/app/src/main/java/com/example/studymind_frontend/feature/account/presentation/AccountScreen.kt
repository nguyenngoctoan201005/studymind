package com.example.studymind_frontend.feature.account.presentation

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.LockReset
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.SettingsBrightness
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.studymind_frontend.core.storage.ThemeMode
import com.example.studymind_frontend.feature.auth.domain.model.UserProfile
import com.example.studymind_frontend.feature.auth.domain.model.UserRole
import com.example.studymind_frontend.ui.components.InlineNoticeBanner
import com.example.studymind_frontend.ui.components.NoticeTone
import com.example.studymind_frontend.ui.components.StudyMindTopBar
import com.example.studymind_frontend.ui.theme.StudyMindTheme
import com.example.studymind_frontend.ui.theme.StudyMindThemeDefaults

/**
 * S09: Account Screen (Bottom Navigation Tab 3).
 * Displays user profile with initials avatar, BS08 edit profile sheet, Light/Dark/System theme
 * preferences, S10 Change Password navigation, and DG08 Logout confirmation.
 */
@Composable
fun AccountScreen(
    onNavigateToChangePassword: () -> Unit,
    onShowSnackbar: (String) -> Unit,
    viewModel: AccountViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.onToggleFlashcardReminder(true)
        } else {
            onShowSnackbar("Cần cấp quyền thông báo để nhận nhắc lịch ôn Flashcards.")
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is AccountEvent.ShowSnackbar -> onShowSnackbar(event.message)
            }
        }
    }

    AccountContent(
        uiState = uiState,
        onRetryProfile = viewModel::loadProfile,
        onOpenEditProfile = viewModel::onOpenEditProfile,
        onThemeModeSelected = viewModel::onThemeModeSelected,
        onToggleFlashcardReminder = { enabled ->
            if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val granted = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
                if (granted) {
                    viewModel.onToggleFlashcardReminder(true)
                } else {
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            } else {
                viewModel.onToggleFlashcardReminder(enabled)
            }
        },
        onNavigateToChangePassword = onNavigateToChangePassword,
        onRequestLogout = viewModel::onRequestLogout
    )

    if (uiState.editSheet.isVisible) {
        EditProfileBottomSheet(
            state = uiState.editSheet,
            onFullNameChange = viewModel::onEditFullNameChange,
            onSubmit = viewModel::onSubmitEditProfile,
            onDismiss = viewModel::onDismissEditProfile
        )
    }

    if (uiState.isLogoutDialogVisible) {
        LogoutConfirmDialog(
            isLoggingOut = uiState.isLoggingOut,
            onConfirm = viewModel::onConfirmLogout,
            onDismiss = viewModel::onDismissLogout
        )
    }
}

@Composable
internal fun AccountContent(
    uiState: AccountUiState,
    onRetryProfile: () -> Unit,
    onOpenEditProfile: () -> Unit,
    onThemeModeSelected: (ThemeMode) -> Unit,
    onToggleFlashcardReminder: (Boolean) -> Unit = {},
    onNavigateToChangePassword: () -> Unit,
    onRequestLogout: () -> Unit,
    modifier: Modifier = Modifier
) {
    val spacing = StudyMindThemeDefaults.spacing
    val scrollState = rememberScrollState()

    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            StudyMindTopBar(title = "Tài khoản")

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
                    .padding(horizontal = spacing.screenPadding, vertical = spacing.lg),
                verticalArrangement = Arrangement.spacedBy(spacing.xl)
            ) {
                // 1. Profile Card (Loading / Content / Error)
                when (val profileState = uiState.profileState) {
                    AccountProfileState.Loading -> ProfileLoadingCard()
                    is AccountProfileState.Content -> ProfileContentCard(
                        profile = profileState.profile,
                        onEditClick = onOpenEditProfile
                    )
                    is AccountProfileState.Error -> ProfileErrorCard(
                        message = profileState.message,
                        onRetry = onRetryProfile
                    )
                }

                // 2. Appearance / Theme Preferences (always available even if profile failed)
                SettingsSection(title = "Giao diện") {
                    ThemeSelectorCard(
                        selectedMode = uiState.themeMode,
                        onSelectMode = onThemeModeSelected
                    )
                }

                // 2b. Study Reminder Preferences (WorkManager daily SM-2 reminder)
                SettingsSection(title = "Nhắc lịch học tập") {
                    SettingsCard {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = spacing.lg, vertical = spacing.md),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = MaterialTheme.shapes.medium,
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                modifier = Modifier.size(40.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.NotificationsActive,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(spacing.md))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Nhắc ôn Flashcards hằng ngày",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "Tự kiểm tra thẻ SM-2 đến hạn và gửi thông báo nhắc nhẹ",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(modifier = Modifier.width(spacing.sm))
                            Switch(
                                checked = uiState.flashcardReminderEnabled,
                                onCheckedChange = onToggleFlashcardReminder
                            )
                        }
                    }
                }

                // 3. Security Section -> S10 Change Password
                SettingsSection(title = "Bảo mật") {
                    SettingsCard {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(
                                    enabled = !uiState.isLoggingOut,
                                    onClick = onNavigateToChangePassword
                                )
                                .padding(horizontal = spacing.lg, vertical = spacing.md),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = MaterialTheme.shapes.medium,
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier.size(40.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.LockReset,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(spacing.md))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Đổi mật khẩu",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "Cập nhật mật khẩu và thu hồi phiên đăng nhập",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // 4. Session Section -> DG08 Logout (always available even if profile failed)
                SettingsSection(title = "Phiên làm việc") {
                    SettingsCard(
                        borderColor = MaterialTheme.colorScheme.error.copy(alpha = 0.25f)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(
                                    enabled = !uiState.isLoggingOut,
                                    onClick = onRequestLogout
                                )
                                .padding(horizontal = spacing.lg, vertical = spacing.md),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = MaterialTheme.shapes.medium,
                                color = MaterialTheme.colorScheme.errorContainer,
                                modifier = Modifier.size(40.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    if (uiState.isLoggingOut) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(18.dp),
                                            strokeWidth = 2.dp,
                                            color = MaterialTheme.colorScheme.error
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.Logout,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.width(spacing.md))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (uiState.isLoggingOut) "Đang đăng xuất..." else "Đăng xuất",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "Thoát phiên trên thiết bị này",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(spacing.md))
            }
        }
    }
}

@Composable
private fun ProfileContentCard(
    profile: UserProfile,
    onEditClick: () -> Unit
) {
    val spacing = StudyMindThemeDefaults.spacing

    SettingsCard {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(spacing.lg),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(56.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = extractInitials(profile.fullName),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }

            Spacer(modifier = Modifier.width(spacing.md))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = profile.fullName,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = profile.email,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.width(spacing.sm))

            FilledTonalButton(
                onClick = onEditClick,
                shape = MaterialTheme.shapes.medium
            ) {
                Icon(
                    imageVector = Icons.Rounded.Edit,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Sửa",
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }
    }
}

@Composable
private fun ProfileLoadingCard() {
    val spacing = StudyMindThemeDefaults.spacing
    val transition = rememberInfiniteTransition(label = "profile_shimmer")
    val alpha by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.75f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900),
            repeatMode = RepeatMode.Reverse
        ),
        label = "profile_shimmer_alpha"
    )
    val placeholderColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = alpha)

    SettingsCard {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(spacing.lg),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(placeholderColor)
            )
            Spacer(modifier = Modifier.width(spacing.md))
            Column(modifier = Modifier.weight(1f)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.6f)
                        .height(18.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(placeholderColor)
                )
                Spacer(modifier = Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.8f)
                        .height(14.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(placeholderColor)
                )
            }
        }
    }
}

@Composable
private fun ProfileErrorCard(
    message: String,
    onRetry: () -> Unit
) {
    InlineNoticeBanner(
        message = "Không thể tải thông tin hồ sơ. $message",
        tone = NoticeTone.ERROR,
        actionLabel = "Thử lại",
        onActionClick = onRetry
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ThemeSelectorCard(
    selectedMode: ThemeMode,
    onSelectMode: (ThemeMode) -> Unit
) {
    val spacing = StudyMindThemeDefaults.spacing
    val options = listOf(
        Triple(ThemeMode.SYSTEM, "Hệ thống", Icons.Rounded.SettingsBrightness),
        Triple(ThemeMode.LIGHT, "Sáng", Icons.Rounded.LightMode),
        Triple(ThemeMode.DARK, "Tối", Icons.Rounded.DarkMode)
    )

    SettingsCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(spacing.lg),
            verticalArrangement = Arrangement.spacedBy(spacing.md)
        ) {
            Text(
                text = "Chế độ hiển thị",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "Áp dụng ngay lập tức và lưu lại cho các lần mở ứng dụng tiếp theo.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                options.forEachIndexed { index, (mode, label, icon) ->
                    SegmentedButton(
                        selected = selectedMode == mode,
                        onClick = { onSelectMode(mode) },
                        shape = SegmentedButtonDefaults.itemShape(
                            index = index,
                            count = options.size
                        ),
                        icon = {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        label = {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsSection(
    title: String,
    content: @Composable () -> Unit
) {
    val spacing = StudyMindThemeDefaults.spacing
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing.sm)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = spacing.xs)
        )
        content()
    }
}

@Composable
private fun SettingsCard(
    borderColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.outlineVariant,
    content: @Composable () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, borderColor),
        content = content
    )
}

private val previewProfile = UserProfile(
    id = "00000000-0000-0000-0000-000000000001",
    fullName = "Nguyễn Minh Anh",
    email = "minhanh@studymind.edu.vn",
    role = UserRole.USER,
    isActive = true,
    createdAt = "2026-01-10T08:00:00Z",
    updatedAt = "2026-02-01T10:30:00Z"
)

@Preview(showBackground = true, name = "S09 Account Content - Light")
@Composable
private fun AccountContentLightPreview() {
    StudyMindTheme(themeMode = ThemeMode.LIGHT) {
        AccountContent(
            uiState = AccountUiState(
                profileState = AccountProfileState.Content(previewProfile),
                themeMode = ThemeMode.SYSTEM
            ),
            onRetryProfile = {},
            onOpenEditProfile = {},
            onThemeModeSelected = {},
            onNavigateToChangePassword = {},
            onRequestLogout = {}
        )
    }
}

@Preview(showBackground = true, name = "S09 Account Content - Dark")
@Composable
private fun AccountContentDarkPreview() {
    StudyMindTheme(themeMode = ThemeMode.DARK) {
        AccountContent(
            uiState = AccountUiState(
                profileState = AccountProfileState.Content(previewProfile),
                themeMode = ThemeMode.DARK
            ),
            onRetryProfile = {},
            onOpenEditProfile = {},
            onThemeModeSelected = {},
            onNavigateToChangePassword = {},
            onRequestLogout = {}
        )
    }
}

@Preview(showBackground = true, name = "S09 Account Loading")
@Composable
private fun AccountLoadingPreview() {
    StudyMindTheme(themeMode = ThemeMode.LIGHT) {
        AccountContent(
            uiState = AccountUiState(
                profileState = AccountProfileState.Loading,
                themeMode = ThemeMode.LIGHT
            ),
            onRetryProfile = {},
            onOpenEditProfile = {},
            onThemeModeSelected = {},
            onNavigateToChangePassword = {},
            onRequestLogout = {}
        )
    }
}

@Preview(showBackground = true, name = "S09 Account Profile Error")
@Composable
private fun AccountProfileErrorPreview() {
    StudyMindTheme(themeMode = ThemeMode.LIGHT) {
        AccountContent(
            uiState = AccountUiState(
                profileState = AccountProfileState.Error(
                    "Không thể kết nối tới máy chủ. Vui lòng kiểm tra mạng và thử lại."
                ),
                themeMode = ThemeMode.SYSTEM
            ),
            onRetryProfile = {},
            onOpenEditProfile = {},
            onThemeModeSelected = {},
            onNavigateToChangePassword = {},
            onRequestLogout = {}
        )
    }
}
