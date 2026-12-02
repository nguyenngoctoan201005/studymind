package com.studymind.backend.auth.dto

import jakarta.validation.constraints.Email
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Pattern
import jakarta.validation.constraints.Size

object PasswordPolicy {
    const val MIN_LENGTH = 8
    const val MAX_LENGTH = 72
    const val REGEX = "^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d)(?=.*[^A-Za-z\\d\\s])\\S{8,72}$"
    const val MESSAGE = "Password must be 8-72 characters with at least one uppercase letter, lowercase letter, digit, special character, and no whitespace"
}

class RegisterRequest(
    fullName: String,
    email: String,
    @field:NotBlank(message = "Password must not be blank")
    @field:Size(
        min = PasswordPolicy.MIN_LENGTH,
        max = PasswordPolicy.MAX_LENGTH,
        message = "Password must be between 8 and 72 characters"
    )
    @field:Pattern(regexp = PasswordPolicy.REGEX, message = PasswordPolicy.MESSAGE)
    val password: String
) {
    @field:NotBlank(message = "Full name must not be blank")
    @field:Size(min = 2, max = 150, message = "Full name must be between 2 and 150 characters")
    val fullName: String = fullName.trim()

    @field:NotBlank(message = "Email must not be blank")
    @field:Email(message = "Email must be a valid email address")
    @field:Size(max = 255, message = "Email must not exceed 255 characters")
    val email: String = email.trim()

    override fun toString(): String =
        "RegisterRequest(fullName='$fullName', email='$email', password='[REDACTED]')"
}
