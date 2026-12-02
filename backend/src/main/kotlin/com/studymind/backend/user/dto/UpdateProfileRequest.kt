package com.studymind.backend.user.dto

import jakarta.validation.constraints.Size

data class UpdateProfileRequest(
    @field:Size(min = 2, max = 150, message = "Full name must be between 2 and 150 characters")
    val fullName: String? = null
)
