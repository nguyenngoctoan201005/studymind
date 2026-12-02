package com.example.studymind_frontend.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.studymind_frontend.core.storage.ThemeMode
import com.example.studymind_frontend.feature.auth.domain.validation.AuthValidation
import com.example.studymind_frontend.feature.auth.domain.validation.PasswordCriteriaState
import com.example.studymind_frontend.ui.theme.StudyMindTheme
import com.example.studymind_frontend.ui.theme.StudyMindThemeDefaults

/**
 * Shared Component #12: Realtime 5-rule password strength checklist
 * matching StudyMind Backend PasswordPolicy (used in S03 Register and S10 ChangePassword).
 */
@Composable
fun PasswordStrengthChecklist(
    criteria: PasswordCriteriaState,
    modifier: Modifier = Modifier
) {
    val spacing = StudyMindThemeDefaults.spacing

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.md, vertical = spacing.md),
            verticalArrangement = Arrangement.spacedBy(spacing.sm)
        ) {
            Text(
                text = "Yêu cầu mật khẩu",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            PasswordCriterionRow(
                label = "Từ 8 đến 72 ký tự",
                isMet = criteria.hasValidLength
            )
            PasswordCriterionRow(
                label = "Có ít nhất 1 chữ in hoa (A–Z)",
                isMet = criteria.hasUppercase
            )
            PasswordCriterionRow(
                label = "Có ít nhất 1 chữ thường (a–z)",
                isMet = criteria.hasLowercase
            )
            PasswordCriterionRow(
                label = "Có ít nhất 1 chữ số (0–9)",
                isMet = criteria.hasDigit
            )
            PasswordCriterionRow(
                label = "Có ít nhất 1 ký tự đặc biệt và không chứa khoảng trắng",
                isMet = criteria.hasSpecialAndNoWhitespace
            )
        }
    }
}

@Composable
private fun PasswordCriterionRow(
    label: String,
    isMet: Boolean
) {
    val semantic = StudyMindThemeDefaults.semanticColors
    val spacing = StudyMindThemeDefaults.spacing
    val tint = if (isMet) semantic.ready else MaterialTheme.colorScheme.onSurfaceVariant

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (isMet) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(spacing.sm))
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = if (isMet) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Preview(showBackground = true, name = "Checklist Light - Partial")
@Composable
private fun PasswordStrengthChecklistLightPreview() {
    StudyMindTheme(themeMode = ThemeMode.LIGHT) {
        Surface(color = MaterialTheme.colorScheme.background) {
            PasswordStrengthChecklist(
                criteria = AuthValidation.evaluatePassword("StudyMind1"),
                modifier = Modifier.padding(16.dp)
            )
        }
    }
}

@Preview(showBackground = true, name = "Checklist Dark - Complete")
@Composable
private fun PasswordStrengthChecklistDarkPreview() {
    StudyMindTheme(themeMode = ThemeMode.DARK) {
        Surface(color = MaterialTheme.colorScheme.background) {
            PasswordStrengthChecklist(
                criteria = AuthValidation.evaluatePassword("StrongPass@123"),
                modifier = Modifier.padding(16.dp)
            )
        }
    }
}
