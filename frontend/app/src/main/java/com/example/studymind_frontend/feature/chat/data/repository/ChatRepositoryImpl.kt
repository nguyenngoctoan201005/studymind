package com.example.studymind_frontend.feature.chat.data.repository

import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import com.example.studymind_frontend.core.common.ApiErrorCode
import com.example.studymind_frontend.core.common.AppError
import com.example.studymind_frontend.core.common.AppResult
import com.example.studymind_frontend.core.common.DispatcherProvider
import com.example.studymind_frontend.core.common.map
import com.example.studymind_frontend.core.common.parseErrorResponse
import com.example.studymind_frontend.core.common.safeApiCall
import com.example.studymind_frontend.core.common.safeEmptyApiCall
import com.example.studymind_frontend.core.config.AppConfig
import com.example.studymind_frontend.feature.chat.data.paging.ConversationPagingSource
import com.example.studymind_frontend.feature.chat.data.paging.toDomain
import com.example.studymind_frontend.feature.chat.data.remote.AskQuestionRequestDto
import com.example.studymind_frontend.feature.chat.data.remote.ChatAiApi
import com.example.studymind_frontend.feature.chat.data.remote.ChatApi
import com.example.studymind_frontend.feature.chat.data.remote.ChatMessageResponseDto
import com.example.studymind_frontend.feature.chat.data.remote.CreateChatSessionRequestDto
import com.example.studymind_frontend.feature.chat.data.remote.MessageSourceResponseDto
import com.example.studymind_frontend.feature.chat.data.remote.UpdateChatSessionRequestDto
import com.example.studymind_frontend.feature.chat.data.remote.UpdateConversationDocumentsRequestDto
import com.example.studymind_frontend.feature.chat.domain.model.ChatMessage
import com.example.studymind_frontend.feature.chat.domain.model.ChatMessagePage
import com.example.studymind_frontend.feature.chat.domain.model.ChatStreamEvent
import com.example.studymind_frontend.feature.chat.domain.model.Conversation
import com.example.studymind_frontend.feature.chat.domain.model.ConversationDocument
import com.example.studymind_frontend.feature.chat.domain.model.ConversationSortOption
import com.example.studymind_frontend.feature.chat.domain.model.MessageSource
import com.example.studymind_frontend.feature.chat.domain.model.StudyMode
import com.example.studymind_frontend.feature.chat.domain.repository.ChatRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.IOException
import java.net.SocketTimeoutException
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
        title: String?,
        studyMode: StudyMode
    ): AppResult<Conversation> = withContext(dispatchers.io) {
        safeApiCall(json) {
            chatApi.createConversation(
                CreateChatSessionRequestDto(
                    documentIds = documentIds.distinct(),
                    title = title?.trim()?.takeIf { it.isNotEmpty() },
                    studyMode = studyMode.apiValue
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

    override suspend fun updateStudyMode(
        conversationId: String,
        studyMode: StudyMode
    ): AppResult<Conversation> = withContext(dispatchers.io) {
        safeApiCall(json) {
            chatApi.updateConversation(
                conversationId = conversationId,
                request = UpdateChatSessionRequestDto(studyMode = studyMode.apiValue)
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

    override fun sendMessageStream(
        conversationId: String,
        content: String
    ): Flow<ChatStreamEvent> = flow {
        try {
            val response = chatAiApi.streamMessage(
                conversationId = conversationId,
                request = AskQuestionRequestDto(content = content.trim())
            )
            if (!response.isSuccessful) {
                emit(ChatStreamEvent.Error(parseErrorResponse(response, json)))
                return@flow
            }
            val body = response.body()
            if (body == null) {
                emit(
                    ChatStreamEvent.Error(
                        AppError.Api(
                            httpStatus = response.code(),
                            errorCode = ApiErrorCode.INTERNAL_SERVER_ERROR,
                            rawCode = null,
                            rawMessage = "Empty SSE response body"
                        )
                    )
                )
                return@flow
            }

            var receivedTerminal = false
            body.use { responseBody ->
                val source = responseBody.source()
                var currentEvent: String? = null
                val dataBuffer = StringBuilder()

                suspend fun dispatchFrame() {
                    val payload = dataBuffer.toString().trim()
                    val eventName = currentEvent?.trim().orEmpty()
                    currentEvent = null
                    dataBuffer.setLength(0)
                    if (payload.isEmpty()) return

                    when (eventName) {
                        "status" -> {
                            runCatching { json.decodeFromString<SseStatusPayload>(payload) }
                                .getOrNull()
                                ?.let { emit(ChatStreamEvent.Status(it.stage, it.message)) }
                        }
                        "sources" -> {
                            runCatching { json.decodeFromString<List<MessageSourceResponseDto>>(payload) }
                                .getOrNull()
                                ?.let { list -> emit(ChatStreamEvent.Sources(list.sortedBy { it.sourceOrder }.map { it.toDomain() })) }
                        }
                        "delta" -> {
                            runCatching { json.decodeFromString<SseDeltaPayload>(payload) }
                                .getOrNull()
                                ?.takeIf { it.text.isNotEmpty() }
                                ?.let { emit(ChatStreamEvent.Delta(it.text)) }
                        }
                        "done" -> {
                            val msg = runCatching { json.decodeFromString<ChatMessageResponseDto>(payload) }.getOrNull()
                            if (msg != null) {
                                receivedTerminal = true
                                emit(ChatStreamEvent.Done(msg.toDomain()))
                            }
                        }
                        "error" -> {
                            val err = runCatching { json.decodeFromString<SseErrorPayload>(payload) }.getOrNull()
                            receivedTerminal = true
                            emit(
                                ChatStreamEvent.Error(
                                    AppError.Api(
                                        httpStatus = err?.status ?: 500,
                                        errorCode = ApiErrorCode.fromCode(err?.code),
                                        rawCode = err?.code,
                                        rawMessage = err?.message ?: "Không thể tạo phản hồi AI."
                                    )
                                )
                            )
                        }
                    }
                }

                while (true) {
                    currentCoroutineContext().ensureActive()
                    val line = source.readUtf8Line() ?: break
                    when {
                        line.isEmpty() -> dispatchFrame()
                        line.startsWith(":") -> Unit
                        line.startsWith("event:") -> currentEvent = line.removePrefix("event:").trim()
                        line.startsWith("data:") -> {
                            if (dataBuffer.isNotEmpty()) dataBuffer.append('\n')
                            dataBuffer.append(line.removePrefix("data:").trimStart())
                        }
                    }
                }
                if (dataBuffer.isNotEmpty()) {
                    dispatchFrame()
                }
            }

            if (!receivedTerminal) {
                emit(
                    ChatStreamEvent.Error(
                        AppError.Timeout(
                            rawMessage = "Stream ended before completion event",
                            isIndeterminateState = true
                        )
                    )
                )
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (ste: SocketTimeoutException) {
            emit(
                ChatStreamEvent.Error(
                    AppError.Timeout(
                        rawMessage = ste.message,
                        isIndeterminateState = true,
                        cause = ste
                    )
                )
            )
        } catch (ioe: IOException) {
            emit(ChatStreamEvent.Error(AppError.Network(rawMessage = ioe.message, cause = ioe)))
        } catch (t: Throwable) {
            emit(ChatStreamEvent.Error(AppError.Unknown(rawMessage = t.message, cause = t)))
        }
    }.flowOn(dispatchers.io)

    @Serializable
    private data class SseStatusPayload(
        val stage: String = "",
        val message: String = ""
    )

    @Serializable
    private data class SseDeltaPayload(
        val text: String = ""
    )

    @Serializable
    private data class SseErrorPayload(
        val code: String? = null,
        val message: String? = null,
        val status: Int? = null
    )

    override suspend fun regenerateMessage(messageId: String): AppResult<ChatMessage> =
        withContext(dispatchers.io) {
            safeApiCall(json = json, indeterminateOnTimeout = true) {
                chatAiApi.regenerateMessage(messageId = messageId)
            }.map { it.toDomain() }
        }
}
