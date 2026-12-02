package com.example.studymind_frontend.core.network

import kotlinx.serialization.Serializable

/**
 * Standard Backend success envelope (com.studymind.backend.common.response.ApiResponse).
 */
@Serializable
data class ApiResponseDto<T>(
    val success: Boolean = true,
    val message: String = "",
    val data: T? = null,
    val timestamp: String? = null
)

/**
 * Standard Backend paginated payload (com.studymind.backend.common.response.PageResponse).
 */
@Serializable
data class PageResponseDto<T>(
    val content: List<T> = emptyList(),
    val page: Int = 0,
    val size: Int = 20,
    val totalElements: Long = 0,
    val totalPages: Int = 0,
    val first: Boolean = true,
    val last: Boolean = true
)

/**
 * Standard Backend error payload (com.studymind.backend.common.response.ErrorResponse).
 */
@Serializable
data class ErrorResponseDto(
    val success: Boolean = false,
    val code: String? = null,
    val message: String? = null,
    val status: Int? = null,
    val path: String? = null,
    val timestamp: String? = null,
    val fieldErrors: Map<String, String>? = null
)
