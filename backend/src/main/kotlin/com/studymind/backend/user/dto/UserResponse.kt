package com.studymind.backend.user.dto

import com.studymind.backend.user.enums.UserRole
import java.time.Instant
import java.util.UUID

data class UserResponse(
    val id: UUID,
    val fullName: String,
    val email: String,
    val role: UserRole,
    val isActive: Boolean,
    val createdAt: Instant,
    val updatedAt: Instant
)
