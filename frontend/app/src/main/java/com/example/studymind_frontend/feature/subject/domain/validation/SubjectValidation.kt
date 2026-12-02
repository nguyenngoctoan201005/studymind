package com.example.studymind_frontend.feature.subject.domain.validation

/**
 * Mirrors Backend SubjectService validation rules:
 * - name: required, 1..150 chars after trim
 * - description: optional, <= 2000 chars
 */
object SubjectValidation {
    const val MAX_NAME_LENGTH = 150
    const val MAX_DESCRIPTION_LENGTH = 2000

    fun validateName(raw: String): String? {
        val cleaned = raw.trim()
        return when {
            cleaned.isEmpty() -> "Vui lòng nhập tên môn học."
            cleaned.length > MAX_NAME_LENGTH -> "Tên môn học không được vượt quá $MAX_NAME_LENGTH ký tự."
            else -> null
        }
    }

    fun validateDescription(raw: String): String? {
        val cleaned = raw.trim()
        return if (cleaned.length > MAX_DESCRIPTION_LENGTH) {
            "Mô tả không được vượt quá $MAX_DESCRIPTION_LENGTH ký tự."
        } else {
            null
        }
    }
}
