package com.studymind.backend.ai

import com.studymind.backend.ai.config.RagProperties
import com.studymind.backend.ai.llm.LlmGenerationOptions
import com.studymind.backend.ai.llm.LlmMessage
import com.studymind.backend.ai.llm.LlmResult
import com.studymind.backend.ai.llm.LlmService
import com.studymind.backend.ai.model.DocumentChunk
import com.studymind.backend.ai.rag.PromptBuilder
import com.studymind.backend.chat.enums.StudyMode
import com.studymind.backend.flashcard.service.FlashcardGenerationService
import com.studymind.backend.quiz.enums.QuizDifficulty
import com.studymind.backend.quiz.enums.QuizQuestionType
import com.studymind.backend.quiz.service.QuizGenerationService
import com.studymind.backend.quiz.service.SourceChunkItem
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import tools.jackson.databind.ObjectMapper
import java.util.UUID

class ActiveLearningAiUnitTest {

    private val objectMapper = ObjectMapper()
    private val docId = UUID.randomUUID()
    private val userId = UUID.randomUUID()

    private fun sampleChunks(): List<SourceChunkItem> = listOf(
        SourceChunkItem(
            refIndex = 1,
            documentId = docId,
            documentTitle = "Hệ điều hành",
            chunk = DocumentChunk(
                pointId = UUID.randomUUID(),
                chunkId = "c1",
                documentId = docId,
                userId = userId,
                pageNumber = 12,
                chunkIndex = 0,
                processingVersion = 1,
                content = "Deadlock xảy ra khi bốn điều kiện Coffman đồng thời thỏa mãn: Mutual Exclusion, Hold and Wait, No Preemption và Circular Wait.",
                estimatedTokens = 40
            )
        ),
        SourceChunkItem(
            refIndex = 2,
            documentId = docId,
            documentTitle = "Hệ điều hành",
            chunk = DocumentChunk(
                pointId = UUID.randomUUID(),
                chunkId = "c2",
                documentId = docId,
                userId = userId,
                pageNumber = 15,
                chunkIndex = 1,
                processingVersion = 1,
                content = "Thuật toán Banker kiểm tra trạng thái an toàn trước khi cấp phát tài nguyên.",
                estimatedTokens = 25
            )
        )
    )

    @Test
    fun `PromptBuilder preserves grounding rules and injects StudyMode pedagogical instructions`() {
        val builder = PromptBuilder(RagProperties())

        val qaPrompt = builder.buildSystemInstructions(StudyMode.QA)
        val socraticPrompt = builder.buildSystemInstructions(StudyMode.SOCRATIC)
        val feynmanPrompt = builder.buildSystemInstructions(StudyMode.FEYNMAN)
        val examPrompt = builder.buildSystemInstructions(StudyMode.EXAM_DRILL)

        assertTrue(qaPrompt.contains("<document_context>"))
        assertTrue(socraticPrompt.contains("<document_context>") && socraticPrompt.contains("SOCRATIC"))
        assertTrue(feynmanPrompt.contains("<document_context>") && feynmanPrompt.contains("FEYNMAN"))
        assertTrue(examPrompt.contains("<document_context>") && examPrompt.contains("EXAM DRILL"))

        val historyAfterExamQ = listOf(
            com.studymind.backend.ai.rag.ConversationHistoryTurn(
                com.studymind.backend.ai.llm.LlmMessageRole.USER,
                "Hãy hỏi tôi câu vấn đáp đầu tiên về Deadlock"
            ),
            com.studymind.backend.ai.rag.ConversationHistoryTurn(
                com.studymind.backend.ai.llm.LlmMessageRole.ASSISTANT,
                "### Câu hỏi vấn đáp\nHãy nêu 4 điều kiện Coffman gây ra Deadlock?"
            )
        )
        assertTrue(builder.isExamDrillGradingTurn(StudyMode.EXAM_DRILL, "Mutual Exclusion và Circular Wait", historyAfterExamQ))
        assertTrue(!builder.isExamDrillGradingTurn(StudyMode.EXAM_DRILL, "Đổi câu khác đi", historyAfterExamQ))
        assertEquals(
            "Hãy nêu 4 điều kiện Coffman gây ra Deadlock?",
            builder.extractLastQuestionSnippet(historyAfterExamQ.last().content)
        )
    }

    @Test
    fun `QuizGenerationService parses fenced JSON, maps verified source pages, and drops invalid items`() {
        val fakeLlm = object : LlmService {
            override fun generate(messages: List<LlmMessage>): LlmResult = error("unused")
            override fun generate(messages: List<LlmMessage>, options: LlmGenerationOptions): LlmResult {
                assertTrue(options.jsonMode)
                return LlmResult(
                    modelName = "test-model",
                    content = """
                        ```json
                        {
                          "title": "Ôn tập Deadlock",
                          "questions": [
                            {
                              "questionType": "MCQ",
                              "questionText": "Có bao nhiêu điều kiện Coffman gây ra Deadlock?",
                              "options": ["2", "3", "4", "5"],
                              "correctOptionIndex": 2,
                              "explanation": "Có 4 điều kiện: Mutual Exclusion, Hold and Wait, No Preemption, Circular Wait.",
                              "sourceRef": 1,
                              "sourcePageNumber": 12,
                              "sourceExcerpt": "Deadlock xảy ra khi bốn điều kiện Coffman đồng thời thỏa mãn"
                            },
                            {
                              "questionType": "TRUE_FALSE",
                              "questionText": "Thuật toán Banker kiểm tra trạng thái an toàn trước khi cấp phát tài nguyên.",
                              "options": ["Đúng", "Sai"],
                              "correctOptionIndex": 0,
                              "explanation": "Đúng theo trang 15.",
                              "sourceRef": 2,
                              "sourcePageNumber": 15
                            },
                            {
                              "questionType": "MCQ",
                              "questionText": "Câu lỗi chỉ số đáp án vượt quá số lựa chọn",
                              "options": ["A", "B"],
                              "correctOptionIndex": 5,
                              "explanation": "Invalid"
                            }
                          ]
                        }
                        ```
                    """.trimIndent()
                )
            }
        }

        val service = QuizGenerationService(fakeLlm, objectMapper)
        val result = service.generateQuiz("Hệ điều hành", sampleChunks(), 5, QuizDifficulty.MEDIUM)

        assertEquals("Ôn tập Deadlock", result.suggestedTitle)
        assertEquals(2, result.questions.size)
        assertEquals(QuizQuestionType.MCQ, result.questions[0].questionType)
        assertEquals(12, result.questions[0].sourcePageNumber)
        assertEquals(docId, result.questions[0].sourceDocumentId)
        assertEquals(QuizQuestionType.TRUE_FALSE, result.questions[1].questionType)
        assertEquals(15, result.questions[1].sourcePageNumber)
    }

    @Test
    fun `FlashcardGenerationService parses cards from document chunks and deduplicates fronts`() {
        val fakeLlm = object : LlmService {
            override fun generate(messages: List<LlmMessage>): LlmResult = error("unused")
            override fun generate(messages: List<LlmMessage>, options: LlmGenerationOptions): LlmResult {
                assertTrue(options.jsonMode)
                return LlmResult(
                    modelName = "test-model",
                    content = """
                        {
                          "title": "Thẻ Deadlock",
                          "description": "Khái niệm Deadlock và Banker",
                          "cards": [
                            {
                              "frontText": "4 điều kiện Coffman của Deadlock là gì?",
                              "backText": "Mutual Exclusion, Hold and Wait, No Preemption, Circular Wait.",
                              "hint": "MHNC",
                              "sourceRef": 1
                            },
                            {
                              "frontText": "4 điều kiện Coffman của Deadlock là gì?",
                              "backText": "Trùng mặt trước nên phải bỏ",
                              "sourceRef": 1
                            },
                            {
                              "frontText": "Thuật toán Banker dùng để làm gì?",
                              "backText": "Kiểm tra trạng thái an toàn trước khi cấp phát tài nguyên.",
                              "sourceRef": 2
                            }
                          ]
                        }
                    """.trimIndent()
                )
            }
        }

        val service = FlashcardGenerationService(fakeLlm, objectMapper)
        val deck = service.generateDeckFromChunks("Hệ điều hành", sampleChunks(), 10)

        assertEquals("Thẻ Deadlock", deck.suggestedTitle)
        assertEquals(2, deck.cards.size)
        assertEquals(12, deck.cards[0].sourcePageNumber)
        assertEquals(15, deck.cards[1].sourcePageNumber)
    }
}
