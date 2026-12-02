package com.studymind.backend.persistence

import com.studymind.backend.document.entity.Document
import com.studymind.backend.document.enums.DocumentStatus
import com.studymind.backend.document.repository.DocumentRepository
import com.studymind.backend.subject.entity.Subject
import com.studymind.backend.subject.repository.SubjectRepository
import com.studymind.backend.user.entity.User
import com.studymind.backend.user.repository.UserRepository
import jakarta.persistence.EntityManager
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Sort
import java.time.Instant

@PersistenceIntegrationTest
class DocumentPersistenceTest {

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var subjectRepository: SubjectRepository

    @Autowired
    private lateinit var documentRepository: DocumentRepository

    @Autowired
    private lateinit var entityManager: EntityManager

    private fun createUser(email: String): User =
        userRepository.save(User(email = email, passwordHash = "hashed_pw", fullName = "User"))

    private fun createDocument(
        user: User,
        subject: Subject? = null,
        title: String = "Lecture 1",
        filePath: String,
        fileSize: Long = 1024L,
        status: DocumentStatus = DocumentStatus.UPLOADED,
        totalPages: Int? = null,
        totalChunks: Int = 0,
        processingVersion: Int = 1,
        processedAt: Instant? = null
    ): Document = documentRepository.save(
        Document(
            user = user,
            subject = subject,
            title = title,
            fileName = "lecture.pdf",
            filePath = filePath,
            fileSize = fileSize,
            status = status,
            totalPages = totalPages,
            totalChunks = totalChunks,
            processingVersion = processingVersion,
            processedAt = processedAt
        )
    )

    @Test
    fun `should support CRUD and persist default UPLOADED status`() {
        // Arrange
        val user = createUser("doc.crud@studymind.dev")
        val saved = createDocument(
            user = user,
            title = "  Introduction to AI  ",
            filePath = "/storage/u1/intro.pdf"
        )
        entityManager.flushAndClear()

        // Act - Read & Update
        val loaded = documentRepository.findByIdAndUser_Id(saved.id!!, user.id!!)
        assertNotNull(loaded)
        assertEquals("Introduction to AI", loaded!!.title)
        assertEquals(DocumentStatus.UPLOADED, loaded.status)
        assertEquals("application/pdf", loaded.contentType)
        assertEquals(0, loaded.totalChunks)
        assertEquals(1, loaded.processingVersion)
        assertNotNull(loaded.createdAt)
        assertNotNull(loaded.updatedAt)

        loaded.status = DocumentStatus.READY
        loaded.totalPages = 12
        loaded.totalChunks = 35
        loaded.processedAt = Instant.now()
        documentRepository.save(loaded)
        entityManager.flushAndClear()

        val updated = documentRepository.findByIdAndUser_Id(saved.id!!, user.id!!)
        assertEquals(DocumentStatus.READY, updated!!.status)
        assertEquals(12, updated.totalPages)
        assertEquals(35, updated.totalChunks)

        // Act - Delete
        documentRepository.delete(updated)
        entityManager.flushAndClear()

        // Assert
        assertNull(documentRepository.findByIdAndUser_Id(saved.id!!, user.id!!))
    }

    @Test
    fun `should enforce ownership, search case-insensitively, paginate, and filter by subject and status`() {
        // Arrange
        val owner = createUser("doc.owner@studymind.dev")
        val other = createUser("doc.other@studymind.dev")
        val math = subjectRepository.save(Subject(user = owner, name = "Math"))
        val physics = subjectRepository.save(Subject(user = owner, name = "Physics"))

        val ready1 = createDocument(
            user = owner,
            subject = math,
            title = "Calculus Notes",
            filePath = "/storage/owner/calc.pdf",
            status = DocumentStatus.READY,
            totalPages = 10,
            totalChunks = 20,
            processedAt = Instant.now()
        )
        val ready2 = createDocument(
            user = owner,
            subject = physics,
            title = "Quantum Mechanics",
            filePath = "/storage/owner/quantum.pdf",
            status = DocumentStatus.READY,
            totalPages = 8,
            totalChunks = 15,
            processedAt = Instant.now()
        )
        val uncategorizedUploaded = createDocument(
            user = owner,
            subject = null,
            title = "CALCULUS Cheat Sheet",
            filePath = "/storage/owner/cheat.pdf",
            status = DocumentStatus.UPLOADED
        )
        val otherReady = createDocument(
            user = other,
            subject = null,
            title = "Calculus Other User",
            filePath = "/storage/other/calc.pdf",
            status = DocumentStatus.READY,
            totalPages = 5,
            totalChunks = 5,
            processedAt = Instant.now()
        )
        entityManager.flushAndClear()

        // Act
        val ownerPage0 = documentRepository.findAllByUser_Id(
            owner.id!!,
            PageRequest.of(0, 2, Sort.by("title").ascending())
        )
        val bySubject = documentRepository.findAllByUser_IdAndSubject_Id(owner.id!!, math.id!!, PageRequest.of(0, 10))
        val withoutSubject = documentRepository.findAllByUser_IdAndSubjectIsNull(owner.id!!, PageRequest.of(0, 10))
        val byStatusReady = documentRepository.findAllByUser_IdAndStatus(owner.id!!, DocumentStatus.READY, PageRequest.of(0, 10))
        val searchIgnoreCase = documentRepository.findAllByUser_IdAndTitleContainingIgnoreCase(owner.id!!, "calculus", PageRequest.of(0, 10))
        val batchReadyOwned = documentRepository.findAllByIdInAndUser_IdAndStatus(
            listOf(ready1.id!!, ready2.id!!, uncategorizedUploaded.id!!, otherReady.id!!),
            owner.id!!,
            DocumentStatus.READY
        )

        // Assert
        assertEquals(3, ownerPage0.totalElements)
        assertEquals(2, ownerPage0.content.size)
        assertEquals(2, ownerPage0.totalPages)
        assertEquals(listOf(ready1.id), bySubject.content.map { it.id })
        assertEquals(listOf(uncategorizedUploaded.id), withoutSubject.content.map { it.id })
        assertEquals(setOf(ready1.id, ready2.id), byStatusReady.content.map { it.id }.toSet())
        assertEquals(setOf(ready1.id, uncategorizedUploaded.id), searchIgnoreCase.content.map { it.id }.toSet())
        assertEquals(setOf(ready1.id, ready2.id), batchReadyOwned.map { it.id }.toSet())
        assertTrue(documentRepository.existsByIdAndUser_Id(ready1.id!!, owner.id!!))
        assertFalse(documentRepository.existsByIdAndUser_Id(otherReady.id!!, owner.id!!))
        assertNull(documentRepository.findByIdAndUser_Id(otherReady.id!!, owner.id!!))
    }

    @Test
    fun `should enforce check constraint ck_documents_file_size when fileSize is zero or negative`() {
        // Arrange
        val user = createUser("doc.size@studymind.dev")

        // Act & Assert
        assertPostgresConstraintViolation("23514", "ck_documents_file_size") {
            createDocument(user = user, filePath = "/storage/zero.pdf", fileSize = 0L)
            entityManager.flush()
        }
    }

    @Test
    fun `should enforce check constraint ck_documents_processing_version when version is less than 1`() {
        // Arrange
        val user = createUser("doc.ver@studymind.dev")

        // Act & Assert
        assertPostgresConstraintViolation("23514", "ck_documents_processing_version") {
            createDocument(user = user, filePath = "/storage/v0.pdf", processingVersion = 0)
            entityManager.flush()
        }
    }

    @Test
    fun `should enforce check constraint ck_documents_ready when READY lacks pages, chunks, or processedAt`() {
        // Arrange
        val user = createUser("doc.ready@studymind.dev")

        // Act & Assert
        assertPostgresConstraintViolation("23514", "ck_documents_ready") {
            createDocument(
                user = user,
                filePath = "/storage/invalid_ready.pdf",
                status = DocumentStatus.READY,
                totalPages = null,
                totalChunks = 0,
                processedAt = null
            )
            entityManager.flush()
        }
    }

    @Test
    fun `should enforce unique constraint uk_documents_file_path`() {
        // Arrange
        val user = createUser("doc.path@studymind.dev")
        createDocument(user = user, filePath = "/storage/shared/path.pdf")
        entityManager.flushAndClear()

        // Act & Assert
        assertPostgresConstraintViolation("23505", "uk_documents_file_path") {
            createDocument(user = user, filePath = "/storage/shared/path.pdf")
            entityManager.flush()
        }
    }
}
