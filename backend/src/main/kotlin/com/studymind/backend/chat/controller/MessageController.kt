package com.studymind.backend.chat.controller

import com.studymind.backend.chat.dto.ChatMessageResponse
import com.studymind.backend.chat.dto.MessageSourceResponse
import com.studymind.backend.chat.service.ChatMessageService
import com.studymind.backend.common.response.ApiResponse
import com.studymind.backend.security.model.SecurityUser
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.http.ResponseEntity
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

@RestController
@RequestMapping("/api/v1/messages")
@Tag(name = "Messages", description = "Chat message detail, source citations, and AI answer regeneration")
class MessageController(
    private val chatMessageService: ChatMessageService
) {
    @GetMapping("/{id}")
    @Operation(summary = "Get detail of an owned chat message including its citations")
    fun getMessageDetail(
        @AuthenticationPrincipal principal: SecurityUser,
        @PathVariable id: UUID
    ): ResponseEntity<ApiResponse<ChatMessageResponse>> {
        val detail = chatMessageService.getMessageDetail(principal.id, id)
        return ResponseEntity.ok(
            ApiResponse.success(data = detail, message = "Message retrieved successfully")
        )
    }

    @GetMapping("/{id}/sources")
    @Operation(summary = "Get persisted source citations for an owned chat message")
    fun getMessageSources(
        @AuthenticationPrincipal principal: SecurityUser,
        @PathVariable id: UUID
    ): ResponseEntity<ApiResponse<List<MessageSourceResponse>>> {
        val sources = chatMessageService.getMessageSources(principal.id, id)
        return ResponseEntity.ok(
            ApiResponse.success(data = sources, message = "Message sources retrieved successfully")
        )
    }

    @PostMapping("/{id}/regenerate")
    @Operation(summary = "Regenerate the latest ASSISTANT answer in an owned conversation using RAG")
    fun regenerateMessage(
        @AuthenticationPrincipal principal: SecurityUser,
        @PathVariable id: UUID
    ): ResponseEntity<ApiResponse<ChatMessageResponse>> {
        val regenerated = chatMessageService.regenerateMessage(principal.id, id)
        return ResponseEntity.ok(
            ApiResponse.success(data = regenerated, message = "Answer regenerated successfully")
        )
    }
}
