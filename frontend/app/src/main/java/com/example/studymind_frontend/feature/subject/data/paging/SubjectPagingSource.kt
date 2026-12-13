package com.example.studymind_frontend.feature.subject.data.paging

import androidx.paging.PagingSource
import androidx.paging.PagingState
import com.example.studymind_frontend.core.common.AppError
import com.example.studymind_frontend.core.common.AppResult
import com.example.studymind_frontend.core.common.UiErrorMapper
import com.example.studymind_frontend.core.common.safeApiCall
import com.example.studymind_frontend.core.config.AppConfig
import com.example.studymind_frontend.feature.subject.data.remote.SubjectApi
import com.example.studymind_frontend.feature.subject.data.remote.SubjectResponseDto
import com.example.studymind_frontend.feature.subject.domain.model.Subject
import com.example.studymind_frontend.feature.subject.domain.model.SubjectSortOption
import kotlinx.serialization.json.Json

class SubjectPagingException(val appError: AppError) :
    Exception(UiErrorMapper.map(appError).message)

class SubjectPagingSource(
    private val subjectApi: SubjectApi,
    private val json: Json,
    private val keyword: String?,
    private val sort: SubjectSortOption
) : PagingSource<Int, Subject>() {

    override fun getRefreshKey(state: PagingState<Int, Subject>): Int? {
        val anchor = state.anchorPosition ?: return null
        val page = state.closestPageToPosition(anchor)
        return page?.prevKey?.plus(1) ?: page?.nextKey?.minus(1)
    }

    override suspend fun load(params: LoadParams<Int>): LoadResult<Int, Subject> {
        val pageIndex = params.key ?: 0
        val pageSize = params.loadSize.coerceIn(1, AppConfig.MAX_PAGE_SIZE)

        val result = safeApiCall(json) {
            subjectApi.listSubjects(
                page = pageIndex,
                size = pageSize,
                keyword = keyword?.trim()?.takeIf { it.isNotEmpty() },
                sort = sort.apiValue
            )
        }

        return when (result) {
            is AppResult.Success -> {
                val pageData = result.data
                val items = pageData.content.map { it.toDomain() }
                val nextKey = if (pageData.last || items.isEmpty()) null else pageIndex + 1
                val prevKey = if (pageIndex == 0) null else pageIndex - 1
                LoadResult.Page(
                    data = items,
                    prevKey = prevKey,
                    nextKey = nextKey
                )
            }
            is AppResult.Error -> LoadResult.Error(SubjectPagingException(result.error))
        }
    }
}

internal fun SubjectResponseDto.toDomain(): Subject = Subject(
    id = id,
    name = name,
    description = description,
    documentCount = documentCount,
    createdAt = createdAt,
    updatedAt = updatedAt,
    examDate = examDate,
    daysUntilExam = daysUntilExam,
    targetWeeklyMinutes = targetWeeklyMinutes
)
