package com.studymind.backend.config

import org.slf4j.LoggerFactory
import org.springframework.boot.ApplicationArguments
import org.springframework.boot.ApplicationRunner
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean
import org.springframework.stereotype.Component
import javax.sql.DataSource

/**
 * Keeps PostgreSQL enum CHECK constraints synchronized with expanded Kotlin enums when
 * running with Hibernate `ddl-auto: update` (Hibernate does not alter pre-existing CHECK constraints).
 */
@Component
@ConditionalOnBean(DataSource::class)
class DatabaseConstraintSyncRunner(
    private val dataSource: DataSource
) : ApplicationRunner {

    private val log = LoggerFactory.getLogger(DatabaseConstraintSyncRunner::class.java)

    override fun run(args: ApplicationArguments) {
        try {
            dataSource.connection.use { conn ->
                val productName = conn.metaData.databaseProductName.orEmpty()
                if (!productName.contains("PostgreSQL", ignoreCase = true)) return

                conn.createStatement().use { stmt ->
                    val hasTable = stmt.executeQuery(
                        """
                        SELECT 1 FROM information_schema.tables
                        WHERE table_schema = current_schema() AND table_name = 'document_summaries'
                        """.trimIndent()
                    ).use { rs -> rs.next() }

                    if (hasTable) {
                        stmt.execute(
                            """
                            ALTER TABLE document_summaries
                            DROP CONSTRAINT IF EXISTS document_summaries_summary_type_check
                            """.trimIndent()
                        )
                        stmt.execute(
                            """
                            ALTER TABLE document_summaries
                            ADD CONSTRAINT document_summaries_summary_type_check
                            CHECK (summary_type IN ('SHORT', 'DETAILED', 'KEY_POINTS', 'GLOSSARY', 'STUDY_GUIDE'))
                            """.trimIndent()
                        )
                        log.debug("Synchronized document_summaries_summary_type_check constraint")
                    }
                }
            }
        } catch (ex: Exception) {
            log.warn("Skipped optional PostgreSQL CHECK constraint synchronization: {}", ex.message)
        }
    }
}
