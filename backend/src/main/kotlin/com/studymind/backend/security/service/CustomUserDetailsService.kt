package com.studymind.backend.security.service

import com.studymind.backend.security.model.SecurityUser
import com.studymind.backend.user.repository.UserRepository
import org.springframework.security.core.userdetails.UserDetails
import org.springframework.security.core.userdetails.UserDetailsService
import org.springframework.security.core.userdetails.UsernameNotFoundException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.Locale
import java.util.UUID

@Service
class CustomUserDetailsService(
    private val userRepository: UserRepository
) : UserDetailsService {
    @Transactional(readOnly = true)
    override fun loadUserByUsername(username: String): UserDetails {
        val normalizedEmail = username.trim().lowercase(Locale.ROOT)
        val user = userRepository.findByEmail(normalizedEmail)
            ?: throw UsernameNotFoundException("User not found")
        return SecurityUser.from(user)
    }

    @Transactional(readOnly = true)
    fun findUserById(userId: UUID): SecurityUser? =
        userRepository.findById(userId)
            .map { SecurityUser.from(it) }
            .orElse(null)
}
