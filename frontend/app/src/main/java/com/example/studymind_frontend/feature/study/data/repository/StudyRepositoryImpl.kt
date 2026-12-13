package com.example.studymind_frontend.feature.study.data.repository

import com.example.studymind_frontend.core.common.AppResult
import com.example.studymind_frontend.core.common.DispatcherProvider
import com.example.studymind_frontend.core.common.map
import com.example.studymind_frontend.core.common.safeApiCall
import com.example.studymind_frontend.feature.study.data.remote.StudyApi
import com.example.studymind_frontend.feature.study.data.remote.toDomain
import com.example.studymind_frontend.feature.study.domain.model.StudyDashboard
import com.example.studymind_frontend.feature.study.domain.repository.StudyRepository
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class StudyRepositoryImpl @Inject constructor(
    private val studyApi: StudyApi,
    private val dispatchers: DispatcherProvider,
    private val json: Json
) : StudyRepository {

    override suspend fun getDashboard(zoneId: String?): AppResult<StudyDashboard> =
        withContext(dispatchers.io) {
            safeApiCall(json) {
                studyApi.getDashboard(zoneId = zoneId)
            }.map { it.toDomain() }
        }
}
