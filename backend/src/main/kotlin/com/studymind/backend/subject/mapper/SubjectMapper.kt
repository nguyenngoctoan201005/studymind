package com.studymind.backend.subject.mapper

import com.studymind.backend.subject.dto.SubjectResponse
import com.studymind.backend.subject.entity.Subject
import org.springframework.stereotype.Component
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

@Component
class SubjectMapper {
    fun toResponse(
        subject: Subject,
        documentCount: Long,
        zoneId: ZoneId = DEFAULT_ZONE
    ): SubjectResponse {
        val subjectId = requireNotNull(subject.id) { "Subject ID must not be null" }
        val now = Instant.now()
        val today = LocalDate.now(zoneId)
        val daysUntilExam = subject.examDate?.let { ChronoUnit.DAYS.between(today, it) }
        return SubjectResponse(
            id = subjectId,
            name = subject.name,
            description = subject.description,
            documentCount = documentCount,
            createdAt = subject.createdAt ?: now,
            updatedAt = subject.updatedAt ?: now,
            examDate = subject.examDate,
            daysUntilExam = daysUntilExam,
            targetWeeklyMinutes = subject.targetWeeklyMinutes
        )
    }

    companion object {
        val DEFAULT_ZONE: ZoneId = ZoneId.of("Asia/Ho_Chi_Minh")
    }
}
