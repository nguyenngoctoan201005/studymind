package com.example.studymind_frontend.core.common

data class UiError(
    val message: String,
    val fieldErrors: Map<String, String> = emptyMap(),
    val errorCode: ApiErrorCode? = null,
    val isRetryable: Boolean = false,
    val requiresSessionReset: Boolean = false,
    val isIndeterminateTimeout: Boolean = false
)

/**
 * Centralized mapper translating [AppError] and Backend [ApiErrorCode] into
 * concise Vietnamese messages aligned with StudyMind Error UX guidelines.
 */
object UiErrorMapper {

    fun map(error: AppError): UiError = when (error) {
        is AppError.Network -> UiError(
            message = "Không thể kết nối tới máy chủ. Vui lòng kiểm tra mạng và thử lại.",
            isRetryable = true
        )

        is AppError.Timeout -> UiError(
            message = if (error.isIndeterminateState) {
                "Yêu cầu mất nhiều thời gian hơn dự kiến. Đang kiểm tra lại trạng thái xử lý trên máy chủ."
            } else {
                "Kết nối quá thời gian chờ. Vui lòng thử lại."
            },
            isRetryable = true,
            isIndeterminateTimeout = error.isIndeterminateState
        )

        is AppError.Unknown -> UiError(
            message = "Đã xảy ra lỗi không mong muốn. Vui lòng thử lại sau.",
            isRetryable = true
        )

        is AppError.Api -> mapApiError(error)
    }

    private fun mapApiError(error: AppError.Api): UiError {
        val localizedFieldErrors = error.fieldErrors
        val message = when (error.errorCode) {
            // Common
            ApiErrorCode.VALIDATION_ERROR ->
                "Vui lòng kiểm tra lại thông tin đã nhập."
            ApiErrorCode.INVALID_REQUEST,
            ApiErrorCode.MISSING_PARAMETER,
            ApiErrorCode.INVALID_PAGINATION,
            ApiErrorCode.INVALID_SORT_FIELD ->
                "Yêu cầu không hợp lệ. Vui lòng thử lại."
            ApiErrorCode.RESOURCE_NOT_FOUND ->
                "Không tìm thấy dữ liệu yêu cầu."
            ApiErrorCode.METHOD_NOT_ALLOWED ->
                "Thao tác không được hỗ trợ."
            ApiErrorCode.CONFLICT,
            ApiErrorCode.DATA_INTEGRITY_VIOLATION ->
                "Dữ liệu đang bị xung đột. Vui lòng tải lại và thử lại."
            ApiErrorCode.INTERNAL_SERVER_ERROR ->
                "Máy chủ đang gặp sự cố. Vui lòng thử lại sau."

            // Auth & Security
            ApiErrorCode.INVALID_CREDENTIALS ->
                "Email hoặc mật khẩu không chính xác."
            ApiErrorCode.ACCOUNT_INACTIVE ->
                "Tài khoản của bạn hiện đang bị vô hiệu hóa."
            ApiErrorCode.UNAUTHORIZED,
            ApiErrorCode.TOKEN_EXPIRED,
            ApiErrorCode.TOKEN_INVALID ->
                "Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại."
            ApiErrorCode.FORBIDDEN ->
                "Bạn không có quyền thực hiện thao tác này."
            ApiErrorCode.INVALID_CURRENT_PASSWORD ->
                "Mật khẩu hiện tại không đúng."
            ApiErrorCode.PASSWORD_REUSE_NOT_ALLOWED ->
                "Mật khẩu mới phải khác mật khẩu hiện tại."

            // User & Subject
            ApiErrorCode.USER_NOT_FOUND ->
                "Không tìm thấy thông tin tài khoản."
            ApiErrorCode.USER_ALREADY_EXISTS ->
                "Email này đã được sử dụng cho một tài khoản khác."
            ApiErrorCode.SUBJECT_NOT_FOUND ->
                "Không tìm thấy môn học hoặc môn học đã bị xóa."
            ApiErrorCode.SUBJECT_ALREADY_EXISTS ->
                "Tên môn học này đã tồn tại."

            // Document & Storage
            ApiErrorCode.DOCUMENT_NOT_FOUND ->
                "Không tìm thấy tài liệu hoặc tài liệu đã bị xóa."
            ApiErrorCode.DOCUMENT_SUMMARY_NOT_FOUND ->
                "Tài liệu chưa có bản tóm tắt cho chế độ này."
            ApiErrorCode.INVALID_DOCUMENT_STATUS,
            ApiErrorCode.INVALID_SUMMARY_TYPE ->
                "Tham số trạng thái hoặc loại tóm tắt không hợp lệ."
            ApiErrorCode.DOCUMENT_PROCESSING_CONFLICT ->
                "Không thể xóa tài liệu trong khi hệ thống đang xử lý."
            ApiErrorCode.DOCUMENT_PROCESS_CONFLICT ->
                "Tài liệu không ở trạng thái phù hợp để kích hoạt xử lý."
            ApiErrorCode.DOCUMENT_RETRY_CONFLICT ->
                "Chỉ có thể thử lại với tài liệu đang ở trạng thái thất bại."
            ApiErrorCode.DOCUMENT_NOT_READY ->
                "Tài liệu chưa sẵn sàng. Vui lòng chờ xử lý hoàn tất."
            ApiErrorCode.DOCUMENT_SUMMARY_IN_PROGRESS ->
                "Hệ thống đang tạo tóm tắt cho tài liệu này. Vui lòng chờ hoàn tất."
            ApiErrorCode.DOCUMENT_SUMMARY_STALE ->
                "Tài liệu vừa thay đổi trong lúc tạo tóm tắt. Vui lòng thử lại."
            ApiErrorCode.DOCUMENT_DELETE_CONFLICT ->
                "Dữ liệu chỉ mục của tài liệu chưa sẵn sàng để xóa. Vui lòng thử lại sau."
            ApiErrorCode.DOCUMENT_PROCESSING_UNAVAILABLE ->
                "Hàng đợi xử lý tài liệu đang bận. Vui lòng thử lại sau ít giây."
            ApiErrorCode.DOCUMENT_SUMMARY_EMPTY ->
                "Tài liệu chưa có dữ liệu văn bản để tóm tắt."
            ApiErrorCode.PDF_EMPTY_CONTENT ->
                "Tài liệu không có văn bản có thể trích xuất (có thể chỉ chứa ảnh/bản scan, chưa hỗ trợ OCR)."
            ApiErrorCode.PDF_EXTRACTION_ERROR ->
                "Không thể trích xuất văn bản từ tài liệu này (có thể tệp bị mã hóa, hỏng hoặc vượt giới hạn trang)."
            ApiErrorCode.FILE_NOT_FOUND ->
                "Không tìm thấy tệp tài liệu gốc trên máy chủ."
            ApiErrorCode.EMPTY_FILE ->
                "Tệp tải lên đang trống."
            ApiErrorCode.INVALID_PDF_FILE ->
                "Tệp tài liệu không hợp lệ hoặc đã bị hỏng."
            ApiErrorCode.UNSUPPORTED_FILE_TYPE ->
                "Chỉ hỗ trợ tải lên tệp định dạng PDF (.pdf), PowerPoint (.pptx) hoặc Word (.docx)."
            ApiErrorCode.INVALID_FILE_PATH,
            ApiErrorCode.STORAGE_ERROR ->
                "Lỗi lưu trữ tệp trên máy chủ. Vui lòng thử lại."
            ApiErrorCode.FILE_TOO_LARGE ->
                "Dung lượng tệp vượt quá giới hạn tối đa 20 MB."

            // Chat & RAG
            ApiErrorCode.CHAT_SESSION_NOT_FOUND ->
                "Không tìm thấy cuộc hội thoại hoặc hội thoại đã bị xóa."
            ApiErrorCode.CHAT_MESSAGE_NOT_FOUND ->
                "Không tìm thấy tin nhắn yêu cầu."
            ApiErrorCode.CONVERSATION_DOCUMENT_UNAVAILABLE ->
                "Hội thoại hiện không còn tài liệu sẵn sàng. Hãy chọn tài liệu khác để tiếp tục."
            ApiErrorCode.CONVERSATION_GENERATION_IN_PROGRESS ->
                "Hệ thống đang tạo câu trả lời cho hội thoại này. Vui lòng chờ hoàn tất."
            ApiErrorCode.CONVERSATION_SCOPE_CHANGED ->
                "Danh sách tài liệu của hội thoại vừa thay đổi. Vui lòng thử lại."
            ApiErrorCode.MESSAGE_REGENERATE_CONFLICT ->
                "Chỉ có thể tạo lại câu trả lời cho tin nhắn AI gần nhất."
            ApiErrorCode.RAG_PROCESSING_ERROR ->
                "Không thể xử lý câu hỏi lúc này. Vui lòng thử lại."
            ApiErrorCode.EMBEDDING_SERVICE_ERROR,
            ApiErrorCode.LLM_SERVICE_ERROR ->
                "Dịch vụ AI tạm thời gián đoạn. Vui lòng thử lại sau ít giây."
            ApiErrorCode.VECTOR_DB_ERROR ->
                "Hệ thống tìm kiếm ngữ nghĩa tạm thời gián đoạn. Thao tác chưa được hoàn tất, vui lòng thử lại."

            // Active Learning: Quiz
            ApiErrorCode.QUIZ_NOT_FOUND ->
                "Không tìm thấy bộ câu hỏi hoặc bộ đề đã bị xóa."
            ApiErrorCode.QUIZ_ATTEMPT_NOT_FOUND ->
                "Không tìm thấy lượt làm bài."
            ApiErrorCode.QUIZ_ATTEMPT_ALREADY_COMPLETED ->
                "Lượt làm bài này đã được nộp trước đó."
            ApiErrorCode.QUIZ_SOURCE_EMPTY ->
                "Không có đủ nội dung trong tài liệu hoặc khoảng trang đã chọn để tạo Quiz."
            ApiErrorCode.QUIZ_GENERATION_FAILED ->
                "AI chưa tạo được bộ câu hỏi hợp lệ. Vui lòng thử lại."

            // Active Learning: Flashcards
            ApiErrorCode.FLASHCARD_DECK_NOT_FOUND ->
                "Không tìm thấy bộ thẻ hoặc bộ thẻ đã bị xóa."
            ApiErrorCode.FLASHCARD_NOT_FOUND ->
                "Không tìm thấy thẻ ghi nhớ."
            ApiErrorCode.FLASHCARD_SOURCE_EMPTY ->
                "Không có đủ nội dung để tạo thẻ ghi nhớ."
            ApiErrorCode.FLASHCARD_GENERATION_FAILED ->
                "AI chưa tạo được bộ thẻ ghi nhớ hợp lệ. Vui lòng thử lại."

            // Deep Reading: Bookmarks & Study Notes
            ApiErrorCode.BOOKMARK_NOT_FOUND ->
                "Không tìm thấy trang đánh dấu."
            ApiErrorCode.NOTE_NOT_FOUND ->
                "Không tìm thấy ghi chú hoặc ghi chú đã bị xóa."

            ApiErrorCode.UNKNOWN ->
                error.rawMessage?.takeIf { it.isNotBlank() }
                    ?: "Yêu cầu thất bại (HTTP ${error.httpStatus}). Vui lòng thử lại."
        }

        val isRetryable = error.httpStatus >= 500 || error.errorCode in setOf(
            ApiErrorCode.DOCUMENT_PROCESSING_UNAVAILABLE,
            ApiErrorCode.DOCUMENT_SUMMARY_STALE,
            ApiErrorCode.CONVERSATION_SCOPE_CHANGED,
            ApiErrorCode.EMBEDDING_SERVICE_ERROR,
            ApiErrorCode.LLM_SERVICE_ERROR,
            ApiErrorCode.VECTOR_DB_ERROR,
            ApiErrorCode.RAG_PROCESSING_ERROR
        )

        val requiresSessionReset = error.errorCode in setOf(
            ApiErrorCode.TOKEN_EXPIRED,
            ApiErrorCode.TOKEN_INVALID,
            ApiErrorCode.UNAUTHORIZED
        ) && error.httpStatus == 401

        return UiError(
            message = message,
            fieldErrors = localizedFieldErrors,
            errorCode = error.errorCode,
            isRetryable = isRetryable,
            requiresSessionReset = requiresSessionReset
        )
    }
}
