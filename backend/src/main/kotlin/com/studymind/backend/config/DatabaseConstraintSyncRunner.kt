package com.studymind.backend.config

import com.studymind.backend.chat.enums.MessageRole
import com.studymind.backend.chat.enums.StudyMode
import com.studymind.backend.document.enums.DocumentSourceFormat
import com.studymind.backend.document.enums.DocumentStatus
import com.studymind.backend.document.enums.SummaryType
import com.studymind.backend.flashcard.enums.FlashcardReviewRating
import com.studymind.backend.note.enums.NoteColorTag
import com.studymind.backend.quiz.enums.QuizAttemptStatus
import com.studymind.backend.quiz.enums.QuizDifficulty
import com.studymind.backend.quiz.enums.QuizQuestionType
import com.studymind.backend.user.enums.UserRole
import org.slf4j.LoggerFactory
import org.springframework.boot.ApplicationArguments
import org.springframework.boot.ApplicationRunner
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean
import org.springframework.context.annotation.Profile
import org.springframework.stereotype.Component
import javax.sql.DataSource

/**
 * Keeps PostgreSQL enum CHECK constraints synchronized with expanded Kotlin enums when
 * running the `dev` profile with Hibernate `ddl-auto: update` (Hibernate does not alter
 * pre-existing CHECK constraints).
 */
@Component
@Profile("dev")
@ConditionalOnBean(DataSource::class)
class DatabaseConstraintSyncRunner(
    private val dataSource: DataSource
) : ApplicationRunner {

    private val log = LoggerFactory.getLogger(DatabaseConstraintSyncRunner::class.java)

    private data class EnumCheckSpec(
        val table: String,
        val column: String,
        val constraintName: String,
        val allowedValues: List<String>
    )

    private val enumChecks = listOf(
        EnumCheckSpec("users", "role", "users_role_check", UserRole.entries.map { it.name }),
        EnumCheckSpec("documents", "source_format", "documents_source_format_check", DocumentSourceFormat.entries.map { it.name }),
        EnumCheckSpec("documents", "status", "documents_status_check", DocumentStatus.entries.map { it.name }),
        EnumCheckSpec("document_summaries", "summary_type", "document_summaries_summary_type_check", SummaryType.entries.map { it.name }),
        EnumCheckSpec("chat_sessions", "study_mode", "chat_sessions_study_mode_check", StudyMode.entries.map { it.name }),
        EnumCheckSpec("chat_messages", "role", "chat_messages_role_check", MessageRole.entries.map { it.name }),
        EnumCheckSpec("flashcard_review_logs", "rating", "flashcard_review_logs_rating_check", FlashcardReviewRating.entries.map { it.name }),
        EnumCheckSpec("study_notes", "color_tag", "study_notes_color_tag_check", NoteColorTag.entries.map { it.name }),
        EnumCheckSpec("quizzes", "difficulty", "quizzes_difficulty_check", QuizDifficulty.entries.map { it.name }),
        EnumCheckSpec("quiz_questions", "question_type", "quiz_questions_question_type_check", QuizQuestionType.entries.map { it.name }),
        EnumCheckSpec("quiz_attempts", "status", "quiz_attempts_status_check", QuizAttemptStatus.entries.map { it.name })
    )

    override fun run(args: ApplicationArguments) {
        try {
            dataSource.connection.use { conn ->
                val productName = conn.metaData.databaseProductName.orEmpty()
                if (!productName.contains("PostgreSQL", ignoreCase = true)) return

                for (spec in enumChecks) {
                    val hasColumn = conn.prepareStatement(
                        """
                        SELECT 1 FROM information_schema.columns
                        WHERE table_schema = current_schema()
                          AND table_name = ?
                          AND column_name = ?
                        """.trimIndent()
                    ).use { ps ->
                        ps.setString(1, spec.table)
                        ps.setString(2, spec.column)
                        ps.executeQuery().use { rs -> rs.next() }
                    }

                    if (!hasColumn) continue

                    val valuesSql = spec.allowedValues.joinToString(", ") { "'$it'" }
                    conn.createStatement().use { stmt ->
                        stmt.execute("ALTER TABLE ${spec.table} DROP CONSTRAINT IF EXISTS ${spec.constraintName}")
                        stmt.execute(
                            "ALTER TABLE ${spec.table} ADD CONSTRAINT ${spec.constraintName} " +
                                "CHECK (${spec.column} IN ($valuesSql))"
                        )
                    }
                    log.debug("Synchronized {} constraint", spec.constraintName)
                }
            }
        } catch (ex: Exception) {
            log.warn("Skipped optional PostgreSQL CHECK constraint synchronization: {}", ex.message)
        }
    }
}
