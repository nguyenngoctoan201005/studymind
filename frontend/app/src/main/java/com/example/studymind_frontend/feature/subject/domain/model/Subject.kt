package com.example.studymind_frontend.feature.subject.domain.model

data class Subject(
    val id: String,
    val name: String,
    val description: String?,
    val documentCount: Long,
    val createdAt: String,
    val updatedAt: String,
    val examDate: String? = null,
    val daysUntilExam: Long? = null,
    val targetWeeklyMinutes: Int = 180
)

enum class SubjectSortOption(val apiValue: String, val label: String) {
    NAME_ASC("name,asc", "Tên A–Z"),
    NAME_DESC("name,desc", "Tên Z–A"),
    UPDATED_DESC("updatedAt,desc", "Mới cập nhật")
}
