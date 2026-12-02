package com.studymind.backend.user.service

import com.studymind.backend.common.exception.BusinessException
import com.studymind.backend.common.exception.ErrorCode
import com.studymind.backend.common.exception.ResourceNotFoundException
import com.studymind.backend.user.dto.UpdateProfileRequest
import com.studymind.backend.user.dto.UserResponse
import com.studymind.backend.user.mapper.UserMapper
import com.studymind.backend.user.repository.UserRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

@Service
class UserService(
    private val userRepository: UserRepository,
    private val userMapper: UserMapper
) {
    @Transactional(readOnly = true)
    fun getProfile(userId: UUID): UserResponse {
        val user = userRepository.findById(userId)
            .orElseThrow { ResourceNotFoundException(ErrorCode.USER_NOT_FOUND) }
        return userMapper.toResponse(user)
    }

    @Transactional
    fun updateProfile(userId: UUID, request: UpdateProfileRequest): UserResponse {
        val user = userRepository.findById(userId)
            .orElseThrow { ResourceNotFoundException(ErrorCode.USER_NOT_FOUND) }

        if (request.fullName != null) {
            val trimmed = request.fullName.trim()
            if (trimmed.length !in 2..150) {
                throw BusinessException(
                    errorCode = ErrorCode.VALIDATION_ERROR,
                    fieldErrors = mapOf("fullName" to "Full name must be between 2 and 150 characters")
                )
            }
            user.fullName = trimmed
        }

        val saved = userRepository.saveAndFlush(user)
        return userMapper.toResponse(saved)
    }
}
