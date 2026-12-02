package com.studymind.backend.auth.controller

import com.studymind.backend.auth.dto.AuthResponse
import com.studymind.backend.auth.dto.LoginRequest
import com.studymind.backend.auth.dto.RefreshTokenRequest
import com.studymind.backend.auth.dto.RegisterRequest
import com.studymind.backend.auth.service.AuthService
import com.studymind.backend.common.response.ApiResponse
import com.studymind.backend.security.model.SecurityUser
import com.studymind.backend.user.dto.ChangePasswordRequest
import com.studymind.backend.user.dto.UserResponse
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.security.SecurityRequirements
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/v1/auth")
@Tag(name = "Authentication", description = "Authentication and session management endpoints")
class AuthController(
    private val authService: AuthService
) {
    @PostMapping("/register")
    @Operation(summary = "Register a new user account")
    @SecurityRequirements
    fun register(
        @Valid @RequestBody request: RegisterRequest
    ): ResponseEntity<ApiResponse<UserResponse>> {
        val user = authService.register(request)
        return ResponseEntity
            .status(HttpStatus.CREATED)
            .body(ApiResponse.success(data = user, message = "User registered successfully"))
    }

    @PostMapping("/login")
    @Operation(summary = "Authenticate with email and password")
    @SecurityRequirements
    fun login(
        @Valid @RequestBody request: LoginRequest
    ): ResponseEntity<ApiResponse<AuthResponse>> {
        val tokens = authService.login(request)
        return ResponseEntity.ok(ApiResponse.success(data = tokens, message = "Login successful"))
    }

    @PostMapping("/refresh")
    @Operation(summary = "Rotate refresh token and issue a new access token")
    @SecurityRequirements
    fun refresh(
        @Valid @RequestBody request: RefreshTokenRequest
    ): ResponseEntity<ApiResponse<AuthResponse>> {
        val tokens = authService.refresh(request)
        return ResponseEntity.ok(ApiResponse.success(data = tokens, message = "Token refreshed successfully"))
    }

    @PostMapping("/logout")
    @Operation(summary = "Revoke the current session refresh token")
    @SecurityRequirements
    fun logout(
        @Valid @RequestBody request: RefreshTokenRequest
    ): ResponseEntity<Void> {
        authService.logout(request)
        return ResponseEntity.noContent().build()
    }

    @PostMapping("/change-password")
    @Operation(summary = "Change password and revoke all active refresh tokens")
    fun changePassword(
        @AuthenticationPrincipal principal: SecurityUser,
        @Valid @RequestBody request: ChangePasswordRequest
    ): ResponseEntity<Void> {
        authService.changePassword(principal.id, request)
        return ResponseEntity.noContent().build()
    }
}
