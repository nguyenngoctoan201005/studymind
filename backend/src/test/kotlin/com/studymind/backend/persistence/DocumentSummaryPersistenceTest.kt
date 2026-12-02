package com.studymind.backend.persistence

import com.studymind.backend.document.entity.Document
import com.studymind.backend.document.entity.DocumentSummary
import com.studymind.backend.document.enums.SummaryType
import com.studymind.backend.document.repository.DocumentRepository
import com.studymind.backend.document.repository.DocumentSummaryRepository
import com.studymind.backend.user.entity.User
import com.studymind.backend.user.repository.UserRepository
import jakarta.persistence.EntityManager
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired

@PersistenceIntegrationTest
class DocumentSummaryPersistenceTest {

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var documentRepository: DocumentRepository

    @Autowired
    private lateinit var documentSummaryRepository: DocumentSummaryRepository

    @Autowired
    private lateinit var entityManager: EntityManager

    private fun createDocument(email: String, filePath: String): Document {
        val user = userRepository.save(User(email = email, passwordHash = "hashed_pw", fullName = "User"))
        return documentRepository.save(
            Document(
                user = user,
                title = "Summary Target",
                fileName = "target.pdf",
                filePath = filePath,
                fileSize = 2048L
            )
        )
    }

    @Test
    fun `should save and retrieve summaries by documentId, summaryType, and processingVersion`() {
        // Arrange
        val doc = createDocument("sum.basic@studymind.dev", "/storage/sum1.pdf")
        val shortSummary = documentSummaryRepository.save(
            DocumentSummary(
                document = doc,
                summaryType = SummaryType.SHORT,
                content = "Short overview of chapter 1.",
                modelName = "openai/gpt-4o-mini",
                processingVersion = 1
            )
        )
        val keyPointsSummary = documentSummaryRepository.save(
            DocumentSummary(
                document = doc,
                summaryType = SummaryType.KEY_POINTS,
                content = "- Point 1\n- Point 2",
                modelName = "openai/gpt-4o-mini",
                processingVersion = 2
            )
        )
        entityManager.flushAndClear()

        // Act
        val byType = documentSummaryRepository.findByDocument_IdAndSummaryType(doc.id!!, SummaryType.SHORT)
        val allForDoc = documentSummaryRepository.findAllByDocument_Id(doc.id!!)
        val matchingVersion = documentSummaryRepository.findByDocument_IdAndSummaryTypeAndProcessingVersion(
            doc.id!!,
            SummaryType.KEY_POINTS,
            2
        )
        val staleVersion = documentSummaryRepository.findByDocument_IdAndSummaryTypeAndProcessingVersion(
            doc.id!!,
            SummaryType.KEY_POINTS,
            1
        )

        // Assert
        assertNotNull(byType)
        assertEquals(shortSummary.id, byType!!.id)
        assertEquals(SummaryType.SHORT, byType.summaryType)
        assertEquals(1, byType.processingVersion)
        assertNotNull(byType.createdAt)
        assertNotNull(byType.updatedAt)

        assertEquals(setOf(shortSummary.id, keyPointsSummary.id), allForDoc.map { it.id }.toSet())
        assertNotNull(matchingVersion)
        assertEquals(keyPointsSummary.id, matchingVersion!!.id)
        assertNull(staleVersion)
    }

    @Test
    fun `should enforce unique constraint uk_document_summaries_type on document_id and summary_type`() {
        // Arrange
        val doc = createDocument("sum.dup@studymind.dev", "/storage/sum_dup.pdf")
        documentSummaryRepository.save(
            DocumentSummary(
                document = doc,
                summaryType = SummaryType.DETAILED,
                content = "First detailed summary",
                modelName = "openai/gpt-4o-mini",
                processingVersion = 1
            )
        )
        entityManager.flushAndClear()

        // Act & Assert
        assertPostgresConstraintViolation("23505", "uk_document_summaries_type") {
            documentSummaryRepository.save(
                DocumentSummary(
                    document = doc,
                    summaryType = SummaryType.DETAILED,
                    content = "Duplicate detailed summary",
                    modelName = "openai/gpt-4o-mini",
                    processingVersion = 2
                )
            )
            entityManager.flush()
        }
    }

    @Test
    fun `should enforce check constraint ck_document_summaries_version when processingVersion is less than 1`() {
        // Arrange
        val doc = createDocument("sum.ver@studymind.dev", "/storage/sum_ver.pdf")

        // Act & Assert
        assertPostgresConstraintViolation("23514", "ck_document_summaries_version") {
            documentSummaryRepository.save(
                DocumentSummary(
                    document = doc,
                    summaryType = SummaryType.SHORT,
                    content = "Invalid version summary",
                    modelName = "openai/gpt-4o-mini",
                    processingVersion = 0
                )
            )
            entityManager.flush()
        }
    }
}
