package com.example.studymind_frontend.core.common

/**
 * Typed domain error hierarchy produced by the network & repository layers.
 */
sealed interface AppError {
    val rawMessage: String?

    data class Api(
        val httpStatus: Int,
        val errorCode: ApiErrorCode,
        val rawCode: String?,
        override val rawMessage: String?,
        val fieldErrors: Map<String, String> = emptyMap(),
        val path: String? = null
    ) : AppError

    data class Network(
        override val rawMessage: String? = null,
        val cause: Throwable? = null
    ) : AppError

    /**
     * Signals a client-side timeout (e.g. SocketTimeoutException).
     * When [isIndeterminateState] is true (such as AI message/summary generation),
     * callers must reconcile state from the server instead of blindly retrying.
     */
    data class Timeout(
        override val rawMessage: String? = null,
        val isIndeterminateState: Boolean = false,
        val cause: Throwable? = null
    ) : AppError

    data class Unknown(
        override val rawMessage: String? = null,
        val cause: Throwable? = null
    ) : AppError
}

sealed interface AppResult<out T> {
    data class Success<out T>(val data: T) : AppResult<T>
    data class Error(val error: AppError) : AppResult<Nothing>
}

inline fun <T, R> AppResult<T>.map(transform: (T) -> R): AppResult<R> = when (this) {
    is AppResult.Success -> AppResult.Success(transform(data))
    is AppResult.Error -> this
}

inline fun <T> AppResult<T>.onSuccess(action: (T) -> Unit): AppResult<T> {
    if (this is AppResult.Success) action(data)
    return this
}

inline fun <T> AppResult<T>.onError(action: (AppError) -> Unit): AppResult<T> {
    if (this is AppResult.Error) action(error)
    return this
}

fun <T> AppResult<T>.getOrNull(): T? = (this as? AppResult.Success)?.data
