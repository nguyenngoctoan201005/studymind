package com.example.studymind_frontend.feature.subject.data.remote

import kotlinx.serialization.Serializable

@Serializable
data class SubjectResponseDto(
    val id: String,
    val name: String,
    val description: String? = null,
    val documentCount: Long = 0L,
    val createdAt: String,
    val updatedAt: String,
    val examDate: String? = null,
    val daysUntilExam: Long? = null,
    val targetWeeklyMinutes: Int = 180
)

@Serializable
data class CreateSubjectRequestDto(
    val name: String,
    val description: String? = null,
    val examDate: String? = null,
    val targetWeeklyMinutes: Int? = null
)

@Serializable
data class UpdateSubjectRequestDto(
    val name: String? = null,
    val description: String? = null,
    val examDate: String? = null,
    val clearExamDate: Boolean = false,
    val targetWeeklyMinutes: Int? = null
)
