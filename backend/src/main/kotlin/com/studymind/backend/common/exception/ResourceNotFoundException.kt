package com.studymind.backend.common.exception

class ResourceNotFoundException(
    errorCode: ErrorCode = ErrorCode.RESOURCE_NOT_FOUND,
    message: String = errorCode.message
) : BusinessException(errorCode = errorCode, message = message) {
    constructor(resourceName: String, identifier: Any) : this(
        errorCode = ErrorCode.RESOURCE_NOT_FOUND,
        message = "$resourceName not found with identifier: $identifier"
    )
}
