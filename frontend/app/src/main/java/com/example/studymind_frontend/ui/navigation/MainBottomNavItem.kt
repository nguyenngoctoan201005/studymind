package com.example.studymind_frontend.ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.School
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * 4-tab Bottom Navigation structure:
 * 1. Thư viện (Library — default)
 * 2. Ôn tập (PracticeHub — Flashcards SM-2 & AI Quiz)
 * 3. Hội thoại (Conversations)
 * 4. Tài khoản (Account)
 */
enum class MainBottomNavItem(
    val route: StudyMindRoute,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    LIBRARY(
        route = StudyMindRoute.Library,
        label = "Thư viện",
        selectedIcon = Icons.AutoMirrored.Filled.MenuBook,
        unselectedIcon = Icons.AutoMirrored.Outlined.MenuBook
    ),
    PRACTICE(
        route = StudyMindRoute.PracticeHub,
        label = "Ôn tập",
        selectedIcon = Icons.Filled.School,
        unselectedIcon = Icons.Outlined.School
    ),
    CONVERSATIONS(
        route = StudyMindRoute.Conversations,
        label = "Hội thoại",
        selectedIcon = Icons.Filled.ChatBubble,
        unselectedIcon = Icons.Outlined.ChatBubbleOutline
    ),
    ACCOUNT(
        route = StudyMindRoute.Account,
        label = "Tài khoản",
        selectedIcon = Icons.Filled.Person,
        unselectedIcon = Icons.Outlined.PersonOutline
    )
}
