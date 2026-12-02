package com.studymind.backend.subject.dto

import java.time.Instant
import java.util.UUID

data class SubjectResponse(
    val id: UUID,
    val name: String,
    val description: String?,
    val documentCount: Long,
    val createdAt: Instant,
    val updatedAt: Instant
)
