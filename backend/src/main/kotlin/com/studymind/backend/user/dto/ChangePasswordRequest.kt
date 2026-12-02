package com.studymind.backend.user.dto

import com.studymind.backend.auth.dto.PasswordPolicy
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Pattern
import jakarta.validation.constraints.Size

class ChangePasswordRequest(
    @field:NotBlank(message = "Current password must not be blank")
    @field:Size(max = PasswordPolicy.MAX_LENGTH, message = "Current password must not exceed 72 characters")
    val currentPassword: String,

    @field:NotBlank(message = "New password must not be blank")
    @field:Size(
        min = PasswordPolicy.MIN_LENGTH,
        max = PasswordPolicy.MAX_LENGTH,
        message = "New password must be between 8 and 72 characters"
    )
    @field:Pattern(regexp = PasswordPolicy.REGEX, message = PasswordPolicy.MESSAGE)
    val newPassword: String
) {
    override fun toString(): String =
        "ChangePasswordRequest(currentPassword='[REDACTED]', newPassword='[REDACTED]')"
}
