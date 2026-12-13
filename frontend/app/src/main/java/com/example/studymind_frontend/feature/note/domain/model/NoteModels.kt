package com.example.studymind_frontend.feature.note.domain.model

enum class NoteColorTag(val apiValue: String, val label: String) {
    DEFAULT("DEFAULT", "Mặc định"),
    BLUE("BLUE", "Xanh dương"),
    GREEN("GREEN", "Xanh lá"),
    AMBER("AMBER", "Vàng cam"),
    PURPLE("PURPLE", "Tím"),
    ROSE("ROSE", "Hồng");

    companion object {
        fun fromRaw(raw: String?): NoteColorTag =
            entries.firstOrNull { it.apiValue.equals(raw, ignoreCase = true) } ?: DEFAULT
    }
}

data class DocumentBookmark(
    val id: String,
    val documentId: String,
    val pageNumber: Int,
    val label: String?,
    val createdAt: String
)

data class StudyNote(
    val id: String,
    val subjectId: String?,
    val subjectName: String?,
    val documentId: String?,
    val documentTitle: String?,
    val pageNumber: Int?,
    val sourceMessageId: String?,
    val title: String,
    val content: String,
    val colorTag: NoteColorTag,
    val isPinned: Boolean,
    val createdAt: String,
    val updatedAt: String
)
