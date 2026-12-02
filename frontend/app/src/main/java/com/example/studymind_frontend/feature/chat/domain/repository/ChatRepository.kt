package com.example.studymind_frontend.feature.chat.domain.repository

import androidx.paging.PagingData
import com.example.studymind_frontend.core.common.AppResult
import com.example.studymind_frontend.feature.chat.domain.model.ChatMessage
import com.example.studymind_frontend.feature.chat.domain.model.ChatMessagePage
import com.example.studymind_frontend.feature.chat.domain.model.Conversation
import com.example.studymind_frontend.feature.chat.domain.model.ConversationDocument
import com.example.studymind_frontend.feature.chat.domain.model.ConversationSortOption
import com.example.studymind_frontend.feature.chat.domain.model.MessageSource
import kotlinx.coroutines.flow.Flow

interface ChatRepository {
    fun observeConversationsPaged(
        keyword: String? = null,
        documentId: String? = null,
        sort: ConversationSortOption = ConversationSortOption.UPDATED_DESC
    ): Flow<PagingData<Conversation>>

    suspend fun createConversation(
        documentIds: List<String>,
        title: String? = null
    ): AppResult<Conversation>

    suspend fun getConversationDetail(conversationId: String): AppResult<Conversation>

    suspend fun renameConversation(conversationId: String, newTitle: String): AppResult<Conversation>

    suspend fun deleteConversation(conversationId: String): AppResult<Unit>

    suspend fun getConversationDocuments(conversationId: String): AppResult<List<ConversationDocument>>

    suspend fun updateConversationDocuments(
        conversationId: String,
        documentIds: List<String>
    ): AppResult<List<ConversationDocument>>

    /**
     * Fetches paginated messages sorted newest-first (`sort=messageOrder,desc`) per spec.
     */
    suspend fun getMessagesPage(
        conversationId: String,
        page: Int,
        size: Int = 20
    ): AppResult<ChatMessagePage>

    suspend fun getMessageDetail(messageId: String): AppResult<ChatMessage>

    suspend fun getMessageSources(messageId: String): AppResult<List<MessageSource>>

    /**
     * Sends a RAG question on @AiRetrofit (retryOnConnectionFailure = false, indeterminateOnTimeout = true).
     */
    suspend fun sendMessage(conversationId: String, content: String): AppResult<ChatMessage>

    /**
     * Regenerates the latest ASSISTANT message on @AiRetrofit (indeterminateOnTimeout = true).
     */
    suspend fun regenerateMessage(messageId: String): AppResult<ChatMessage>
}
