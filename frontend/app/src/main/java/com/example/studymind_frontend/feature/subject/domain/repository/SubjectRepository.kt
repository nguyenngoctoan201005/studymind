package com.example.studymind_frontend.feature.subject.domain.repository

import androidx.paging.PagingData
import com.example.studymind_frontend.core.common.AppResult
import com.example.studymind_frontend.feature.subject.domain.model.Subject
import com.example.studymind_frontend.feature.subject.domain.model.SubjectSortOption
import kotlinx.coroutines.flow.Flow

interface SubjectRepository {
    fun observeSubjectsPaged(
        keyword: String? = null,
        sort: SubjectSortOption = SubjectSortOption.NAME_ASC
    ): Flow<PagingData<Subject>>

    /**
     * Fetches up to 100 subjects (name,asc) for filter chip bar & assignment sheets.
     */
    suspend fun getAllSubjects(keyword: String? = null): AppResult<List<Subject>>

    suspend fun getSubjectDetail(id: String): AppResult<Subject>

    suspend fun createSubject(name: String, description: String?): AppResult<Subject>

    suspend fun updateSubject(id: String, name: String?, description: String?): AppResult<Subject>

    suspend fun deleteSubject(id: String): AppResult<Unit>
}
