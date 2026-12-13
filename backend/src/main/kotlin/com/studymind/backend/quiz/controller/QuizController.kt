package com.studymind.backend.quiz.controller

import com.studymind.backend.common.response.ApiResponse
import com.studymind.backend.common.response.PageResponse
import com.studymind.backend.quiz.dto.CheckQuizAnswerRequest
import com.studymind.backend.quiz.dto.CreateWrongPracticeQuizRequest
import com.studymind.backend.quiz.dto.GenerateQuizRequest
import com.studymind.backend.quiz.dto.QuizAttemptResultResponse
import com.studymind.backend.quiz.dto.QuizAttemptSummaryResponse
import com.studymind.backend.quiz.dto.QuizDetailResponse
import com.studymind.backend.quiz.dto.QuizQuestionCheckResponse
import com.studymind.backend.quiz.dto.QuizSummaryResponse
import com.studymind.backend.quiz.dto.SubmitQuizAttemptRequest
import com.studymind.backend.quiz.dto.WrongQuestionResponse
import com.studymind.backend.quiz.service.QuizService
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
@RequestMapping("/api/v1/quizzes")
@Tag(name = "Quizzes", description = "AI quiz generation, attempts, grading, and wrong-question bank")
class QuizController(
    private val quizService: QuizService
) {
    @PostMapping("/generate")
    @Operation(summary = "Generate an AI quiz from an owned READY document or subject")
    fun generateQuiz(
        @AuthenticationPrincipal principal: SecurityUser,
        @Valid @RequestBody request: GenerateQuizRequest
    ): ResponseEntity<ApiResponse<QuizDetailResponse>> {
        val created = quizService.generateQuiz(principal.id, request)
        val location = ServletUriComponentsBuilder
            .fromCurrentContextPath()
            .path("/api/v1/quizzes/{id}")
            .buildAndExpand(created.id)
            .toUri()
        return ResponseEntity
            .created(location)
            .body(ApiResponse.success(data = created, message = "Quiz generated successfully"))
    }

    @GetMapping
    @Operation(summary = "List user's quizzes with optional document or subject filters")
    fun listQuizzes(
        @AuthenticationPrincipal principal: SecurityUser,
        @RequestParam(name = "documentId", required = false) documentId: UUID?,
        @RequestParam(name = "subjectId", required = false) subjectId: UUID?,
        @RequestParam(name = "page", defaultValue = "0") page: Int,
        @RequestParam(name = "size", defaultValue = "20") size: Int
    ): ResponseEntity<ApiResponse<PageResponse<QuizSummaryResponse>>> {
        val result = quizService.listQuizzes(principal.id, documentId, subjectId, page, size)
        return ResponseEntity.ok(ApiResponse.success(data = result, message = "Quizzes retrieved successfully"))
    }

    @GetMapping("/wrong-questions")
    @Operation(summary = "List questions the user answered incorrectly in their latest attempts")
    fun listWrongQuestions(
        @AuthenticationPrincipal principal: SecurityUser,
        @RequestParam(name = "documentId", required = false) documentId: UUID?,
        @RequestParam(name = "subjectId", required = false) subjectId: UUID?,
        @RequestParam(name = "limit", defaultValue = "30") limit: Int
    ): ResponseEntity<ApiResponse<List<WrongQuestionResponse>>> {
        val items = quizService.listWrongQuestions(principal.id, documentId, subjectId, limit)
        return ResponseEntity.ok(ApiResponse.success(data = items, message = "Wrong questions retrieved successfully"))
    }

    @PostMapping("/wrong-questions/practice")
    @Operation(summary = "Create a practice quiz directly from the user's wrong-question bank")
    fun createWrongPracticeQuiz(
        @AuthenticationPrincipal principal: SecurityUser,
        @Valid @RequestBody request: CreateWrongPracticeQuizRequest
    ): ResponseEntity<ApiResponse<QuizDetailResponse>> {
        val created = quizService.createWrongPracticeQuiz(principal.id, request)
        val location = ServletUriComponentsBuilder
            .fromCurrentContextPath()
            .path("/api/v1/quizzes/{id}")
            .buildAndExpand(created.id)
            .toUri()
        return ResponseEntity
            .created(location)
            .body(ApiResponse.success(data = created, message = "Practice quiz created from wrong questions"))
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get quiz detail with questions ready for taking")
    fun getQuizDetail(
        @AuthenticationPrincipal principal: SecurityUser,
        @PathVariable id: UUID
    ): ResponseEntity<ApiResponse<QuizDetailResponse>> {
        val detail = quizService.getQuizDetail(principal.id, id)
        return ResponseEntity.ok(ApiResponse.success(data = detail, message = "Quiz retrieved successfully"))
    }

    @PostMapping("/{id}/questions/{questionId}/check")
    @Operation(summary = "Check a single quiz question answer immediately with explanation and source page")
    fun checkQuestionAnswer(
        @AuthenticationPrincipal principal: SecurityUser,
        @PathVariable id: UUID,
        @PathVariable questionId: UUID,
        @Valid @RequestBody request: CheckQuizAnswerRequest
    ): ResponseEntity<ApiResponse<QuizQuestionCheckResponse>> {
        val feedback = quizService.checkQuestionAnswer(principal.id, id, questionId, request)
        return ResponseEntity.ok(ApiResponse.success(data = feedback, message = "Answer checked successfully"))
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete an owned quiz and its attempts")
    fun deleteQuiz(
        @AuthenticationPrincipal principal: SecurityUser,
        @PathVariable id: UUID
    ): ResponseEntity<Void> {
        quizService.deleteQuiz(principal.id, id)
        return ResponseEntity.noContent().build()
    }

    @PostMapping("/{id}/attempts")
    @Operation(summary = "Start a new attempt for an owned quiz")
    fun startAttempt(
        @AuthenticationPrincipal principal: SecurityUser,
        @PathVariable id: UUID
    ): ResponseEntity<ApiResponse<QuizAttemptSummaryResponse>> {
        val attempt = quizService.startAttempt(principal.id, id)
        val location = ServletUriComponentsBuilder
            .fromCurrentContextPath()
            .path("/api/v1/quizzes/attempts/{attemptId}")
            .buildAndExpand(attempt.id)
            .toUri()
        return ResponseEntity
            .created(location)
            .body(ApiResponse.success(data = attempt, message = "Quiz attempt started"))
    }

    @GetMapping("/{id}/attempts")
    @Operation(summary = "List user's attempts for an owned quiz")
    fun listQuizAttempts(
        @AuthenticationPrincipal principal: SecurityUser,
        @PathVariable id: UUID
    ): ResponseEntity<ApiResponse<List<QuizAttemptSummaryResponse>>> {
        val attempts = quizService.listQuizAttempts(principal.id, id)
        return ResponseEntity.ok(ApiResponse.success(data = attempts, message = "Quiz attempts retrieved successfully"))
    }

    @PostMapping("/attempts/{attemptId}/submit")
    @Operation(summary = "Submit answers for an in-progress quiz attempt and receive graded review")
    fun submitAttempt(
        @AuthenticationPrincipal principal: SecurityUser,
        @PathVariable attemptId: UUID,
        @Valid @RequestBody request: SubmitQuizAttemptRequest
    ): ResponseEntity<ApiResponse<QuizAttemptResultResponse>> {
        val result = quizService.submitAttempt(principal.id, attemptId, request)
        return ResponseEntity.ok(ApiResponse.success(data = result, message = "Quiz attempt graded successfully"))
    }

    @GetMapping("/attempts/{attemptId}")
    @Operation(summary = "Get graded result and explanations for a quiz attempt")
    fun getAttemptResult(
        @AuthenticationPrincipal principal: SecurityUser,
        @PathVariable attemptId: UUID
    ): ResponseEntity<ApiResponse<QuizAttemptResultResponse>> {
        val result = quizService.getAttemptResult(principal.id, attemptId)
        return ResponseEntity.ok(ApiResponse.success(data = result, message = "Quiz attempt retrieved successfully"))
    }
}
