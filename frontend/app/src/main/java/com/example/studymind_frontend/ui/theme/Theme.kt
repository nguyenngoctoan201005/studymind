package com.example.studymind_frontend.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import com.example.studymind_frontend.core.storage.ThemeMode

private val LocalStudyMindSemanticColors = staticCompositionLocalOf { LightSemanticColors }
private val LocalStudyMindSpacing = staticCompositionLocalOf { StudyMindSpacing() }
private val LocalIsDarkTheme = staticCompositionLocalOf { false }

@Composable
fun StudyMindTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit
) {
    val isDarkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    val colorScheme = if (isDarkTheme) StudyMindDarkColorScheme else StudyMindLightColorScheme
    val semanticColors = if (isDarkTheme) DarkSemanticColors else LightSemanticColors
    val spacing = StudyMindSpacing()

    CompositionLocalProvider(
        LocalStudyMindSemanticColors provides semanticColors,
        LocalStudyMindSpacing provides spacing,
        LocalIsDarkTheme provides isDarkTheme
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = StudyMindTypography,
            shapes = StudyMindShapes,
            content = content
        )
    }
}

object StudyMindThemeDefaults {
    val semanticColors: StudyMindSemanticColors
        @Composable
        @ReadOnlyComposable
        get() = LocalStudyMindSemanticColors.current

    val spacing: StudyMindSpacing
        @Composable
        @ReadOnlyComposable
        get() = LocalStudyMindSpacing.current

    val isDarkTheme: Boolean
        @Composable
        @ReadOnlyComposable
        get() = LocalIsDarkTheme.current
}
