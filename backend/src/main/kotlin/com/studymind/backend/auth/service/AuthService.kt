package com.studymind.backend.auth.service

import com.studymind.backend.auth.dto.AuthResponse
import com.studymind.backend.auth.dto.LoginRequest
import com.studymind.backend.auth.dto.RefreshTokenRequest
import com.studymind.backend.auth.dto.RegisterRequest
import com.studymind.backend.common.exception.BusinessException
import com.studymind.backend.common.exception.ErrorCode
import com.studymind.backend.common.exception.ResourceNotFoundException
import com.studymind.backend.security.jwt.JwtService
import com.studymind.backend.security.model.SecurityUser
import com.studymind.backend.user.dto.ChangePasswordRequest
import com.studymind.backend.user.dto.UserResponse
import com.studymind.backend.user.entity.User
import com.studymind.backend.user.enums.UserRole
import com.studymind.backend.user.mapper.UserMapper
import com.studymind.backend.user.repository.UserRepository
import org.slf4j.LoggerFactory
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.security.authentication.AuthenticationManager
import org.springframework.security.authentication.DisabledException
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken
import org.springframework.security.core.AuthenticationException
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.Locale
import java.util.UUID

@Service
class AuthService(
    private val userRepository: UserRepository,
    private val userMapper: UserMapper,
    private val passwordEncoder: PasswordEncoder,
    private val authenticationManager: AuthenticationManager,
    private val jwtService: JwtService,
    private val refreshTokenService: RefreshTokenService
) {
    private val log = LoggerFactory.getLogger(AuthService::class.java)

    @Transactional
    fun register(request: RegisterRequest): UserResponse {
        val normalizedEmail = normalizeEmail(request.email)
        val trimmedFullName = request.fullName.trim()
        if (trimmedFullName.length !in 2..150) {
            throw BusinessException(
                errorCode = ErrorCode.VALIDATION_ERROR,
                fieldErrors = mapOf("fullName" to "Full name must be between 2 and 150 characters")
            )
        }

        if (userRepository.existsByEmail(normalizedEmail)) {
            throw BusinessException(ErrorCode.USER_ALREADY_EXISTS, "Email is already registered")
        }

        val encodedPassword = requireNotNull(passwordEncoder.encode(request.password)) {
            "Password encoder returned null"
        }

        val newUser = User(
            email = normalizedEmail,
            passwordHash = encodedPassword,
            fullName = trimmedFullName,
            role = UserRole.USER,
            isActive = true
        )

        val savedUser = try {
            userRepository.saveAndFlush(newUser)
        } catch (ex: DataIntegrityViolationException) {
            log.warn("Concurrent duplicate registration attempt detected for email")
            throw BusinessException(ErrorCode.USER_ALREADY_EXISTS, "Email is already registered", cause = ex)
        }

        log.info("Registered new user id={}", savedUser.id)
        return userMapper.toResponse(savedUser)
    }

    @Transactional
    fun login(request: LoginRequest): AuthResponse {
        val normalizedEmail = normalizeEmail(request.email)

        val authentication = try {
            authenticationManager.authenticate(
                UsernamePasswordAuthenticationToken(normalizedEmail, request.password)
            )
        } catch (ex: DisabledException) {
            throw BusinessException(ErrorCode.ACCOUNT_INACTIVE, cause = ex)
        } catch (ex: AuthenticationException) {
            throw BusinessException(ErrorCode.INVALID_CREDENTIALS, cause = ex)
        }

        val securityUser = authentication.principal as? SecurityUser
            ?: throw BusinessException(ErrorCode.INVALID_CREDENTIALS)

        if (!securityUser.isEnabled) {
            throw BusinessException(ErrorCode.ACCOUNT_INACTIVE)
        }

        val userRef = userRepository.getReferenceById(securityUser.id)
        val accessToken = jwtService.generateAccessToken(securityUser)
        val refreshToken = refreshTokenService.issueRefreshToken(userRef)

        log.info("Issued authentication tokens for user id={}", securityUser.id)
        return AuthResponse(
            accessToken = accessToken,
            refreshToken = refreshToken,
            tokenType = BEARER_TOKEN_TYPE,
            expiresIn = jwtService.accessTokenExpiration().seconds
        )
    }

    @Transactional
    fun refresh(request: RefreshTokenRequest): AuthResponse {
        val rotated = refreshTokenService.rotateRefreshToken(request.refreshToken)
        val securityUser = SecurityUser.from(rotated.user)
        val newAccessToken = jwtService.generateAccessToken(securityUser)

        log.info("Rotated tokens for user id={}", securityUser.id)
        return AuthResponse(
            accessToken = newAccessToken,
            refreshToken = rotated.rawRefreshToken,
            tokenType = BEARER_TOKEN_TYPE,
            expiresIn = jwtService.accessTokenExpiration().seconds
        )
    }

    @Transactional
    fun logout(request: RefreshTokenRequest) {
        refreshTokenService.revokeSingleToken(request.refreshToken)
    }

    @Transactional
    fun changePassword(userId: UUID, request: ChangePasswordRequest) {
        val user = userRepository.findById(userId)
            .orElseThrow { ResourceNotFoundException(ErrorCode.USER_NOT_FOUND) }

        if (!passwordEncoder.matches(request.currentPassword, user.passwordHash)) {
            throw BusinessException(ErrorCode.INVALID_CURRENT_PASSWORD)
        }

        if (passwordEncoder.matches(request.newPassword, user.passwordHash)) {
            throw BusinessException(ErrorCode.PASSWORD_REUSE_NOT_ALLOWED)
        }

        user.passwordHash = requireNotNull(passwordEncoder.encode(request.newPassword)) {
            "Password encoder returned null"
        }
        userRepository.saveAndFlush(user)
        refreshTokenService.revokeAllUserTokens(userId)

        log.info("Changed password and revoked all refresh tokens for user id={}", userId)
    }

    private fun normalizeEmail(email: String): String = email.trim().lowercase(Locale.ROOT)

    companion object {
        const val BEARER_TOKEN_TYPE = "Bearer"
    }
}
