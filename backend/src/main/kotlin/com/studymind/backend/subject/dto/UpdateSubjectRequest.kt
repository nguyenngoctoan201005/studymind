package com.studymind.backend.subject.dto

import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.Size
import java.time.LocalDate

data class UpdateSubjectRequest(
    @field:Size(max = 150, message = "Subject name must not exceed 150 characters")
    val name: String? = null,

    @field:Size(max = 2000, message = "Description must not exceed 2000 characters")
    val description: String? = null,

    val examDate: LocalDate? = null,

    val clearExamDate: Boolean = false,

    @field:Min(value = 15, message = "targetWeeklyMinutes must be at least 15")
    @field:Max(value = 10080, message = "targetWeeklyMinutes must not exceed 10080")
    val targetWeeklyMinutes: Int? = null
)
