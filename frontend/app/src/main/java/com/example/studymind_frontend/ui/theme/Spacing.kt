package com.example.studymind_frontend.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 4dp grid spacing tokens aligned with the StudyMind Design System.
 */
@Immutable
data class StudyMindSpacing(
    val xs: Dp = 4.dp,
    val sm: Dp = 8.dp,
    val md: Dp = 12.dp,
    val lg: Dp = 16.dp,
    val xl: Dp = 24.dp,
    val xxl: Dp = 32.dp,
    val screenPadding: Dp = 16.dp,
    val cardGap: Dp = 12.dp,
    val minTouchTarget: Dp = 48.dp
)
