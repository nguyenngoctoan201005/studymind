package com.studymind.backend.common.response

import org.springframework.data.domain.Page

data class PageResponse<T>(
    val content: List<T>,
    val page: Int,
    val size: Int,
    val totalElements: Long,
    val totalPages: Int,
    val first: Boolean,
    val last: Boolean
) {
    companion object {
        fun <T : Any> from(springPage: Page<T>): PageResponse<T> = PageResponse(
            content = springPage.content,
            page = springPage.number,
            size = springPage.size,
            totalElements = springPage.totalElements,
            totalPages = springPage.totalPages,
            first = springPage.isFirst,
            last = springPage.isLast
        )
    }
}
