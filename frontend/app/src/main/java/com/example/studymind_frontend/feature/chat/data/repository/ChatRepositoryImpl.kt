package com.example.studymind_frontend.feature.chat.data.repository

import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import com.example.studymind_frontend.core.common.AppResult
import com.example.studymind_frontend.core.common.DispatcherProvider
import com.example.studymind_frontend.core.common.map
import com.example.studymind_frontend.core.common.safeApiCall
import com.example.studymind_frontend.core.common.safeEmptyApiCall
import com.example.studymind_frontend.core.config.AppConfig
import com.example.studymind_frontend.feature.chat.data.paging.ConversationPagingSource
import com.example.studymind_frontend.feature.chat.data.paging.toDomain
import com.example.studymind_frontend.feature.chat.data.remote.AskQuestionRequestDto
import com.example.studymind_frontend.feature.chat.data.remote.ChatAiApi
import com.example.studymind_frontend.feature.chat.data.remote.ChatApi
import com.example.studymind_frontend.feature.chat.data.remote.CreateChatSessionRequestDto
import com.example.studymind_frontend.feature.chat.data.remote.UpdateChatSessionRequestDto
import com.example.studymind_frontend.feature.chat.data.remote.UpdateConversationDocumentsRequestDto
import com.example.studymind_frontend.feature.chat.domain.model.ChatMessage
import com.example.studymind_frontend.feature.chat.domain.model.ChatMessagePage
import com.example.studymind_frontend.feature.chat.domain.model.Conversation
import com.example.studymind_frontend.feature.chat.domain.model.ConversationDocument
import com.example.studymind_frontend.feature.chat.domain.model.ConversationSortOption
import com.example.studymind_frontend.feature.chat.domain.model.MessageSource
import com.example.studymind_frontend.feature.chat.domain.repository.ChatRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ChatRepositoryImpl @Inject constructor(
    private val chatApi: ChatApi,
    private val chatAiApi: ChatAiApi,
    private val dispatchers: DispatcherProvider,
    private val json: Json
) : ChatRepository {

    override fun observeConversationsPaged(
        keyword: String?,
        documentId: String?,
        sort: ConversationSortOption
    ): Flow<PagingData<Conversation>> = Pager(
        config = PagingConfig(
            pageSize = AppConfig.DEFAULT_PAGE_SIZE,
            initialLoadSize = AppConfig.DEFAULT_PAGE_SIZE,
            enablePlaceholders = false
        ),
        pagingSourceFactory = {
            ConversationPagingSource(
                chatApi = chatApi,
                json = json,
                keyword = keyword,
                documentId = documentId,
                sort = sort
            )
        }
    ).flow

    override suspend fun createConversation(
        documentIds: List<String>,
        title: String?
    ): AppResult<Conversation> = withContext(dispatchers.io) {
        safeApiCall(json) {
            chatApi.createConversation(
                CreateChatSessionRequestDto(
                    documentIds = documentIds.distinct(),
                    title = title?.trim()?.takeIf { it.isNotEmpty() }
                )
            )
        }.map { it.toDomain() }
    }

    override suspend fun getConversationDetail(conversationId: String): AppResult<Conversation> =
        withContext(dispatchers.io) {
            safeApiCall(json) { chatApi.getConversationDetail(conversationId) }.map { it.toDomain() }
        }

    override suspend fun renameConversation(
        conversationId: String,
        newTitle: String
    ): AppResult<Conversation> = withContext(dispatchers.io) {
        safeApiCall(json) {
            chatApi.updateConversation(
                conversationId = conversationId,
                request = UpdateChatSessionRequestDto(title = newTitle.trim())
            )
        }.map { it.toDomain() }
    }

    override suspend fun deleteConversation(conversationId: String): AppResult<Unit> =
        withContext(dispatchers.io) {
            safeEmptyApiCall(json) { chatApi.deleteConversation(conversationId) }
        }

    override suspend fun getConversationDocuments(
        conversationId: String
    ): AppResult<List<ConversationDocument>> = withContext(dispatchers.io) {
        safeApiCall(json) {
            chatApi.getConversationDocuments(conversationId)
        }.map { list -> list.map { it.toDomain() } }
    }

    override suspend fun updateConversationDocuments(
        conversationId: String,
        documentIds: List<String>
    ): AppResult<List<ConversationDocument>> = withContext(dispatchers.io) {
        safeApiCall(json) {
            chatApi.updateConversationDocuments(
                conversationId = conversationId,
                request = UpdateConversationDocumentsRequestDto(documentIds = documentIds.distinct())
            )
        }.map { list -> list.map { it.toDomain() } }
    }

    override suspend fun getMessagesPage(
        conversationId: String,
        page: Int,
        size: Int
    ): AppResult<ChatMessagePage> = withContext(dispatchers.io) {
        safeApiCall(json) {
            chatApi.listMessages(
                conversationId = conversationId,
                page = page,
                size = size,
                sort = "messageOrder,desc"
            )
        }.map { dto ->
            ChatMessagePage(
                messages = dto.content.map { it.toDomain() },
                page = dto.page,
                totalPages = dto.totalPages,
                isLast = dto.last
            )
        }
    }

    override suspend fun getMessageDetail(messageId: String): AppResult<ChatMessage> =
        withContext(dispatchers.io) {
            safeApiCall(json) { chatApi.getMessageDetail(messageId) }.map { it.toDomain() }
        }

    override suspend fun getMessageSources(messageId: String): AppResult<List<MessageSource>> =
        withContext(dispatchers.io) {
            safeApiCall(json) {
                chatApi.getMessageSources(messageId)
            }.map { list -> list.sortedBy { it.sourceOrder }.map { it.toDomain() } }
        }

    override suspend fun sendMessage(
        conversationId: String,
        content: String
    ): AppResult<ChatMessage> = withContext(dispatchers.io) {
        safeApiCall(json = json, indeterminateOnTimeout = true) {
            chatAiApi.sendMessage(
                conversationId = conversationId,
                request = AskQuestionRequestDto(content = content.trim())
            )
        }.map { it.toDomain() }
    }

    override suspend fun regenerateMessage(messageId: String): AppResult<ChatMessage> =
        withContext(dispatchers.io) {
            safeApiCall(json = json, indeterminateOnTimeout = true) {
                chatAiApi.regenerateMessage(messageId = messageId)
            }.map { it.toDomain() }
        }
}
