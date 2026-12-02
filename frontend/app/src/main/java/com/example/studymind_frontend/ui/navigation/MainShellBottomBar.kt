package com.example.studymind_frontend.ui.navigation

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.studymind_frontend.core.storage.ThemeMode
import com.example.studymind_frontend.ui.theme.StudyMindTheme

/**
 * MainShell 3-tab Bottom Navigation Bar:
 * Tab 1: Thư viện (Library) | Tab 2: Hội thoại (Conversations) | Tab 3: Tài khoản (Account)
 */
@Composable
fun MainShellBottomBar(
    selectedTab: MainBottomNavItem,
    onSelectTab: (MainBottomNavItem) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        NavigationBar(
            containerColor = MaterialTheme.colorScheme.surface,
            tonalElevation = 0.dp
        ) {
            MainBottomNavItem.entries.forEach { item ->
                val selected = item == selectedTab
                NavigationBarItem(
                    selected = selected,
                    onClick = { onSelectTab(item) },
                    icon = {
                        Icon(
                            imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                            contentDescription = item.label
                        )
                    },
                    label = {
                        Text(
                            text = item.label,
                            style = MaterialTheme.typography.labelMedium
                        )
                    },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = MaterialTheme.colorScheme.primary,
                        selectedTextColor = MaterialTheme.colorScheme.primary,
                        indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                )
            }
        }
    }
}

@Preview(showBackground = true, name = "MainShell BottomBar - Light")
@Composable
private fun MainShellBottomBarLightPreview() {
    StudyMindTheme(themeMode = ThemeMode.LIGHT) {
        MainShellBottomBar(
            selectedTab = MainBottomNavItem.LIBRARY,
            onSelectTab = {}
        )
    }
}

@Preview(showBackground = true, name = "MainShell BottomBar - Dark")
@Composable
private fun MainShellBottomBarDarkPreview() {
    StudyMindTheme(themeMode = ThemeMode.DARK) {
        MainShellBottomBar(
            selectedTab = MainBottomNavItem.CONVERSATIONS,
            onSelectTab = {}
        )
    }
}
