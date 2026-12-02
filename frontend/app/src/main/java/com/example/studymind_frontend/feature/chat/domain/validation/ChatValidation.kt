package com.example.studymind_frontend.feature.chat.domain.validation

import com.example.studymind_frontend.core.config.AppConfig

object ChatValidation {
    const val MAX_TITLE_LENGTH = 255
    const val MAX_QUESTION_LENGTH = AppConfig.MAX_QUESTION_CHARACTERS
    const val MAX_DOCUMENTS_PER_CONVERSATION = AppConfig.MAX_DOCUMENTS_PER_CONVERSATION

    fun validateTitle(raw: String): String? {
        val cleaned = raw.trim()
        return when {
            cleaned.isEmpty() -> "Vui lòng nhập tên hội thoại."
            cleaned.length > MAX_TITLE_LENGTH -> "Tên hội thoại không được vượt quá $MAX_TITLE_LENGTH ký tự."
            else -> null
        }
    }

    fun validateOptionalCreateTitle(raw: String): String? {
        val cleaned = raw.trim()
        return if (cleaned.length > MAX_TITLE_LENGTH) {
            "Tên hội thoại không được vượt quá $MAX_TITLE_LENGTH ký tự."
        } else {
            null
        }
    }

    fun validateQuestion(raw: String): String? {
        val cleaned = raw.trim()
        return when {
            cleaned.isEmpty() -> "Vui lòng nhập câu hỏi."
            cleaned.length > MAX_QUESTION_LENGTH -> "Câu hỏi không được vượt quá $MAX_QUESTION_LENGTH ký tự."
            else -> null
        }
    }

    fun validateSelectedDocumentIds(ids: List<String>): String? = when {
        ids.isEmpty() -> "Vui lòng chọn ít nhất 1 tài liệu Sẵn sàng."
        ids.size > MAX_DOCUMENTS_PER_CONVERSATION ->
            "Mỗi hội thoại chỉ hỗ trợ tối đa $MAX_DOCUMENTS_PER_CONVERSATION tài liệu."
        else -> null
    }
}
