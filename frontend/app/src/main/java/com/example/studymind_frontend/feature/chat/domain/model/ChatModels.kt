package com.example.studymind_frontend.feature.chat.domain.model

import com.example.studymind_frontend.core.common.AppError
import com.example.studymind_frontend.feature.document.domain.model.DocumentStatus
import java.text.Normalizer

enum class StudyMode(
    val apiValue: String,
    val label: String,
    val description: String
) {
    QA("QA", "Hỏi đáp nhanh", "Trả lời trực tiếp vào trọng tâm kèm trích dẫn trang nguồn"),
    SOCRATIC("SOCRATIC", "Gia sư Socratic", "Gợi mở bằng câu hỏi dẫn dắt giúp bạn tự suy luận từng bước"),
    FEYNMAN("FEYNMAN", "Giải thích dễ hiểu", "Diễn giải trực quan bằng ví dụ gần gũi rồi đối chiếu thuật ngữ"),
    EXAM_DRILL("EXAM_DRILL", "Vấn đáp ôn thi", "AI hỏi từng câu kiểm tra và chấm nhận xét câu trả lời của bạn");

    companion object {
        fun fromRaw(raw: String?): StudyMode =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: QA
    }
}

enum class MessageRole {
    USER,
    ASSISTANT,
    SYSTEM;

    companion object {
        fun fromRaw(raw: String?): MessageRole =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: ASSISTANT
    }
}

enum class ConversationSortOption(val apiValue: String, val label: String) {
    UPDATED_DESC("updatedAt,desc", "Mới cập nhật"),
    CREATED_DESC("createdAt,desc", "Mới tạo nhất"),
    TITLE_ASC("title,asc", "Tên A–Z")
}

data class ConversationDocument(
    val id: String,
    val title: String,
    val fileName: String,
    val status: DocumentStatus,
    val totalPages: Int?,
    val totalChunks: Int
)

data class Conversation(
    val id: String,
    val title: String,
    val studyMode: StudyMode = StudyMode.QA,
    val documents: List<ConversationDocument>,
    val messageCount: Long,
    val createdAt: String,
    val updatedAt: String
) {
    val readyDocuments: List<ConversationDocument>
        get() = documents.filter { it.status == DocumentStatus.READY }

    val hasReadyDocument: Boolean
        get() = readyDocuments.isNotEmpty()

    val hasUnavailableDocuments: Boolean
        get() = documents.any { it.status != DocumentStatus.READY }
}

data class MessageSource(
    val id: String,
    val documentId: String?,
    val documentName: String,
    val qdrantPointId: String,
    val pageNumber: Int,
    val excerpt: String,
    val relevanceScore: Double,
    val processingVersion: Int,
    val sourceOrder: Int
) {
    /**
     * Qualitative semantic match label based on cosine similarity (never presented as AI accuracy).
     */
    val matchLevelLabel: String
        get() = when {
            relevanceScore >= 0.75 -> "Khớp cao"
            relevanceScore >= 0.50 -> "Khớp khá"
            else -> "Liên quan"
        }
}

data class ChatMessage(
    val id: String,
    val conversationId: String,
    val role: MessageRole,
    val content: String,
    val messageOrder: Int,
    val modelName: String?,
    val sources: List<MessageSource>,
    val createdAt: String,
    val isOptimistic: Boolean = false
) {
    /**
     * True when this ASSISTANT reply indicates that the attached documents do not contain
     * enough information to answer the user's question (or has no verified document citations).
     */
    val isInsufficientContextAnswer: Boolean
        get() = role == MessageRole.ASSISTANT && (sources.isEmpty() || isDocumentRefusalAnswer(content))

    /**
     * Flashcards and study notes can only be created from persisted ASSISTANT messages grounded in document content.
     */
    val canCreateFlashcard: Boolean
        get() = role == MessageRole.ASSISTANT && !isOptimistic && !isInsufficientContextAnswer

    val canSaveAsNote: Boolean
        get() = canCreateFlashcard

    companion object {
        private const val MAX_REFUSAL_ANSWER_CHARS = 360
        private val DIACRITICS_REGEX = Regex("\\p{InCombiningDiacriticalMarks}+")
        private val REFUSAL_PATTERNS = listOf(
            Regex("\\b(tai lieu|van ban|ngu canh).{0,30}(khong cung cap|khong co thong tin|khong de cap|khong chua|chua de cap)\\b"),
            Regex("\\b(khong cung cap du thong tin|khong co du thong tin|khong tim thay thong tin)\\b"),
            Regex("\\b(does not (provide|contain|mention)|do not (provide|contain|mention)|no information (available|provided|in the document)|not mentioned in the (provided )?document)\\b")
        )

        fun isDocumentRefusalAnswer(answer: String): Boolean {
            val trimmed = answer.trim()
            if (trimmed.isEmpty() || trimmed.length > MAX_REFUSAL_ANSWER_CHARS) return false
            val nfd = Normalizer.normalize(trimmed.lowercase(), Normalizer.Form.NFD)
            val folded = DIACRITICS_REGEX.replace(nfd, "").replace('đ', 'd')
            return REFUSAL_PATTERNS.any { it.containsMatchIn(folded) }
        }
    }
}

data class ChatMessagePage(
    val messages: List<ChatMessage>,
    val page: Int,
    val totalPages: Int,
    val isLast: Boolean
)

sealed interface ChatStreamEvent {
    data class Status(val stage: String, val message: String) : ChatStreamEvent
    data class Sources(val sources: List<MessageSource>) : ChatStreamEvent
    data class Delta(val text: String) : ChatStreamEvent
    data class Done(val message: ChatMessage) : ChatStreamEvent
    data class Error(val error: AppError) : ChatStreamEvent
}
