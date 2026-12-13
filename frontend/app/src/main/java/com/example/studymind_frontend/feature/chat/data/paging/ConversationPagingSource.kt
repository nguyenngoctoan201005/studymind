package com.example.studymind_frontend.feature.chat.data.paging

import androidx.paging.PagingSource
import androidx.paging.PagingState
import com.example.studymind_frontend.core.common.AppError
import com.example.studymind_frontend.core.common.AppResult
import com.example.studymind_frontend.core.common.UiErrorMapper
import com.example.studymind_frontend.core.common.safeApiCall
import com.example.studymind_frontend.core.config.AppConfig
import com.example.studymind_frontend.feature.chat.data.remote.ChatApi
import com.example.studymind_frontend.feature.chat.data.remote.ChatMessageResponseDto
import com.example.studymind_frontend.feature.chat.data.remote.ChatSessionResponseDto
import com.example.studymind_frontend.feature.chat.data.remote.ConversationDocumentSummaryDto
import com.example.studymind_frontend.feature.chat.data.remote.MessageSourceResponseDto
import com.example.studymind_frontend.feature.chat.domain.model.ChatMessage
import com.example.studymind_frontend.feature.chat.domain.model.Conversation
import com.example.studymind_frontend.feature.chat.domain.model.ConversationDocument
import com.example.studymind_frontend.feature.chat.domain.model.ConversationSortOption
import com.example.studymind_frontend.feature.chat.domain.model.MessageRole
import com.example.studymind_frontend.feature.chat.domain.model.MessageSource
import com.example.studymind_frontend.feature.chat.domain.model.StudyMode
import com.example.studymind_frontend.feature.document.domain.model.DocumentStatus
import kotlinx.serialization.json.Json

class ConversationPagingException(val appError: AppError) :
    Exception(UiErrorMapper.map(appError).message)

class ConversationPagingSource(
    private val chatApi: ChatApi,
    private val json: Json,
    private val keyword: String?,
    private val documentId: String?,
    private val sort: ConversationSortOption
) : PagingSource<Int, Conversation>() {

    override fun getRefreshKey(state: PagingState<Int, Conversation>): Int? {
        val anchor = state.anchorPosition ?: return null
        val page = state.closestPageToPosition(anchor)
        return page?.prevKey?.plus(1) ?: page?.nextKey?.minus(1)
    }

    override suspend fun load(params: LoadParams<Int>): LoadResult<Int, Conversation> {
        val pageIndex = params.key ?: 0
        val pageSize = params.loadSize.coerceIn(1, AppConfig.MAX_PAGE_SIZE)

        val result = safeApiCall(json) {
            chatApi.listConversations(
                page = pageIndex,
                size = pageSize,
                keyword = keyword?.trim()?.takeIf { it.isNotEmpty() },
                documentId = documentId,
                sort = sort.apiValue
            )
        }

        return when (result) {
            is AppResult.Success -> {
                val pageData = result.data
                val items = pageData.content.map { it.toDomain() }
                val nextKey = if (pageData.last || items.isEmpty()) null else pageIndex + 1
                val prevKey = if (pageIndex == 0) null else pageIndex - 1
                LoadResult.Page(data = items, prevKey = prevKey, nextKey = nextKey)
            }
            is AppResult.Error -> LoadResult.Error(ConversationPagingException(result.error))
        }
    }
}

internal fun ConversationDocumentSummaryDto.toDomain(): ConversationDocument = ConversationDocument(
    id = id,
    title = title,
    fileName = fileName,
    status = DocumentStatus.fromRaw(status),
    totalPages = totalPages,
    totalChunks = totalChunks
)

internal fun ChatSessionResponseDto.toDomain(): Conversation {
    val resolvedDocs = when {
        documents.isNotEmpty() -> documents.map { it.toDomain() }
        document != null -> listOf(document.toDomain())
        else -> emptyList()
    }
    return Conversation(
        id = id,
        title = title,
        studyMode = StudyMode.fromRaw(studyMode),
        documents = resolvedDocs,
        messageCount = messageCount,
        createdAt = createdAt,
        updatedAt = updatedAt
    )
}

internal fun MessageSourceResponseDto.toDomain(): MessageSource = MessageSource(
    id = id,
    documentId = documentId,
    documentName = documentName,
    qdrantPointId = qdrantPointId,
    pageNumber = pageNumber,
    excerpt = excerpt,
    relevanceScore = relevanceScore,
    processingVersion = processingVersion,
    sourceOrder = sourceOrder
)

internal fun ChatMessageResponseDto.toDomain(): ChatMessage = ChatMessage(
    id = id,
    conversationId = conversationId,
    role = MessageRole.fromRaw(role),
    content = content,
    messageOrder = messageOrder,
    modelName = modelName,
    sources = sources.sortedBy { it.sourceOrder }.map { it.toDomain() },
    createdAt = createdAt
)
