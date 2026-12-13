package com.studymind.backend.chat.controller

import com.studymind.backend.chat.dto.AskQuestionRequest
import com.studymind.backend.chat.dto.ChatMessageResponse
import com.studymind.backend.chat.dto.ChatSessionResponse
import com.studymind.backend.chat.dto.ConversationDocumentSummary
import com.studymind.backend.chat.dto.CreateChatSessionRequest
import com.studymind.backend.chat.dto.UpdateChatSessionRequest
import com.studymind.backend.chat.dto.UpdateConversationDocumentsRequest
import com.studymind.backend.chat.service.ChatMessageService
import com.studymind.backend.chat.service.ChatSessionService
import com.studymind.backend.common.response.ApiResponse
import com.studymind.backend.common.response.PageResponse
import com.studymind.backend.security.model.SecurityUser
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.servlet.support.ServletUriComponentsBuilder
import java.util.UUID

@RestController
@RequestMapping("/api/v1/conversations")
@Tag(name = "Conversations", description = "Conversation session management and conversation message endpoints")
class ChatController(
    private val chatSessionService: ChatSessionService,
    private val chatMessageService: ChatMessageService
) {
    @PostMapping
    @Operation(summary = "Create a new conversation linked to an owned READY document")
    fun createConversation(
        @AuthenticationPrincipal principal: SecurityUser,
        @Valid @RequestBody request: CreateChatSessionRequest
    ): ResponseEntity<ApiResponse<ChatSessionResponse>> {
        val created = chatSessionService.createConversation(principal.id, request)
        val location = ServletUriComponentsBuilder
            .fromCurrentRequest()
            .path("/{id}")
            .buildAndExpand(created.id)
            .toUri()

        return ResponseEntity
            .created(location)
            .body(ApiResponse.success(data = created, message = "Conversation created successfully"))
    }

    @GetMapping
    @Operation(summary = "List authenticated user's conversations with search, document filter, pagination, and sorting")
    fun listConversations(
        @AuthenticationPrincipal principal: SecurityUser,
        @RequestParam(name = "page", defaultValue = "0") page: Int,
        @RequestParam(name = "size", defaultValue = "20") size: Int,
        @RequestParam(name = "keyword", required = false) keyword: String?,
        @RequestParam(name = "documentId", required = false) documentId: UUID?,
        @RequestParam(name = "sort", defaultValue = "updatedAt,desc") sort: String
    ): ResponseEntity<ApiResponse<PageResponse<ChatSessionResponse>>> {
        val result = chatSessionService.listConversations(
            userId = principal.id,
            page = page,
            size = size,
            keyword = keyword,
            documentId = documentId,
            sortRaw = sort
        )
        return ResponseEntity.ok(
            ApiResponse.success(data = result, message = "Conversations retrieved successfully")
        )
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get metadata detail of an owned conversation (without message history)")
    fun getConversationDetail(
        @AuthenticationPrincipal principal: SecurityUser,
        @PathVariable id: UUID
    ): ResponseEntity<ApiResponse<ChatSessionResponse>> {
        val detail = chatSessionService.getConversationDetail(principal.id, id)
        return ResponseEntity.ok(
            ApiResponse.success(data = detail, message = "Conversation retrieved successfully")
        )
    }

    @PatchMapping("/{id}")
    @Operation(summary = "Rename an owned conversation")
    fun updateConversation(
        @AuthenticationPrincipal principal: SecurityUser,
        @PathVariable id: UUID,
        @Valid @RequestBody request: UpdateChatSessionRequest
    ): ResponseEntity<ApiResponse<ChatSessionResponse>> {
        val updated = chatSessionService.updateConversation(principal.id, id, request)
        return ResponseEntity.ok(
            ApiResponse.success(data = updated, message = "Conversation updated successfully")
        )
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete an owned conversation and its messages/sources without deleting linked documents")
    fun deleteConversation(
        @AuthenticationPrincipal principal: SecurityUser,
        @PathVariable id: UUID
    ): ResponseEntity<Void> {
        chatSessionService.deleteConversation(principal.id, id)
        return ResponseEntity.noContent().build()
    }

    @GetMapping("/{id}/documents")
    @Operation(summary = "Get the list of documents currently linked to an owned conversation")
    fun getConversationDocuments(
        @AuthenticationPrincipal principal: SecurityUser,
        @PathVariable id: UUID
    ): ResponseEntity<ApiResponse<List<ConversationDocumentSummary>>> {
        val documents = chatSessionService.getConversationDocuments(principal.id, id)
        return ResponseEntity.ok(
            ApiResponse.success(data = documents, message = "Conversation documents retrieved successfully")
        )
    }

    @PutMapping("/{id}/documents")
    @Operation(summary = "Replace the set of READY documents linked to an owned conversation")
    fun updateConversationDocuments(
        @AuthenticationPrincipal principal: SecurityUser,
        @PathVariable id: UUID,
        @Valid @RequestBody request: UpdateConversationDocumentsRequest
    ): ResponseEntity<ApiResponse<List<ConversationDocumentSummary>>> {
        val updated = chatSessionService.updateConversationDocuments(principal.id, id, request)
        return ResponseEntity.ok(
            ApiResponse.success(data = updated, message = "Conversation documents updated successfully")
        )
    }

    @PostMapping("/{id}/messages")
    @Operation(summary = "Send a question to an owned conversation and receive an AI RAG answer with citations")
    fun sendMessage(
        @AuthenticationPrincipal principal: SecurityUser,
        @PathVariable id: UUID,
        @Valid @RequestBody request: AskQuestionRequest
    ): ResponseEntity<ApiResponse<ChatMessageResponse>> {
        val assistantMessage = chatMessageService.sendMessage(principal.id, id, request)
        val location = ServletUriComponentsBuilder
            .fromCurrentContextPath()
            .path("/api/v1/messages/{messageId}")
            .buildAndExpand(assistantMessage.id)
            .toUri()

        return ResponseEntity
            .created(location)
            .body(ApiResponse.success(data = assistantMessage, message = "Answer generated successfully"))
    }

    @PostMapping(
        value = ["/{id}/messages/stream"],
        produces = [MediaType.TEXT_EVENT_STREAM_VALUE]
    )
    @Operation(summary = "Stream an AI RAG answer with real-time SSE token deltas and source citations")
    fun streamMessage(
        @AuthenticationPrincipal principal: SecurityUser,
        @PathVariable id: UUID,
        @Valid @RequestBody request: AskQuestionRequest
    ): SseEmitter = chatMessageService.streamMessage(principal.id, id, request)

    @GetMapping("/{id}/messages")
    @Operation(summary = "Get paginated message history of an owned conversation in chronological order")
    fun listMessages(
        @AuthenticationPrincipal principal: SecurityUser,
        @PathVariable id: UUID,
        @RequestParam(name = "page", defaultValue = "0") page: Int,
        @RequestParam(name = "size", defaultValue = "20") size: Int,
        @RequestParam(name = "sort", defaultValue = "messageOrder,asc") sort: String
    ): ResponseEntity<ApiResponse<PageResponse<ChatMessageResponse>>> {
        val result = chatMessageService.listMessages(
            userId = principal.id,
            conversationId = id,
            page = page,
            size = size,
            sortRaw = sort
        )
        return ResponseEntity.ok(
            ApiResponse.success(data = result, message = "Messages retrieved successfully")
        )
    }
}
