package com.studymind.backend.common.exception

import com.studymind.backend.common.response.ErrorResponse
import jakarta.servlet.http.HttpServletRequest
import jakarta.validation.ConstraintViolationException
import org.slf4j.LoggerFactory
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.http.converter.HttpMessageNotReadableException
import org.springframework.security.access.AccessDeniedException
import org.springframework.security.core.AuthenticationException
import org.springframework.web.HttpRequestMethodNotSupportedException
import org.springframework.web.bind.MethodArgumentNotValidException
import org.springframework.web.bind.MissingServletRequestParameterException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException
import org.springframework.web.multipart.MaxUploadSizeExceededException
import org.springframework.web.multipart.MultipartException
import org.springframework.web.multipart.support.MissingServletRequestPartException
import org.springframework.web.servlet.resource.NoResourceFoundException

@RestControllerAdvice
class GlobalExceptionHandler {
    private val log = LoggerFactory.getLogger(GlobalExceptionHandler::class.java)

    @ExceptionHandler(ResourceNotFoundException::class)
    fun handleResourceNotFound(
        ex: ResourceNotFoundException,
        request: HttpServletRequest
    ): ResponseEntity<ErrorResponse> {
        log.warn("Resource not found [{}] on {}: {}", ex.errorCode.code, request.requestURI, ex.message)
        return buildResponse(ex.errorCode, request, ex.message)
    }

    @ExceptionHandler(BusinessException::class)
    fun handleBusinessException(
        ex: BusinessException,
        request: HttpServletRequest
    ): ResponseEntity<ErrorResponse> {
        log.warn("Business exception [{}] on {}: {}", ex.errorCode.code, request.requestURI, ex.message)
        return buildResponse(ex.errorCode, request, ex.message, ex.fieldErrors)
    }

    @ExceptionHandler(MethodArgumentNotValidException::class)
    fun handleValidationException(
        ex: MethodArgumentNotValidException,
        request: HttpServletRequest
    ): ResponseEntity<ErrorResponse> {
        val fieldErrors = linkedMapOf<String, String>()
        for (error in ex.bindingResult.fieldErrors) {
            fieldErrors.putIfAbsent(error.field, error.defaultMessage ?: "Invalid value")
        }
        log.warn("Validation failed on {}: {}", request.requestURI, fieldErrors.keys)
        return buildResponse(ErrorCode.VALIDATION_ERROR, request, fieldErrors = fieldErrors)
    }

    @ExceptionHandler(ConstraintViolationException::class)
    fun handleConstraintViolationException(
        ex: ConstraintViolationException,
        request: HttpServletRequest
    ): ResponseEntity<ErrorResponse> {
        val fieldErrors = linkedMapOf<String, String>()
        for (violation in ex.constraintViolations) {
            fieldErrors.putIfAbsent(violation.propertyPath.toString(), violation.message)
        }
        log.warn("Constraint violation on {}: {}", request.requestURI, fieldErrors.keys)
        return buildResponse(ErrorCode.VALIDATION_ERROR, request, fieldErrors = fieldErrors)
    }

    @ExceptionHandler(HttpMessageNotReadableException::class)
    fun handleHttpMessageNotReadable(
        ex: HttpMessageNotReadableException,
        request: HttpServletRequest
    ): ResponseEntity<ErrorResponse> {
        log.warn("Unreadable request body on {}", request.requestURI)
        return buildResponse(ErrorCode.INVALID_REQUEST, request, "Invalid or malformed request body")
    }

    @ExceptionHandler(MissingServletRequestParameterException::class)
    fun handleMissingParameter(
        ex: MissingServletRequestParameterException,
        request: HttpServletRequest
    ): ResponseEntity<ErrorResponse> {
        val message = "Missing required parameter: ${ex.parameterName}"
        log.warn("{} on {}", message, request.requestURI)
        return buildResponse(ErrorCode.MISSING_PARAMETER, request, message)
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException::class)
    fun handleTypeMismatch(
        ex: MethodArgumentTypeMismatchException,
        request: HttpServletRequest
    ): ResponseEntity<ErrorResponse> {
        val message = "Invalid data type for parameter '${ex.name}'"
        log.warn("{} on {}", message, request.requestURI)
        return buildResponse(ErrorCode.INVALID_REQUEST, request, message)
    }

    @ExceptionHandler(DataIntegrityViolationException::class)
    fun handleDataIntegrityViolation(
        ex: DataIntegrityViolationException,
        request: HttpServletRequest
    ): ResponseEntity<ErrorResponse> {
        log.warn("Data integrity violation on {}: {}", request.requestURI, ex.mostSpecificCause.message)
        return buildResponse(ErrorCode.DATA_INTEGRITY_VIOLATION, request)
    }

    @ExceptionHandler(MaxUploadSizeExceededException::class)
    fun handleMaxUploadSizeExceeded(
        ex: MaxUploadSizeExceededException,
        request: HttpServletRequest
    ): ResponseEntity<ErrorResponse> {
        log.warn("Uploaded file exceeded max size on {}", request.requestURI)
        return buildResponse(ErrorCode.FILE_TOO_LARGE, request)
    }

    @ExceptionHandler(MissingServletRequestPartException::class)
    fun handleMissingServletRequestPart(
        ex: MissingServletRequestPartException,
        request: HttpServletRequest
    ): ResponseEntity<ErrorResponse> {
        val message = "Required multipart part '${ex.requestPartName}' is missing"
        log.warn("{} on {}", message, request.requestURI)
        return buildResponse(ErrorCode.MISSING_PARAMETER, request, message)
    }

    @ExceptionHandler(MultipartException::class)
    fun handleMultipartException(
        ex: MultipartException,
        request: HttpServletRequest
    ): ResponseEntity<ErrorResponse> {
        log.warn("Invalid multipart request on {}", request.requestURI)
        return buildResponse(ErrorCode.INVALID_REQUEST, request, "Invalid multipart/form-data request")
    }

    @ExceptionHandler(AuthenticationException::class)
    fun handleAuthenticationException(
        ex: AuthenticationException,
        request: HttpServletRequest
    ): ResponseEntity<ErrorResponse> {
        log.warn("Authentication failed on {}: {}", request.requestURI, ex.message)
        return buildResponse(ErrorCode.UNAUTHORIZED, request)
    }

    @ExceptionHandler(AccessDeniedException::class)
    fun handleAccessDeniedException(
        ex: AccessDeniedException,
        request: HttpServletRequest
    ): ResponseEntity<ErrorResponse> {
        log.warn("Access denied on {}", request.requestURI)
        return buildResponse(ErrorCode.FORBIDDEN, request)
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException::class)
    fun handleMethodNotSupported(
        ex: HttpRequestMethodNotSupportedException,
        request: HttpServletRequest
    ): ResponseEntity<ErrorResponse> {
        log.warn("Method {} not allowed on {}", ex.method, request.requestURI)
        return buildResponse(ErrorCode.METHOD_NOT_ALLOWED, request, "HTTP method '${ex.method}' is not supported")
    }

    @ExceptionHandler(NoResourceFoundException::class)
    fun handleNoResourceFound(
        ex: NoResourceFoundException,
        request: HttpServletRequest
    ): ResponseEntity<ErrorResponse> {
        log.warn("No resource found for {}", request.requestURI)
        return buildResponse(ErrorCode.RESOURCE_NOT_FOUND, request, "Endpoint not found")
    }

    @ExceptionHandler(Exception::class)
    fun handleUnexpectedException(
        ex: Exception,
        request: HttpServletRequest
    ): ResponseEntity<ErrorResponse> {
        log.error("Unexpected error on {}", request.requestURI, ex)
        return buildResponse(ErrorCode.INTERNAL_SERVER_ERROR, request)
    }

    private fun buildResponse(
        errorCode: ErrorCode,
        request: HttpServletRequest,
        message: String = errorCode.message,
        fieldErrors: Map<String, String>? = null
    ): ResponseEntity<ErrorResponse> = ResponseEntity
        .status(errorCode.httpStatus)
        // Preset the JSON content type so Spring skips Accept-based negotiation. Without this, requests that
        // only accept text/event-stream (SSE) or application/pdf (preview/download) end up as HTTP 406
        // instead of receiving the structured ErrorResponse.
        .contentType(MediaType.APPLICATION_JSON)
        .body(ErrorResponse.of(errorCode, request.requestURI, message, fieldErrors))
}
