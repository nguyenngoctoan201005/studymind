package com.studymind.backend.subject.mapper

import com.studymind.backend.subject.dto.SubjectResponse
import com.studymind.backend.subject.entity.Subject
import org.springframework.stereotype.Component
import java.time.Instant

@Component
class SubjectMapper {
    fun toResponse(
        subject: Subject,
        documentCount: Long
    ): SubjectResponse {
        val subjectId = requireNotNull(subject.id) { "Subject ID must not be null" }
        val now = Instant.now()
        return SubjectResponse(
            id = subjectId,
            name = subject.name,
            description = subject.description,
            documentCount = documentCount,
            createdAt = subject.createdAt ?: now,
            updatedAt = subject.updatedAt ?: now
        )
    }
}
