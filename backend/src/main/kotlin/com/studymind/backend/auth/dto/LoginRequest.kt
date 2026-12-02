package com.studymind.backend.auth.dto

import jakarta.validation.constraints.Email
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size

class LoginRequest(
    email: String,
    @field:NotBlank(message = "Password must not be blank")
    @field:Size(max = PasswordPolicy.MAX_LENGTH, message = "Password must not exceed 72 characters")
    val password: String
) {
    @field:NotBlank(message = "Email must not be blank")
    @field:Email(message = "Email must be a valid email address")
    @field:Size(max = 255, message = "Email must not exceed 255 characters")
    val email: String = email.trim()

    override fun toString(): String =
        "LoginRequest(email='$email', password='[REDACTED]')"
}
