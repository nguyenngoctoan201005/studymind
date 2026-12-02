package com.studymind.backend.auth

import com.studymind.backend.auth.repository.RefreshTokenRepository
import com.studymind.backend.persistence.TestDatabaseConnectionGuardConfig
import com.studymind.backend.persistence.TestDatabaseUrlGuard
import com.studymind.backend.security.service.RefreshTokenGenerator
import com.studymind.backend.user.repository.UserRepository
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.context.annotation.Import
import org.springframework.http.MediaType
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.context.ContextConfiguration
import org.springframework.test.context.TestPropertySource
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import tools.jackson.databind.ObjectMapper
import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("persistence-test")
@ContextConfiguration(initializers = [TestDatabaseUrlGuard::class])
@Import(TestDatabaseConnectionGuardConfig::class)
@TestPropertySource(
    properties = [
        "app.security.jwt.secret=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWYwMTIzNDU2Nzg5YWJjZGVm",
        "app.security.jwt.issuer=studymind",
        "app.security.jwt.audience=studymind-api",
        "app.security.jwt.access-token-expiration=15m",
        "app.security.jwt.refresh-token-expiration=7d",
        "app.security.cors.allowed-origins=http://localhost:3000",
        "spring.autoconfigure.exclude=org.springframework.ai.vectorstore.qdrant.autoconfigure.QdrantVectorStoreAutoConfiguration"
    ]
)
class AuthAndUserIntegrationTest {

    @Autowired
    private lateinit var mockMvc: MockMvc

    @Autowired
    private lateinit var objectMapper: ObjectMapper

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var refreshTokenRepository: RefreshTokenRepository

    @Autowired
    private lateinit var refreshTokenGenerator: RefreshTokenGenerator

    @BeforeEach
    @AfterEach
    fun cleanDatabase() {
        refreshTokenRepository.deleteAll()
        userRepository.deleteAll()
    }

    private fun registerUser(
        fullName: String = "Nguyen Van A",
        email: String = "alice@studymind.dev",
        password: String = "StrongPass@123"
    ) = mockMvc.perform(
        post("/api/v1/auth/register")
            .contentType(MediaType.APPLICATION_JSON)
            .content(
                objectMapper.writeValueAsString(
                    mapOf("fullName" to fullName, "email" to email, "password" to password)
                )
            )
    )

    private fun loginTokens(
        email: String = "alice@studymind.dev",
        password: String = "StrongPass@123"
    ): Pair<String, String> {
        val mvcResult = mockMvc.perform(
            post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("email" to email, "password" to password)))
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.success").value(true))
            .andExpect(jsonPath("$.data.tokenType").value("Bearer"))
            .andExpect(jsonPath("$.data.expiresIn").value(900))
            .andReturn()

        val root = objectMapper.readTree(mvcResult.response.contentAsString)
        val data = root.get("data")
        return data.get("accessToken").asString() to data.get("refreshToken").asString()
    }

    @Test
    fun `register should create user with normalized email, default USER role, no password in response, and reject duplicates`() {
        // 1. Register succeeds with 201 Created
        registerUser(fullName = "  Alice Nguyen  ", email = "  ALICE@StudyMind.DEV ", password = "StrongPass@123")
            .andExpect(status().isCreated)
            .andExpect(jsonPath("$.success").value(true))
            .andExpect(jsonPath("$.data.id").isNotEmpty)
            .andExpect(jsonPath("$.data.fullName").value("Alice Nguyen"))
            .andExpect(jsonPath("$.data.email").value("alice@studymind.dev"))
            .andExpect(jsonPath("$.data.role").value("USER"))
            .andExpect(jsonPath("$.data.isActive").value(true))
            .andExpect(jsonPath("$.data.createdAt").isNotEmpty)
            .andExpect(jsonPath("$.data.password").doesNotExist())
            .andExpect(jsonPath("$.data.passwordHash").doesNotExist())
            .andExpect(jsonPath("$.data.accessToken").doesNotExist())

        // 2. Duplicate email (different casing/spaces) returns 409 Conflict
        registerUser(fullName = "Another Alice", email = "alice@studymind.dev", password = "StrongPass@123")
            .andExpect(status().isConflict)
            .andExpect(jsonPath("$.success").value(false))
            .andExpect(jsonPath("$.code").value("USER_409"))
            .andExpect(jsonPath("$.status").value(409))

        // 3. Weak password fails validation with 400 Bad Request
        registerUser(fullName = "Weak Pass", email = "weak@studymind.dev", password = "short")
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.code").value("COMMON_400_VALIDATION"))
            .andExpect(jsonPath("$.fieldErrors.password").isNotEmpty)
    }

    @Test
    fun `login should issue JWT and hashed refresh token, and reject invalid credentials with 401`() {
        registerUser().andExpect(status().isCreated)

        // Valid login (different email case)
        val (accessToken, refreshToken) = loginTokens(email = "  ALICE@StudyMind.DEV  ", password = "StrongPass@123")
        assertTrue(accessToken.isNotBlank())
        assertTrue(refreshToken.isNotBlank())

        // Verify raw token is NOT stored; only SHA-256 hash is persisted
        assertNull(refreshTokenRepository.findByTokenHash(refreshToken))
        val stored = refreshTokenRepository.findByTokenHash(refreshTokenGenerator.hash(refreshToken))
        assertNotNull(stored)

        // Wrong password -> 401 generic error
        mockMvc.perform(
            post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("email" to "alice@studymind.dev", "password" to "WrongPass@123")))
        )
            .andExpect(status().isUnauthorized)
            .andExpect(jsonPath("$.code").value("AUTH_401_CREDENTIALS"))
            .andExpect(jsonPath("$.message").value("Invalid email or password"))

        // Non-existent email -> same 401 generic error
        mockMvc.perform(
            post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("email" to "unknown@studymind.dev", "password" to "StrongPass@123")))
        )
            .andExpect(status().isUnauthorized)
            .andExpect(jsonPath("$.code").value("AUTH_401_CREDENTIALS"))
            .andExpect(jsonPath("$.message").value("Invalid email or password"))
    }

    @Test
    fun `protected user endpoints should reject unauthenticated access and allow get and PATCH update for authenticated user`() {
        registerUser(fullName = "Initial Name", email = "profile@studymind.dev").andExpect(status().isCreated)

        // Unauthenticated requests -> 401
        mockMvc.perform(get("/api/v1/users/me"))
            .andExpect(status().isUnauthorized)
        mockMvc.perform(
            patch("/api/v1/users/me")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"fullName":"Hack"}""")
        )
            .andExpect(status().isUnauthorized)
        mockMvc.perform(
            post("/api/v1/auth/change-password")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"currentPassword":"StrongPass@123","newPassword":"NewStrong@456"}""")
        )
            .andExpect(status().isUnauthorized)

        val (accessToken, _) = loginTokens(email = "profile@studymind.dev")

        // GET /api/v1/users/me
        mockMvc.perform(
            get("/api/v1/users/me")
                .header("Authorization", "Bearer $accessToken")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.fullName").value("Initial Name"))
            .andExpect(jsonPath("$.data.email").value("profile@studymind.dev"))
            .andExpect(jsonPath("$.data.passwordHash").doesNotExist())

        // PATCH /api/v1/users/me with empty JSON keeps existing fullName
        mockMvc.perform(
            patch("/api/v1/users/me")
                .header("Authorization", "Bearer $accessToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.fullName").value("Initial Name"))

        // PATCH /api/v1/users/me updates only fullName
        mockMvc.perform(
            patch("/api/v1/users/me")
                .header("Authorization", "Bearer $accessToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"fullName":"  Updated Profile Name  "}""")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.fullName").value("Updated Profile Name"))
            .andExpect(jsonPath("$.data.email").value("profile@studymind.dev"))
            .andExpect(jsonPath("$.data.role").value("USER"))

        // PATCH /api/v1/users/me with blank fullName -> 400
        mockMvc.perform(
            patch("/api/v1/users/me")
                .header("Authorization", "Bearer $accessToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"fullName":"   "}""")
        )
            .andExpect(status().isBadRequest)
    }

    @Test
    fun `refresh should rotate refresh token, invalidate old token, and allow only one of two concurrent requests`() {
        registerUser(email = "refresh@studymind.dev").andExpect(status().isCreated)
        val (_, initialRefreshToken) = loginTokens(email = "refresh@studymind.dev")

        // 1. Sequential rotation succeeds without Authorization header
        val rotateRes = mockMvc.perform(
            post("/api/v1/auth/refresh")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("refreshToken" to initialRefreshToken)))
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.accessToken").isNotEmpty)
            .andExpect(jsonPath("$.data.refreshToken").isNotEmpty)
            .andExpect(jsonPath("$.data.tokenType").value("Bearer"))
            .andReturn()

        val rotatedRefreshToken = objectMapper.readTree(rotateRes.response.contentAsString)
            .get("data").get("refreshToken").asString()
        assertNotEquals(initialRefreshToken, rotatedRefreshToken)

        // 2. Reusing old refresh token MUST fail with 401
        mockMvc.perform(
            post("/api/v1/auth/refresh")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("refreshToken" to initialRefreshToken)))
        )
            .andExpect(status().isUnauthorized)
            .andExpect(jsonPath("$.code").value("AUTH_401_TOKEN_INVALID"))

        // 3. Two concurrent requests with the same active refresh token: strictly ONE 200 and ONE 401
        val executor = Executors.newFixedThreadPool(2)
        val ready = CountDownLatch(2)
        val start = CountDownLatch(1)
        val payload = objectMapper.writeValueAsString(mapOf("refreshToken" to rotatedRefreshToken))

        try {
            val task = Callable {
                ready.countDown()
                start.await(5, TimeUnit.SECONDS)
                mockMvc.perform(
                    post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload)
                ).andReturn().response.status
            }

            val f1 = executor.submit(task)
            val f2 = executor.submit(task)
            assertTrue(ready.await(5, TimeUnit.SECONDS))
            start.countDown()

            val statuses = listOf(f1.get(10, TimeUnit.SECONDS), f2.get(10, TimeUnit.SECONDS)).sorted()
            assertEquals(listOf(200, 401), statuses)
        } finally {
            executor.shutdownNow()
        }
    }

    @Test
    fun `logout should revoke only the current session idempotently without affecting other sessions`() {
        registerUser(email = "logout@studymind.dev").andExpect(status().isCreated)

        val (_, session1Refresh) = loginTokens(email = "logout@studymind.dev")
        val (_, session2Refresh) = loginTokens(email = "logout@studymind.dev")

        // Logout session 1 -> 204 No Content (without Access Token)
        mockMvc.perform(
            post("/api/v1/auth/logout")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("refreshToken" to session1Refresh)))
        )
            .andExpect(status().isNoContent)

        // Idempotent second logout with same token -> still 204 No Content
        mockMvc.perform(
            post("/api/v1/auth/logout")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("refreshToken" to session1Refresh)))
        )
            .andExpect(status().isNoContent)

        // Idempotent logout with unknown token -> 204 No Content (does not leak existence)
        mockMvc.perform(
            post("/api/v1/auth/logout")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("refreshToken" to "non-existent-random-token")))
        )
            .andExpect(status().isNoContent)

        // Session 1 refresh token can no longer be used -> 401
        mockMvc.perform(
            post("/api/v1/auth/refresh")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("refreshToken" to session1Refresh)))
        )
            .andExpect(status().isUnauthorized)

        // Session 2 refresh token MUST still work -> 200
        mockMvc.perform(
            post("/api/v1/auth/refresh")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("refreshToken" to session2Refresh)))
        )
            .andExpect(status().isOk)
    }

    @Test
    fun `change password should validate current password, revoke all refresh tokens, and invalidate old password`() {
        registerUser(email = "changepw@studymind.dev", password = "OldPassword@1").andExpect(status().isCreated)

        val (accessToken, session1Refresh) = loginTokens(email = "changepw@studymind.dev", password = "OldPassword@1")
        val (_, session2Refresh) = loginTokens(email = "changepw@studymind.dev", password = "OldPassword@1")

        // Wrong current password -> 400
        mockMvc.perform(
            post("/api/v1/auth/change-password")
                .header("Authorization", "Bearer $accessToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        mapOf("currentPassword" to "WrongPass@1", "newPassword" to "NewPassword@2")
                    )
                )
        )
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.code").value("AUTH_400_CURRENT_PASSWORD"))

        // Reusing same password -> 400
        mockMvc.perform(
            post("/api/v1/auth/change-password")
                .header("Authorization", "Bearer $accessToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        mapOf("currentPassword" to "OldPassword@1", "newPassword" to "OldPassword@1")
                    )
                )
        )
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.code").value("AUTH_400_PASSWORD_SAME"))

        // Valid password change -> 204 No Content
        mockMvc.perform(
            post("/api/v1/auth/change-password")
                .header("Authorization", "Bearer $accessToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        mapOf("currentPassword" to "OldPassword@1", "newPassword" to "NewPassword@2")
                    )
                )
        )
            .andExpect(status().isNoContent)

        // Both session refresh tokens MUST be revoked -> 401
        mockMvc.perform(
            post("/api/v1/auth/refresh")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("refreshToken" to session1Refresh)))
        )
            .andExpect(status().isUnauthorized)

        mockMvc.perform(
            post("/api/v1/auth/refresh")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("refreshToken" to session2Refresh)))
        )
            .andExpect(status().isUnauthorized)

        // Old password cannot login -> 401
        mockMvc.perform(
            post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("email" to "changepw@studymind.dev", "password" to "OldPassword@1")))
        )
            .andExpect(status().isUnauthorized)

        // New password succeeds -> 200
        val (newAccess, newRefresh) = loginTokens(email = "changepw@studymind.dev", password = "NewPassword@2")
        assertFalse(newAccess.isBlank())
        assertFalse(newRefresh.isBlank())
    }
}
