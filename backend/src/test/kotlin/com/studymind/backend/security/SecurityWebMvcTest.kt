package com.studymind.backend.security

import com.studymind.backend.common.exception.GlobalExceptionHandler
import com.studymind.backend.security.config.SecurityConfig
import com.studymind.backend.security.handler.AccessDeniedHandlerImpl
import com.studymind.backend.security.handler.AuthenticationEntryPointImpl
import com.studymind.backend.security.jwt.JwtAuthenticationConverter
import com.studymind.backend.security.jwt.JwtService
import com.studymind.backend.security.model.SecurityUser
import com.studymind.backend.security.service.CustomUserDetailsService
import com.studymind.backend.user.entity.User
import com.studymind.backend.user.enums.UserRole
import com.studymind.backend.user.repository.UserRepository
import org.junit.jupiter.api.Test
import org.mockito.Mockito.`when`
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest
import org.springframework.context.annotation.Import
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.test.context.TestPropertySource
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RestController
import java.util.Optional
import java.util.UUID

@WebMvcTest(controllers = [SecurityTestProbeController::class])
@Import(
    SecurityConfig::class,
    JwtService::class,
    JwtAuthenticationConverter::class,
    CustomUserDetailsService::class,
    AuthenticationEntryPointImpl::class,
    AccessDeniedHandlerImpl::class,
    GlobalExceptionHandler::class,
    SecurityTestProbeController::class
)
@TestPropertySource(
    properties = [
        "app.security.jwt.secret=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWYwMTIzNDU2Nzg5YWJjZGVm",
        "app.security.jwt.issuer=studymind",
        "app.security.jwt.audience=studymind-api",
        "app.security.jwt.access-token-expiration=15m",
        "app.security.jwt.refresh-token-expiration=7d",
        "app.security.cors.allowed-origins=http://localhost:3000",
        "springdoc.swagger-ui.enabled=false"
    ]
)
class SecurityWebMvcTest {

    @Autowired
    private lateinit var mockMvc: MockMvc

    @Autowired
    private lateinit var jwtService: JwtService

    @MockitoBean
    private lateinit var userRepository: UserRepository

    @Test
    fun `unauthenticated request to protected API should return HTTP 401 JSON ErrorResponse`() {
        mockMvc.perform(get("/api/test-security/me"))
            .andExpect(status().isUnauthorized)
            .andExpect(jsonPath("$.success").value(false))
            .andExpect(jsonPath("$.status").value(401))
            .andExpect(jsonPath("$.code").value("AUTH_401"))
            .andExpect(jsonPath("$.path").value("/api/test-security/me"))
    }

    @Test
    fun `invalid bearer token should return HTTP 401 JSON ErrorResponse`() {
        mockMvc.perform(
            get("/api/test-security/me")
                .header("Authorization", "Bearer invalid.jwt.token")
        )
            .andExpect(status().isUnauthorized)
            .andExpect(jsonPath("$.success").value(false))
            .andExpect(jsonPath("$.status").value(401))
            .andExpect(jsonPath("$.path").value("/api/test-security/me"))
    }

    @Test
    fun `inactive account with valid JWT should return HTTP 401`() {
        val userId = UUID.randomUUID()
        val inactiveUser = User(
            id = userId,
            email = "inactive@studymind.dev",
            passwordHash = "hash",
            fullName = "Inactive User",
            role = UserRole.USER,
            isActive = false
        )
        `when`(userRepository.findById(userId)).thenReturn(Optional.of(inactiveUser))
        val token = jwtService.generateAccessToken(userId, UserRole.USER)

        mockMvc.perform(
            get("/api/test-security/me")
                .header("Authorization", "Bearer $token")
        )
            .andExpect(status().isUnauthorized)
            .andExpect(jsonPath("$.success").value(false))
            .andExpect(jsonPath("$.code").value("AUTH_401_ACCOUNT_INACTIVE"))
    }

    @Test
    fun `active USER should access protected endpoint and receive HTTP 403 on admin endpoint even with stale ADMIN claim`() {
        val userId = UUID.randomUUID()
        val activeUser = User(
            id = userId,
            email = "user@studymind.dev",
            passwordHash = "hash",
            fullName = "Normal User",
            role = UserRole.USER,
            isActive = true
        )
        `when`(userRepository.findById(userId)).thenReturn(Optional.of(activeUser))

        // Issue token claiming ADMIN to prove DB role (USER) takes precedence
        val tokenWithStaleAdminClaim = jwtService.generateAccessToken(userId, UserRole.ADMIN)

        mockMvc.perform(
            get("/api/test-security/me")
                .header("Authorization", "Bearer $tokenWithStaleAdminClaim")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.email").value("user@studymind.dev"))
            .andExpect(jsonPath("$.role").value("USER"))

        mockMvc.perform(
            get("/api/admin/test-security")
                .header("Authorization", "Bearer $tokenWithStaleAdminClaim")
        )
            .andExpect(status().isForbidden)
            .andExpect(jsonPath("$.success").value(false))
            .andExpect(jsonPath("$.status").value(403))
            .andExpect(jsonPath("$.code").value("AUTH_403"))
            .andExpect(jsonPath("$.path").value("/api/admin/test-security"))
    }

    @Test
    fun `active ADMIN should access admin endpoint`() {
        val adminId = UUID.randomUUID()
        val adminUser = User(
            id = adminId,
            email = "admin@studymind.dev",
            passwordHash = "hash",
            fullName = "Admin User",
            role = UserRole.ADMIN,
            isActive = true
        )
        `when`(userRepository.findById(adminId)).thenReturn(Optional.of(adminUser))
        val token = jwtService.generateAccessToken(adminId, UserRole.ADMIN)

        mockMvc.perform(
            get("/api/admin/test-security")
                .header("Authorization", "Bearer $token")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.status").value("admin-ok"))
    }
}

@RestController
internal class SecurityTestProbeController {

    @GetMapping("/api/test-security/me")
    fun me(@AuthenticationPrincipal user: SecurityUser): Map<String, String> = mapOf(
        "email" to user.email,
        "role" to user.role.name
    )

    @GetMapping("/api/admin/test-security")
    fun adminOnly(): Map<String, String> = mapOf("status" to "admin-ok")
}
