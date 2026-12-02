package com.studymind.backend.user.mapper

import com.studymind.backend.user.dto.UserResponse
import com.studymind.backend.user.entity.User
import org.springframework.stereotype.Component
import java.time.Instant

@Component
class UserMapper {
    fun toResponse(user: User): UserResponse = UserResponse(
        id = requireNotNull(user.id) { "User id must not be null" },
        fullName = user.fullName,
        email = user.email,
        role = user.role,
        isActive = user.isActive,
        createdAt = user.createdAt ?: Instant.EPOCH,
        updatedAt = user.updatedAt ?: Instant.EPOCH
    )
}
