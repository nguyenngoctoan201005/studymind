package com.studymind.backend.flashcard.controller

import com.studymind.backend.common.response.ApiResponse
import com.studymind.backend.common.response.PageResponse
import com.studymind.backend.flashcard.dto.CreateFlashcardDeckRequest
import com.studymind.backend.flashcard.dto.CreateFlashcardRequest
import com.studymind.backend.flashcard.dto.CreateFlashcardsFromMessageRequest
import com.studymind.backend.flashcard.dto.CreateFromMessageResponse
import com.studymind.backend.flashcard.dto.DueFlashcardsResponse
import com.studymind.backend.flashcard.dto.FlashcardDeckDetailResponse
import com.studymind.backend.flashcard.dto.FlashcardDeckSummaryResponse
import com.studymind.backend.flashcard.dto.FlashcardResponse
import com.studymind.backend.flashcard.dto.GenerateFlashcardDeckRequest
import com.studymind.backend.flashcard.dto.ReviewFlashcardRequest
import com.studymind.backend.flashcard.dto.UpdateFlashcardDeckRequest
import com.studymind.backend.flashcard.dto.UpdateFlashcardRequest
import com.studymind.backend.flashcard.service.FlashcardService
import com.studymind.backend.security.model.SecurityUser
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springframework.http.ResponseEntity
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.*
import org.springframework.web.servlet.support.ServletUriComponentsBuilder
import java.util.UUID

@RestController
@RequestMapping("/api/v1/flashcards")
@Tag(name = "Flashcards", description = "AI flashcards generation, deck management, and SM-2 spaced repetition review")
class FlashcardController(
    private val flashcardService: FlashcardService
) {
    @PostMapping("/decks")
    @Operation(summary = "Create an empty flashcard deck")
    fun createDeck(
        @AuthenticationPrincipal principal: SecurityUser,
        @Valid @RequestBody request: CreateFlashcardDeckRequest
    ): ResponseEntity<ApiResponse<FlashcardDeckDetailResponse>> {
        val created = flashcardService.createDeck(principal.id, request)
        val location = ServletUriComponentsBuilder
            .fromCurrentRequest()
            .path("/{id}")
            .buildAndExpand(created.id)
            .toUri()
        return ResponseEntity
            .created(location)
            .body(ApiResponse.success(data = created, message = "Flashcard deck created successfully"))
    }

    @PostMapping("/decks/generate")
    @Operation(summary = "Generate an AI flashcard deck from an owned READY document or subject")
    fun generateDeck(
        @AuthenticationPrincipal principal: SecurityUser,
        @Valid @RequestBody request: GenerateFlashcardDeckRequest
    ): ResponseEntity<ApiResponse<FlashcardDeckDetailResponse>> {
        val created = flashcardService.generateDeck(principal.id, request)
        val location = ServletUriComponentsBuilder
            .fromCurrentContextPath()
            .path("/api/v1/flashcards/decks/{id}")
            .buildAndExpand(created.id)
            .toUri()
        return ResponseEntity
            .created(location)
            .body(ApiResponse.success(data = created, message = "Flashcard deck generated successfully"))
    }

    @PostMapping("/from-message")
    @Operation(summary = "Generate and save flashcards directly from an AI assistant message in RAG chat")
    fun createFromMessage(
        @AuthenticationPrincipal principal: SecurityUser,
        @Valid @RequestBody request: CreateFlashcardsFromMessageRequest
    ): ResponseEntity<ApiResponse<CreateFromMessageResponse>> {
        val created = flashcardService.createCardsFromMessage(principal.id, request)
        return ResponseEntity.ok(
            ApiResponse.success(data = created, message = "Flashcards created from chat message")
        )
    }

    @GetMapping("/decks")
    @Operation(summary = "List user's flashcard decks with due/mastered statistics")
    fun listDecks(
        @AuthenticationPrincipal principal: SecurityUser,
        @RequestParam(name = "documentId", required = false) documentId: UUID?,
        @RequestParam(name = "subjectId", required = false) subjectId: UUID?,
        @RequestParam(name = "page", defaultValue = "0") page: Int,
        @RequestParam(name = "size", defaultValue = "20") size: Int
    ): ResponseEntity<ApiResponse<PageResponse<FlashcardDeckSummaryResponse>>> {
        val result = flashcardService.listDecks(principal.id, documentId, subjectId, page, size)
        return ResponseEntity.ok(ApiResponse.success(data = result, message = "Flashcard decks retrieved successfully"))
    }

    @GetMapping("/decks/{deckId}")
    @Operation(summary = "Get flashcard deck detail with all cards")
    fun getDeckDetail(
        @AuthenticationPrincipal principal: SecurityUser,
        @PathVariable deckId: UUID
    ): ResponseEntity<ApiResponse<FlashcardDeckDetailResponse>> {
        val detail = flashcardService.getDeckDetail(principal.id, deckId)
        return ResponseEntity.ok(ApiResponse.success(data = detail, message = "Flashcard deck retrieved successfully"))
    }

    @PatchMapping("/decks/{deckId}")
    @Operation(summary = "Update flashcard deck title or description")
    fun updateDeck(
        @AuthenticationPrincipal principal: SecurityUser,
        @PathVariable deckId: UUID,
        @Valid @RequestBody request: UpdateFlashcardDeckRequest
    ): ResponseEntity<ApiResponse<FlashcardDeckDetailResponse>> {
        val updated = flashcardService.updateDeck(principal.id, deckId, request)
        return ResponseEntity.ok(ApiResponse.success(data = updated, message = "Flashcard deck updated successfully"))
    }

    @DeleteMapping("/decks/{deckId}")
    @Operation(summary = "Delete an owned flashcard deck and its cards")
    fun deleteDeck(
        @AuthenticationPrincipal principal: SecurityUser,
        @PathVariable deckId: UUID
    ): ResponseEntity<Void> {
        flashcardService.deleteDeck(principal.id, deckId)
        return ResponseEntity.noContent().build()
    }

    @PostMapping("/decks/{deckId}/cards")
    @Operation(summary = "Add a manual flashcard to an owned deck")
    fun addCard(
        @AuthenticationPrincipal principal: SecurityUser,
        @PathVariable deckId: UUID,
        @Valid @RequestBody request: CreateFlashcardRequest
    ): ResponseEntity<ApiResponse<FlashcardResponse>> {
        val created = flashcardService.addCard(principal.id, deckId, request)
        val location = ServletUriComponentsBuilder
            .fromCurrentContextPath()
            .path("/api/v1/flashcards/cards/{cardId}")
            .buildAndExpand(created.id)
            .toUri()
        return ResponseEntity
            .created(location)
            .body(ApiResponse.success(data = created, message = "Flashcard created successfully"))
    }

    @PatchMapping("/cards/{cardId}")
    @Operation(summary = "Update an owned flashcard's front, back, or hint")
    fun updateCard(
        @AuthenticationPrincipal principal: SecurityUser,
        @PathVariable cardId: UUID,
        @Valid @RequestBody request: UpdateFlashcardRequest
    ): ResponseEntity<ApiResponse<FlashcardResponse>> {
        val updated = flashcardService.updateCard(principal.id, cardId, request)
        return ResponseEntity.ok(ApiResponse.success(data = updated, message = "Flashcard updated successfully"))
    }

    @DeleteMapping("/cards/{cardId}")
    @Operation(summary = "Delete an owned flashcard")
    fun deleteCard(
        @AuthenticationPrincipal principal: SecurityUser,
        @PathVariable cardId: UUID
    ): ResponseEntity<Void> {
        flashcardService.deleteCard(principal.id, cardId)
        return ResponseEntity.noContent().build()
    }

    @GetMapping("/due")
    @Operation(summary = "Get due flashcards queue for SM-2 review")
    fun getDueCards(
        @AuthenticationPrincipal principal: SecurityUser,
        @RequestParam(name = "deckId", required = false) deckId: UUID?,
        @RequestParam(name = "subjectId", required = false) subjectId: UUID?,
        @RequestParam(name = "documentId", required = false) documentId: UUID?,
        @RequestParam(name = "limit", defaultValue = "30") limit: Int
    ): ResponseEntity<ApiResponse<DueFlashcardsResponse>> {
        val due = flashcardService.getDueCards(principal.id, deckId, subjectId, documentId, limit)
        return ResponseEntity.ok(ApiResponse.success(data = due, message = "Due flashcards retrieved successfully"))
    }

    @PostMapping("/cards/{cardId}/review")
    @Operation(summary = "Submit an SM-2 spaced repetition review rating for an owned flashcard")
    fun reviewCard(
        @AuthenticationPrincipal principal: SecurityUser,
        @PathVariable cardId: UUID,
        @Valid @RequestBody request: ReviewFlashcardRequest
    ): ResponseEntity<ApiResponse<FlashcardResponse>> {
        val updated = flashcardService.reviewCard(principal.id, cardId, request)
        return ResponseEntity.ok(ApiResponse.success(data = updated, message = "Flashcard review recorded"))
    }
}
