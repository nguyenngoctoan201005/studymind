package com.studymind.backend.analytics.repository

import com.studymind.backend.analytics.entity.DailyStudyStat
import org.springframework.data.jpa.repository.JpaRepository
import java.time.LocalDate
import java.util.UUID

interface DailyStudyStatRepository : JpaRepository<DailyStudyStat, UUID> {
    fun findByUser_IdAndStudyDate(userId: UUID, studyDate: LocalDate): DailyStudyStat?

    fun findAllByUser_IdOrderByStudyDateDesc(userId: UUID): List<DailyStudyStat>
}
