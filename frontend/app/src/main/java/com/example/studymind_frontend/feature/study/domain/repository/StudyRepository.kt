package com.example.studymind_frontend.feature.study.domain.repository

import com.example.studymind_frontend.core.common.AppResult
import com.example.studymind_frontend.feature.study.domain.model.StudyDashboard

interface StudyRepository {
    suspend fun getDashboard(zoneId: String? = null): AppResult<StudyDashboard>
}
