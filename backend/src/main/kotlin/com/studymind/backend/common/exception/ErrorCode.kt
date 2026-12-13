package com.studymind.backend.common.exception

import org.springframework.http.HttpStatus

enum class ErrorCode(
    val code: String,
    val message: String,
    val httpStatus: HttpStatus
) {
    // Common
    INTERNAL_SERVER_ERROR("COMMON_500", "Internal server error", HttpStatus.INTERNAL_SERVER_ERROR),
    INVALID_REQUEST("COMMON_400", "Invalid request", HttpStatus.BAD_REQUEST),
    VALIDATION_ERROR("COMMON_400_VALIDATION", "Validation failed", HttpStatus.BAD_REQUEST),
    MISSING_PARAMETER("COMMON_400_PARAM", "Missing required parameter", HttpStatus.BAD_REQUEST),
    INVALID_PAGINATION("COMMON_400_PAGINATION", "Invalid pagination parameters", HttpStatus.BAD_REQUEST),
    INVALID_SORT_FIELD("COMMON_400_SORT", "Invalid sort parameter", HttpStatus.BAD_REQUEST),
    RESOURCE_NOT_FOUND("COMMON_404", "Resource not found", HttpStatus.NOT_FOUND),
    METHOD_NOT_ALLOWED("COMMON_405", "HTTP method not allowed", HttpStatus.METHOD_NOT_ALLOWED),
    CONFLICT("COMMON_409", "Resource conflict", HttpStatus.CONFLICT),
    DATA_INTEGRITY_VIOLATION("COMMON_409_INTEGRITY", "Data integrity conflict", HttpStatus.CONFLICT),

    // Auth & Security
    UNAUTHORIZED("AUTH_401", "Authentication required", HttpStatus.UNAUTHORIZED),
    FORBIDDEN("AUTH_403", "Access denied", HttpStatus.FORBIDDEN),
    INVALID_CREDENTIALS("AUTH_401_CREDENTIALS", "Invalid email or password", HttpStatus.UNAUTHORIZED),
    ACCOUNT_INACTIVE("AUTH_401_ACCOUNT_INACTIVE", "Account is inactive", HttpStatus.UNAUTHORIZED),
    TOKEN_EXPIRED("AUTH_401_TOKEN_EXPIRED", "Token has expired", HttpStatus.UNAUTHORIZED),
    TOKEN_INVALID("AUTH_401_TOKEN_INVALID", "Invalid token", HttpStatus.UNAUTHORIZED),
    INVALID_CURRENT_PASSWORD("AUTH_400_CURRENT_PASSWORD", "Current password is incorrect", HttpStatus.BAD_REQUEST),
    PASSWORD_REUSE_NOT_ALLOWED("AUTH_400_PASSWORD_SAME", "New password must be different from current password", HttpStatus.BAD_REQUEST),

    // User
    USER_NOT_FOUND("USER_404", "User not found", HttpStatus.NOT_FOUND),
    USER_ALREADY_EXISTS("USER_409", "User already exists", HttpStatus.CONFLICT),

    // Subject
    SUBJECT_NOT_FOUND("SUBJECT_404", "Subject not found", HttpStatus.NOT_FOUND),
    SUBJECT_ALREADY_EXISTS("SUBJECT_409", "Subject already exists", HttpStatus.CONFLICT),

    // Document & Storage
    DOCUMENT_NOT_FOUND("DOC_404", "Document not found", HttpStatus.NOT_FOUND),
    DOCUMENT_SUMMARY_NOT_FOUND("DOC_404_SUMMARY", "Document summary not found", HttpStatus.NOT_FOUND),
    INVALID_DOCUMENT_STATUS("DOC_400_STATUS", "Invalid document status", HttpStatus.BAD_REQUEST),
    INVALID_SUMMARY_TYPE("DOC_400_SUMMARY_TYPE", "Invalid summary type", HttpStatus.BAD_REQUEST),
    DOCUMENT_PROCESSING_CONFLICT("DOC_409_PROCESSING", "Document cannot be deleted while processing", HttpStatus.CONFLICT),
    DOCUMENT_PROCESS_CONFLICT("DOC_409_PROCESS", "Document is not eligible for processing in its current status", HttpStatus.CONFLICT),
    DOCUMENT_RETRY_CONFLICT("DOC_409_RETRY", "Only FAILED documents can be retried", HttpStatus.CONFLICT),
    DOCUMENT_NOT_READY("DOC_409_NOT_READY", "Document is not ready for this operation", HttpStatus.CONFLICT),
    DOCUMENT_SUMMARY_IN_PROGRESS("DOC_409_SUMMARY_GENERATING", "Summary generation is already in progress for this document", HttpStatus.CONFLICT),
    DOCUMENT_SUMMARY_STALE("DOC_409_SUMMARY_STALE", "Document changed while generating summary; please retry", HttpStatus.CONFLICT),
    DOCUMENT_DELETE_CONFLICT("DOC_409_DELETE", "Document has indexed vector data that cannot be safely deleted yet", HttpStatus.CONFLICT),
    DOCUMENT_PROCESSING_UNAVAILABLE("DOC_503_PROCESSING", "Document processing queue is currently unavailable", HttpStatus.SERVICE_UNAVAILABLE),
    DOCUMENT_SUMMARY_EMPTY("DOC_422_SUMMARY_EMPTY", "No indexed chunks found for this document version", HttpStatus.UNPROCESSABLE_CONTENT),
    PDF_EMPTY_CONTENT("DOC_422_EMPTY_CONTENT", "PDF contains no extractable text; scanned or image-only PDFs are not supported", HttpStatus.UNPROCESSABLE_CONTENT),
    PDF_EXTRACTION_ERROR("DOC_422_EXTRACTION", "Failed to extract text from PDF document", HttpStatus.UNPROCESSABLE_CONTENT),
    FILE_NOT_FOUND("STORAGE_404", "Stored file not found", HttpStatus.NOT_FOUND),
    EMPTY_FILE("STORAGE_400_EMPTY_FILE", "Uploaded file must not be empty", HttpStatus.BAD_REQUEST),
    INVALID_PDF_FILE("STORAGE_400_INVALID_PDF", "Uploaded file is not a valid PDF document", HttpStatus.BAD_REQUEST),
    UNSUPPORTED_FILE_TYPE("STORAGE_415_FILE_TYPE", "Only PDF, PPTX, and DOCX files are supported", HttpStatus.UNSUPPORTED_MEDIA_TYPE),
    INVALID_FILE_PATH("STORAGE_400_INVALID_PATH", "Invalid storage path", HttpStatus.BAD_REQUEST),
    FILE_TOO_LARGE("STORAGE_413_FILE_TOO_LARGE", "Uploaded file exceeds the maximum allowed size", HttpStatus.CONTENT_TOO_LARGE),
    STORAGE_ERROR("STORAGE_500", "File storage operation failed", HttpStatus.INTERNAL_SERVER_ERROR),

    // Chat & RAG
    CHAT_SESSION_NOT_FOUND("CHAT_404", "Chat session not found", HttpStatus.NOT_FOUND),
    CHAT_MESSAGE_NOT_FOUND("CHAT_404_MESSAGE", "Chat message not found", HttpStatus.NOT_FOUND),
    CONVERSATION_DOCUMENT_UNAVAILABLE("CHAT_409_DOCUMENT_UNAVAILABLE", "Conversation does not have an active READY document", HttpStatus.CONFLICT),
    CONVERSATION_GENERATION_IN_PROGRESS("CHAT_409_GENERATING", "Another response is currently being generated for this conversation", HttpStatus.CONFLICT),
    CONVERSATION_SCOPE_CHANGED("CHAT_409_SCOPE_CHANGED", "Conversation documents changed while generating response; please retry", HttpStatus.CONFLICT),
    MESSAGE_REGENERATE_CONFLICT("CHAT_409_REGENERATE", "Only the latest ASSISTANT message in a conversation can be regenerated", HttpStatus.CONFLICT),
    RAG_PROCESSING_ERROR("RAG_500", "Failed to process RAG request", HttpStatus.INTERNAL_SERVER_ERROR),
    EMBEDDING_SERVICE_ERROR("AI_503_EMBEDDING", "Embedding service is unavailable", HttpStatus.SERVICE_UNAVAILABLE),
    LLM_SERVICE_ERROR("AI_503_LLM", "AI language model service is unavailable", HttpStatus.SERVICE_UNAVAILABLE),
    VECTOR_DB_ERROR("VECTOR_503", "Vector database is unavailable", HttpStatus.SERVICE_UNAVAILABLE),

    // Active Learning: Quiz
    QUIZ_NOT_FOUND("QUIZ_404", "Quiz not found", HttpStatus.NOT_FOUND),
    QUIZ_ATTEMPT_NOT_FOUND("QUIZ_404_ATTEMPT", "Quiz attempt not found", HttpStatus.NOT_FOUND),
    QUIZ_ATTEMPT_ALREADY_COMPLETED("QUIZ_409_COMPLETED", "Quiz attempt has already been submitted", HttpStatus.CONFLICT),
    QUIZ_SOURCE_EMPTY("QUIZ_422_EMPTY_SOURCE", "No indexed content available in the selected document or page range", HttpStatus.UNPROCESSABLE_CONTENT),
    QUIZ_GENERATION_FAILED("QUIZ_502_GENERATION", "Failed to generate valid quiz questions from AI response", HttpStatus.BAD_GATEWAY),

    // Active Learning: Flashcards
    FLASHCARD_DECK_NOT_FOUND("FLASHCARD_404_DECK", "Flashcard deck not found", HttpStatus.NOT_FOUND),
    FLASHCARD_NOT_FOUND("FLASHCARD_404_CARD", "Flashcard not found", HttpStatus.NOT_FOUND),
    FLASHCARD_SOURCE_EMPTY("FLASHCARD_422_EMPTY_SOURCE", "No indexed content available to generate flashcards", HttpStatus.UNPROCESSABLE_CONTENT),
    FLASHCARD_GENERATION_FAILED("FLASHCARD_502_GENERATION", "Failed to generate valid flashcards from AI response", HttpStatus.BAD_GATEWAY),

    // Deep Reading: Bookmarks & Study Notes
    BOOKMARK_NOT_FOUND("NOTE_404_BOOKMARK", "Bookmark not found", HttpStatus.NOT_FOUND),
    NOTE_NOT_FOUND("NOTE_404", "Study note not found", HttpStatus.NOT_FOUND)
}
