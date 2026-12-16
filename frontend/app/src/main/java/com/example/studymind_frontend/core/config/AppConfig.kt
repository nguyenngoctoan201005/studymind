package com.example.studymind_frontend.core.config

import com.example.studymind_frontend.BuildConfig

/**
 * Centralized frontend runtime constants aligned with StudyMind Backend constraints.
 */
object AppConfig {
    val apiBaseUrl: String = BuildConfig.API_BASE_URL
    val enableNetworkLogging: Boolean = BuildConfig.ENABLE_NETWORK_LOGGING

    // Network timeouts (seconds)
    const val CONNECT_TIMEOUT_SECONDS = 30L
    const val DEFAULT_READ_TIMEOUT_SECONDS = 30L
    const val DEFAULT_WRITE_TIMEOUT_SECONDS = 30L

    // AI endpoints (RAG messages, SSE streaming, regenerate, Map-Reduce summary up to 20 LLM calls)
    const val AI_READ_TIMEOUT_SECONDS = 240L
    const val AI_WRITE_TIMEOUT_SECONDS = 30L
    const val AI_CALL_TIMEOUT_SECONDS = 300L

    // Document upload / download constraints matching Backend application.yml
    const val MAX_PDF_UPLOAD_BYTES = 20L * 1024L * 1024L // 20 MB
    const val MAX_PDF_CACHE_BYTES = 100L * 1024L * 1024L // 100 MB local cache cap
    const val MAX_DOCUMENTS_PER_CONVERSATION = 10
    const val MAX_QUESTION_CHARACTERS = 2000

    // Pagination defaults matching Backend PageResponse contract
    const val DEFAULT_PAGE_SIZE = 20
    const val MAX_PAGE_SIZE = 100

    // Polling & Search UI constants
    const val DOCUMENT_STATUS_POLL_INTERVAL_MS = 2_500L
    const val SEARCH_DEBOUNCE_MS = 350L
}
