package com.example.studymind_frontend.core.common

import com.example.studymind_frontend.core.network.ApiResponseDto
import com.example.studymind_frontend.core.network.ErrorResponseDto
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import retrofit2.Response
import java.io.IOException
import java.net.SocketTimeoutException

/**
 * Executes a Retrofit API call returning [ApiResponseDto] and maps HTTP/network/timeout
 * failures into typed [AppResult].
 */
suspend fun <T> safeApiCall(
    json: Json,
    indeterminateOnTimeout: Boolean = false,
    call: suspend () -> Response<ApiResponseDto<T>>
): AppResult<T> {
    return try {
        val response = call()
        if (response.isSuccessful) {
            val body = response.body()
            val data = body?.data
            if (body != null && body.success && data != null) {
                AppResult.Success(data)
            } else {
                AppResult.Error(
                    AppError.Api(
                        httpStatus = response.code(),
                        errorCode = ApiErrorCode.INTERNAL_SERVER_ERROR,
                        rawCode = null,
                        rawMessage = body?.message ?: "Empty response payload"
                    )
                )
            }
        } else {
            AppResult.Error(parseErrorResponse(response, json))
        }
    } catch (ce: CancellationException) {
        throw ce
    } catch (ste: SocketTimeoutException) {
        AppResult.Error(
            AppError.Timeout(
                rawMessage = ste.message,
                isIndeterminateState = indeterminateOnTimeout,
                cause = ste
            )
        )
    } catch (ioe: IOException) {
        AppResult.Error(AppError.Network(rawMessage = ioe.message, cause = ioe))
    } catch (t: Throwable) {
        AppResult.Error(AppError.Unknown(rawMessage = t.message, cause = t))
    }
}

/**
 * Executes a Retrofit API call expecting an empty success body (e.g., 204 No Content).
 */
suspend fun safeEmptyApiCall(
    json: Json,
    indeterminateOnTimeout: Boolean = false,
    call: suspend () -> Response<Unit>
): AppResult<Unit> {
    return try {
        val response = call()
        if (response.isSuccessful) {
            AppResult.Success(Unit)
        } else {
            AppResult.Error(parseErrorResponse(response, json))
        }
    } catch (ce: CancellationException) {
        throw ce
    } catch (ste: SocketTimeoutException) {
        AppResult.Error(
            AppError.Timeout(
                rawMessage = ste.message,
                isIndeterminateState = indeterminateOnTimeout,
                cause = ste
            )
        )
    } catch (ioe: IOException) {
        AppResult.Error(AppError.Network(rawMessage = ioe.message, cause = ioe))
    } catch (t: Throwable) {
        AppResult.Error(AppError.Unknown(rawMessage = t.message, cause = t))
    }
}

fun parseErrorResponse(response: Response<*>, json: Json): AppError.Api {
    val rawErrorBody = runCatching { response.errorBody()?.string() }.getOrNull()
    val parsed = rawErrorBody
        ?.takeIf { it.isNotBlank() }
        ?.let { runCatching { json.decodeFromString<ErrorResponseDto>(it) }.getOrNull() }

    return AppError.Api(
        httpStatus = parsed?.status ?: response.code(),
        errorCode = ApiErrorCode.fromCode(parsed?.code),
        rawCode = parsed?.code,
        rawMessage = parsed?.message ?: response.message(),
        fieldErrors = parsed?.fieldErrors.orEmpty(),
        path = parsed?.path
    )
}
