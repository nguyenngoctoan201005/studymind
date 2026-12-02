package com.example.studymind_frontend.core.network

import okhttp3.HttpUrl

/**
 * Identifies public backend endpoints that must not carry Bearer JWTs
 * and must never trigger token refresh authentication loops.
 */
object PublicEndpoints {
    private val publicPaths = setOf(
        "/api/v1/auth/login",
        "/api/v1/auth/register",
        "/api/v1/auth/refresh",
        "/api/v1/auth/logout",
        "/actuator/health"
    )

    fun isPublic(url: HttpUrl): Boolean {
        val normalizedPath = url.encodedPath.trimEnd('/')
        return normalizedPath in publicPaths
    }
}
