package com.example.studymind_frontend.feature.document.domain.model

enum class SummaryType(val label: String, val description: String) {
    SHORT("Ngắn gọn", "Tổng quan nhanh các luận điểm chính"),
    DETAILED("Chi tiết", "Phân tích đầy đủ cấu trúc và nội dung quan trọng"),
    KEY_POINTS("Ý chính", "Gạch đầu dòng các ý cốt lõi dễ ôn tập"),
    GLOSSARY("Thuật ngữ", "Bảng thuật ngữ & khái niệm kèm số trang nguồn"),
    STUDY_GUIDE("Đề cương thi", "Mục tiêu, trọng tâm, bẫy dễ nhầm & câu hỏi tự kiểm tra");

    companion object {
        fun fromRaw(raw: String?): SummaryType =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: DETAILED
    }
}

data class DocumentSummary(
    val id: String,
    val documentId: String,
    val summaryType: SummaryType,
    val content: String,
    val modelName: String,
    val processingVersion: Int,
    val stale: Boolean,
    val createdAt: String,
    val updatedAt: String
)

data class DownloadedPdfResult(
    val fileName: String,
    val savedLocationDescription: String,
    val bytesWritten: Long
)
