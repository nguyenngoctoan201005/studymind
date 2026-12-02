package com.studymind.backend.persistence

import jakarta.persistence.EntityManager
import org.hibernate.exception.ConstraintViolationException
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.assertThrows
import java.sql.SQLException
import org.springframework.beans.factory.config.BeanPostProcessor
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.ApplicationContextInitializer
import org.springframework.context.ConfigurableApplicationContext
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Import
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.context.ContextConfiguration
import java.net.URI
import javax.sql.DataSource

const val EXPECTED_TEST_DATABASE = "studymind_test_db"

class TestDatabaseUrlGuard : ApplicationContextInitializer<ConfigurableApplicationContext> {
    override fun initialize(applicationContext: ConfigurableApplicationContext) {
        val env = applicationContext.environment
        val url = env.getProperty("spring.datasource.url")
            ?: throw IllegalStateException("ABORTED: spring.datasource.url is missing in persistence-test profile.")
        val dbName = URI.create(url.removePrefix("jdbc:")).path.trimStart('/')
        if (dbName != EXPECTED_TEST_DATABASE) {
            throw IllegalStateException(
                "ABORTED: Refusing to initialize Persistence Test context with ddl-auto=create-drop " +
                    "against database '$dbName'. Expected '$EXPECTED_TEST_DATABASE'."
            )
        }
        val password = env.getProperty("spring.datasource.password")
        if (password.isNullOrBlank()) {
            throw IllegalStateException("ABORTED: TEST_DB_PASSWORD environment variable is not set.")
        }
    }
}

@TestConfiguration
class TestDatabaseConnectionGuardConfig {

    @Bean
    fun testDatabasePreDdlGuard(): BeanPostProcessor = object : BeanPostProcessor {
        override fun postProcessAfterInitialization(bean: Any, beanName: String): Any {
            if (bean is DataSource) {
                bean.connection.use { conn ->
                    conn.createStatement().use { stmt ->
                        stmt.executeQuery("SELECT current_database()").use { rs ->
                            check(rs.next()) { "ABORTED: Unable to determine current PostgreSQL database." }
                            val actualDb = rs.getString(1)
                            if (actualDb != EXPECTED_TEST_DATABASE) {
                                throw IllegalStateException(
                                    "ABORTED BEFORE HIBERNATE DDL: Connected to '$actualDb', expected '$EXPECTED_TEST_DATABASE'."
                                )
                            }
                        }
                    }
                }
            }
            return bean
        }
    }
}

@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.RUNTIME)
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("persistence-test")
@ContextConfiguration(initializers = [TestDatabaseUrlGuard::class])
@Import(TestDatabaseConnectionGuardConfig::class)
annotation class PersistenceIntegrationTest

fun EntityManager.flushAndClear() {
    flush()
    clear()
}

/**
 * Verifies that executing [block] fails with a PostgreSQL constraint violation matching [expectedSqlState]
 * (e.g., "23505" for UNIQUE/PK, "23514" for CHECK, "23502" for NOT NULL) and optionally matching [expectedConstraintName].
 */
fun assertPostgresConstraintViolation(
    expectedSqlState: String,
    expectedConstraintName: String? = null,
    block: () -> Unit
) {
    val thrown = assertThrows<Throwable>(block)
    val causes = generateSequence<Throwable>(thrown) { it.cause }.toList()
    val sqlEx = causes.filterIsInstance<SQLException>().firstOrNull()
    val hibernateEx = causes.filterIsInstance<ConstraintViolationException>().firstOrNull()

    assertTrue(
        sqlEx != null || hibernateEx != null,
        "Expected PostgreSQL/Hibernate constraint violation, but got: ${thrown::class.qualifiedName}: ${thrown.message}"
    )

    val actualSqlState = sqlEx?.sqlState ?: hibernateEx?.sqlState
    assertTrue(
        actualSqlState == expectedSqlState,
        "Expected PostgreSQL SQLState '$expectedSqlState', but got '$actualSqlState' (${sqlEx?.message ?: thrown.message})"
    )

    if (expectedConstraintName != null) {
        val actualConstraint = hibernateEx?.constraintName
        val messageMatches = (sqlEx?.message ?: thrown.message ?: "")
            .contains(expectedConstraintName, ignoreCase = true)
        assertTrue(
            actualConstraint.equals(expectedConstraintName, ignoreCase = true) || messageMatches,
            "Expected constraint '$expectedConstraintName', but got '$actualConstraint' (${sqlEx?.message ?: thrown.message})"
        )
    }
}
