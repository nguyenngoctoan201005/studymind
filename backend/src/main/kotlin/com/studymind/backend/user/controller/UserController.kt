package com.studymind.backend.user.controller

import com.studymind.backend.common.response.ApiResponse
import com.studymind.backend.security.model.SecurityUser
import com.studymind.backend.user.dto.UpdateProfileRequest
import com.studymind.backend.user.dto.UserResponse
import com.studymind.backend.user.service.UserService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springframework.http.ResponseEntity
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/v1/users")
@Tag(name = "Users", description = "Authenticated user profile endpoints")
class UserController(
    private val userService: UserService
) {
    @GetMapping("/me")
    @Operation(summary = "Get current authenticated user profile")
    fun getProfile(
        @AuthenticationPrincipal principal: SecurityUser
    ): ResponseEntity<ApiResponse<UserResponse>> {
        val profile = userService.getProfile(principal.id)
        return ResponseEntity.ok(ApiResponse.success(data = profile, message = "Profile retrieved successfully"))
    }

    @PatchMapping("/me")
    @Operation(summary = "Partially update current authenticated user profile")
    fun updateProfile(
        @AuthenticationPrincipal principal: SecurityUser,
        @Valid @RequestBody request: UpdateProfileRequest
    ): ResponseEntity<ApiResponse<UserResponse>> {
        val updated = userService.updateProfile(principal.id, request)
        return ResponseEntity.ok(ApiResponse.success(data = updated, message = "Profile updated successfully"))
    }
}
