package com.example.studymind_frontend.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import kotlin.math.abs

// Light Mode — Calm Academic Workspace
val LightPrimary = Color(0xFF3B5BDB)
val LightOnPrimary = Color(0xFFFFFFFF)
val LightPrimaryContainer = Color(0xFFE7EEFF)
val LightOnPrimaryContainer = Color(0xFF162B75)
val LightSecondary = Color(0xFF4C6382)
val LightOnSecondary = Color(0xFFFFFFFF)
val LightSecondaryContainer = Color(0xFFE3ECF8)
val LightOnSecondaryContainer = Color(0xFF1C2D42)
val LightTertiary = Color(0xFF0F766E)
val LightOnTertiary = Color(0xFFFFFFFF)
val LightTertiaryContainer = Color(0xFFCCFBF1)
val LightOnTertiaryContainer = Color(0xFF0B4641)
val LightBackground = Color(0xFFF8F9FC)
val LightOnBackground = Color(0xFF161B26)
val LightSurface = Color(0xFFFFFFFF)
val LightOnSurface = Color(0xFF161B26)
val LightSurfaceVariant = Color(0xFFEEF1F7)
val LightOnSurfaceVariant = Color(0xFF5C6475)
val LightOutline = Color(0xFFC5CDDC)
val LightOutlineVariant = Color(0xFFDDE2EC)
val LightError = Color(0xFFBE123C)
val LightOnError = Color(0xFFFFFFFF)
val LightErrorContainer = Color(0xFFFFE4E6)
val LightOnErrorContainer = Color(0xFF881337)

// Dark Mode — Calm Academic Workspace
val DarkPrimary = Color(0xFF91A7FF)
val DarkOnPrimary = Color(0xFF0F1E54)
val DarkPrimaryContainer = Color(0xFF243470)
val DarkOnPrimaryContainer = Color(0xFFDCE4FF)
val DarkSecondary = Color(0xFFAABBD4)
val DarkOnSecondary = Color(0xFF16263A)
val DarkSecondaryContainer = Color(0xFF2B3A4E)
val DarkOnSecondaryContainer = Color(0xFFDCE7F7)
val DarkTertiary = Color(0xFF5EEAD4)
val DarkOnTertiary = Color(0xFF0A3B37)
val DarkTertiaryContainer = Color(0xFF133A37)
val DarkOnTertiaryContainer = Color(0xFFCFFAF2)
val DarkBackground = Color(0xFF111318)
val DarkOnBackground = Color(0xFFE6E9F0)
val DarkSurface = Color(0xFF1A1D24)
val DarkOnSurface = Color(0xFFE6E9F0)
val DarkSurfaceVariant = Color(0xFF252A34)
val DarkOnSurfaceVariant = Color(0xFF9AA3B5)
val DarkOutline = Color(0xFF444D61)
val DarkOutlineVariant = Color(0xFF2E3545)
val DarkError = Color(0xFFFDA4AF)
val DarkOnError = Color(0xFF5C0B20)
val DarkErrorContainer = Color(0xFF421723)
val DarkOnErrorContainer = Color(0xFFFFD8DE)

val StudyMindLightColorScheme = lightColorScheme(
    primary = LightPrimary,
    onPrimary = LightOnPrimary,
    primaryContainer = LightPrimaryContainer,
    onPrimaryContainer = LightOnPrimaryContainer,
    secondary = LightSecondary,
    onSecondary = LightOnSecondary,
    secondaryContainer = LightSecondaryContainer,
    onSecondaryContainer = LightOnSecondaryContainer,
    tertiary = LightTertiary,
    onTertiary = LightOnTertiary,
    tertiaryContainer = LightTertiaryContainer,
    onTertiaryContainer = LightOnTertiaryContainer,
    background = LightBackground,
    onBackground = LightOnBackground,
    surface = LightSurface,
    onSurface = LightOnSurface,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightOnSurfaceVariant,
    surfaceContainerLowest = LightSurface,
    surfaceContainerLow = Color(0xFFF5F7FB),
    surfaceContainer = LightSurfaceVariant,
    surfaceContainerHigh = Color(0xFFE6EAF3),
    surfaceContainerHighest = Color(0xFFDFE4EF),
    outline = LightOutline,
    outlineVariant = LightOutlineVariant,
    error = LightError,
    onError = LightOnError,
    errorContainer = LightErrorContainer,
    onErrorContainer = LightOnErrorContainer
)

val StudyMindDarkColorScheme = darkColorScheme(
    primary = DarkPrimary,
    onPrimary = DarkOnPrimary,
    primaryContainer = DarkPrimaryContainer,
    onPrimaryContainer = DarkOnPrimaryContainer,
    secondary = DarkSecondary,
    onSecondary = DarkOnSecondary,
    secondaryContainer = DarkSecondaryContainer,
    onSecondaryContainer = DarkOnSecondaryContainer,
    tertiary = DarkTertiary,
    onTertiary = DarkOnTertiary,
    tertiaryContainer = DarkTertiaryContainer,
    onTertiaryContainer = DarkOnTertiaryContainer,
    background = DarkBackground,
    onBackground = DarkOnBackground,
    surface = DarkSurface,
    onSurface = DarkOnSurface,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkOnSurfaceVariant,
    surfaceContainerLowest = Color(0xFF0E1015),
    surfaceContainerLow = DarkSurface,
    surfaceContainer = Color(0xFF1F232C),
    surfaceContainerHigh = DarkSurfaceVariant,
    surfaceContainerHighest = Color(0xFF2D3340),
    outline = DarkOutline,
    outlineVariant = DarkOutlineVariant,
    error = DarkError,
    onError = DarkOnError,
    errorContainer = DarkErrorContainer,
    onErrorContainer = DarkOnErrorContainer
)

/**
 * Semantic colors matching Backend DocumentStatus & warning/stale states.
 */
@Immutable
data class StudyMindSemanticColors(
    val ready: Color,
    val readyContainer: Color,
    val processing: Color,
    val processingContainer: Color,
    val uploaded: Color,
    val uploadedContainer: Color,
    val failed: Color,
    val failedContainer: Color
)

val LightSemanticColors = StudyMindSemanticColors(
    ready = Color(0xFF0F766E),
    readyContainer = Color(0xFFCCFBF1),
    processing = Color(0xFFB45309),
    processingContainer = Color(0xFFFEF3C7),
    uploaded = Color(0xFF475569),
    uploadedContainer = Color(0xFFE2E8F0),
    failed = Color(0xFFBE123C),
    failedContainer = Color(0xFFFFE4E6)
)

val DarkSemanticColors = StudyMindSemanticColors(
    ready = Color(0xFF5EEAD4),
    readyContainer = Color(0xFF133A37),
    processing = Color(0xFFFCD34D),
    processingContainer = Color(0xFF3D2E12),
    uploaded = Color(0xFFCBD5E1),
    uploadedContainer = Color(0xFF27303F),
    failed = Color(0xFFFDA4AF),
    failedContainer = Color(0xFF421723)
)

@Immutable
data class SubjectAccentColor(
    val accent: Color,
    val container: Color
)

/**
 * Deterministic 8-color academic pastel palette derived from subject.id.hashCode().
 */
object SubjectColorPalette {
    private val lightPalette = listOf(
        SubjectAccentColor(accent = Color(0xFF3B5BDB), container = Color(0xFFE7EEFF)), // Indigo
        SubjectAccentColor(accent = Color(0xFF0F766E), container = Color(0xFFCCFBF1)), // Teal
        SubjectAccentColor(accent = Color(0xFF7C3AED), container = Color(0xFFEDE9FE)), // Violet
        SubjectAccentColor(accent = Color(0xFFB45309), container = Color(0xFFFEF3C7)), // Amber
        SubjectAccentColor(accent = Color(0xFF0369A1), container = Color(0xFFE0F2FE)), // Sky
        SubjectAccentColor(accent = Color(0xFFBE185D), container = Color(0xFFFCE7F3)), // Rose
        SubjectAccentColor(accent = Color(0xFF15803D), container = Color(0xFFDCFCE7)), // Emerald
        SubjectAccentColor(accent = Color(0xFFC2410C), container = Color(0xFFFFEDD5))  // Terracotta
    )

    private val darkPalette = listOf(
        SubjectAccentColor(accent = Color(0xFF91A7FF), container = Color(0xFF243470)),
        SubjectAccentColor(accent = Color(0xFF5EEAD4), container = Color(0xFF133A37)),
        SubjectAccentColor(accent = Color(0xFFC4B5FD), container = Color(0xFF312257)),
        SubjectAccentColor(accent = Color(0xFFFCD34D), container = Color(0xFF3D2E12)),
        SubjectAccentColor(accent = Color(0xFF7DD3FC), container = Color(0xFF14354B)),
        SubjectAccentColor(accent = Color(0xFFF9A8D4), container = Color(0xFF471B32)),
        SubjectAccentColor(accent = Color(0xFF86EFAC), container = Color(0xFF163A24)),
        SubjectAccentColor(accent = Color(0xFFFDBA74), container = Color(0xFF442415))
    )

    fun forSubjectId(subjectId: String, darkTheme: Boolean): SubjectAccentColor {
        val palette = if (darkTheme) darkPalette else lightPalette
        val index = abs(subjectId.hashCode() % palette.size)
        return palette[index]
    }
}
