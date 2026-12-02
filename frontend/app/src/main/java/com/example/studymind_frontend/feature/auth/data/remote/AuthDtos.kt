package com.example.studymind_frontend.feature.auth.data.remote

import kotlinx.serialization.Serializable

@Serializable
data class RegisterRequestDto(
    val fullName: String,
    val email: String,
    val password: String
) {
    override fun toString(): String =
        "RegisterRequestDto(fullName='$fullName', email='$email', password='[REDACTED]')"
}

@Serializable
data class LoginRequestDto(
    val email: String,
    val password: String
) {
    override fun toString(): String =
        "LoginRequestDto(email='$email', password='[REDACTED]')"
}

@Serializable
data class UserResponseDto(
    val id: String,
    val fullName: String,
    val email: String,
    val role: String,
    val isActive: Boolean,
    val createdAt: String,
    val updatedAt: String
)

@Serializable
data class UpdateProfileRequestDto(
    val fullName: String
)

@Serializable
data class ChangePasswordRequestDto(
    val currentPassword: String,
    val newPassword: String
) {
    override fun toString(): String =
        "ChangePasswordRequestDto(currentPassword='[REDACTED]', newPassword='[REDACTED]')"
}
