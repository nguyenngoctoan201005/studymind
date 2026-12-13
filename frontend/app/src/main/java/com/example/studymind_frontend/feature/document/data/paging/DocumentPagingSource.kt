package com.example.studymind_frontend.feature.document.data.paging

import androidx.paging.PagingSource
import androidx.paging.PagingState
import com.example.studymind_frontend.core.common.AppError
import com.example.studymind_frontend.core.common.AppResult
import com.example.studymind_frontend.core.common.UiErrorMapper
import com.example.studymind_frontend.core.common.safeApiCall
import com.example.studymind_frontend.core.config.AppConfig
import com.example.studymind_frontend.feature.document.data.remote.DocumentApi
import com.example.studymind_frontend.feature.document.data.remote.DocumentResponseDto
import com.example.studymind_frontend.feature.document.domain.model.DocumentItem
import com.example.studymind_frontend.feature.document.domain.model.DocumentQuery
import com.example.studymind_frontend.feature.document.domain.model.DocumentSourceFormat
import com.example.studymind_frontend.feature.document.domain.model.DocumentStatus
import com.example.studymind_frontend.feature.document.domain.model.SubjectFilter
import kotlinx.serialization.json.Json

class DocumentPagingException(val appError: AppError) :
    Exception(UiErrorMapper.map(appError).message)

class DocumentPagingSource(
    private val documentApi: DocumentApi,
    private val json: Json,
    private val query: DocumentQuery
) : PagingSource<Int, DocumentItem>() {

    override fun getRefreshKey(state: PagingState<Int, DocumentItem>): Int? {
        val anchor = state.anchorPosition ?: return null
        val page = state.closestPageToPosition(anchor)
        return page?.prevKey?.plus(1) ?: page?.nextKey?.minus(1)
    }

    override suspend fun load(params: LoadParams<Int>): LoadResult<Int, DocumentItem> {
        val pageIndex = params.key ?: 0
        val pageSize = params.loadSize.coerceIn(1, AppConfig.MAX_PAGE_SIZE)

        val subjectId = (query.subjectFilter as? SubjectFilter.BySubject)?.subjectId
        val uncategorized = query.subjectFilter is SubjectFilter.Uncategorized

        val result = safeApiCall(json) {
            documentApi.listDocuments(
                page = pageIndex,
                size = pageSize,
                keyword = query.keyword.trim().takeIf { it.isNotEmpty() },
                status = query.statusFilter?.name,
                subjectId = subjectId,
                uncategorized = uncategorized,
                sort = query.sort.apiValue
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
            is AppResult.Error -> LoadResult.Error(DocumentPagingException(result.error))
        }
    }
}

internal fun DocumentResponseDto.toDomain(): DocumentItem = DocumentItem(
    id = id,
    title = title,
    fileName = fileName,
    fileSize = fileSize,
    contentType = contentType,
    totalPages = totalPages,
    totalChunks = totalChunks,
    processingVersion = processingVersion,
    status = DocumentStatus.fromRaw(status),
    subjectId = subjectId,
    processedAt = processedAt,
    lastReadPage = lastReadPage,
    maxReadPage = maxReadPage,
    readingProgressPercent = readingProgressPercent,
    lastOpenedAt = lastOpenedAt,
    createdAt = createdAt,
    updatedAt = updatedAt,
    sourceFormat = DocumentSourceFormat.fromRaw(sourceFormat)
)
