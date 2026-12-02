package com.studymind.backend.common.exception

open class BusinessException(
    val errorCode: ErrorCode,
    override val message: String = errorCode.message,
    val fieldErrors: Map<String, String>? = null,
    cause: Throwable? = null
) : RuntimeException(message, cause)
