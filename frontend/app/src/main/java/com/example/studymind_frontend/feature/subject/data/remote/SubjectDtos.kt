package com.example.studymind_frontend.feature.subject.data.remote

import kotlinx.serialization.Serializable

@Serializable
data class SubjectResponseDto(
    val id: String,
    val name: String,
    val description: String? = null,
    val documentCount: Long = 0L,
    val createdAt: String,
    val updatedAt: String
)

@Serializable
data class CreateSubjectRequestDto(
    val name: String,
    val description: String? = null
)

@Serializable
data class UpdateSubjectRequestDto(
    val name: String? = null,
    val description: String? = null
)
