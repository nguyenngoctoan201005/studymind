package com.example.studymind_frontend.feature.subject.data.repository

import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import com.example.studymind_frontend.core.common.AppResult
import com.example.studymind_frontend.core.common.DispatcherProvider
import com.example.studymind_frontend.core.common.map
import com.example.studymind_frontend.core.common.safeApiCall
import com.example.studymind_frontend.core.common.safeEmptyApiCall
import com.example.studymind_frontend.core.config.AppConfig
import com.example.studymind_frontend.feature.subject.data.paging.SubjectPagingSource
import com.example.studymind_frontend.feature.subject.data.paging.toDomain
import com.example.studymind_frontend.feature.subject.data.remote.CreateSubjectRequestDto
import com.example.studymind_frontend.feature.subject.data.remote.SubjectApi
import com.example.studymind_frontend.feature.subject.data.remote.UpdateSubjectRequestDto
import com.example.studymind_frontend.feature.subject.domain.model.Subject
import com.example.studymind_frontend.feature.subject.domain.model.SubjectSortOption
import com.example.studymind_frontend.feature.subject.domain.repository.SubjectRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SubjectRepositoryImpl @Inject constructor(
    private val subjectApi: SubjectApi,
    private val dispatchers: DispatcherProvider,
    private val json: Json
) : SubjectRepository {

    override fun observeSubjectsPaged(
        keyword: String?,
        sort: SubjectSortOption
    ): Flow<PagingData<Subject>> = Pager(
        config = PagingConfig(
            pageSize = AppConfig.DEFAULT_PAGE_SIZE,
            initialLoadSize = AppConfig.DEFAULT_PAGE_SIZE,
            enablePlaceholders = false
        ),
        pagingSourceFactory = {
            SubjectPagingSource(
                subjectApi = subjectApi,
                json = json,
                keyword = keyword,
                sort = sort
            )
        }
    ).flow

    override suspend fun getAllSubjects(keyword: String?): AppResult<List<Subject>> =
        withContext(dispatchers.io) {
            safeApiCall(json) {
                subjectApi.listSubjects(
                    page = 0,
                    size = AppConfig.MAX_PAGE_SIZE,
                    keyword = keyword?.trim()?.takeIf { it.isNotEmpty() },
                    sort = SubjectSortOption.NAME_ASC.apiValue
                )
            }.map { page -> page.content.map { it.toDomain() } }
        }

    override suspend fun getSubjectDetail(id: String): AppResult<Subject> =
        withContext(dispatchers.io) {
            safeApiCall(json) { subjectApi.getSubjectDetail(id) }.map { it.toDomain() }
        }

    override suspend fun createSubject(
        name: String,
        description: String?,
        examDate: String?,
        targetWeeklyMinutes: Int?
    ): AppResult<Subject> =
        withContext(dispatchers.io) {
            safeApiCall(json) {
                subjectApi.createSubject(
                    CreateSubjectRequestDto(
                        name = name.trim(),
                        description = description?.trim()?.takeIf { it.isNotEmpty() },
                        examDate = examDate?.trim()?.takeIf { it.isNotEmpty() },
                        targetWeeklyMinutes = targetWeeklyMinutes
                    )
                )
            }.map { it.toDomain() }
        }

    override suspend fun updateSubject(
        id: String,
        name: String?,
        description: String?,
        examDate: String?,
        clearExamDate: Boolean,
        targetWeeklyMinutes: Int?
    ): AppResult<Subject> = withContext(dispatchers.io) {
        safeApiCall(json) {
            subjectApi.updateSubject(
                id = id,
                request = UpdateSubjectRequestDto(
                    name = name?.trim(),
                    // Preserve empty string "" so Backend clears description to null on PATCH
                    description = description?.trim(),
                    examDate = if (clearExamDate) null else examDate?.trim()?.takeIf { it.isNotEmpty() },
                    clearExamDate = clearExamDate,
                    targetWeeklyMinutes = targetWeeklyMinutes
                )
            )
        }.map { it.toDomain() }
    }

    override suspend fun deleteSubject(id: String): AppResult<Unit> =
        withContext(dispatchers.io) {
            safeEmptyApiCall(json) { subjectApi.deleteSubject(id) }
        }
}
