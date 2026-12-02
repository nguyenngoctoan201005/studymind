package com.example.studymind_frontend.core.network

import com.example.studymind_frontend.core.security.TokenStorage
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.Response
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Attaches the stored Bearer access token to authenticated API requests.
 */
@Singleton
class AuthInterceptor @Inject constructor(
    private val tokenStorage: TokenStorage
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val original = chain.request()
        val builder = original.newBuilder()

        if (original.header(HEADER_ACCEPT) == null) {
            builder.header(HEADER_ACCEPT, MEDIA_TYPE_JSON)
        }

        if (!PublicEndpoints.isPublic(original.url) && original.header(HEADER_AUTHORIZATION) == null) {
            val tokens = runBlocking { tokenStorage.getTokens() }
            if (tokens != null && tokens.accessToken.isNotBlank()) {
                builder.header(HEADER_AUTHORIZATION, "${tokens.tokenType} ${tokens.accessToken}")
            }
        }

        return chain.proceed(builder.build())
    }

    companion object {
        const val HEADER_AUTHORIZATION = "Authorization"
        const val HEADER_ACCEPT = "Accept"
        const val MEDIA_TYPE_JSON = "application/json"
    }
}
