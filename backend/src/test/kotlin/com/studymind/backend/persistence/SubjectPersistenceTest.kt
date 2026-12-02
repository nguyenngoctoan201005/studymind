package com.studymind.backend.persistence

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

@PersistenceIntegrationTest
class SubjectPersistenceTest {

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var subjectRepository: SubjectRepository

    @Autowired
    private lateinit var entityManager: EntityManager

    private fun createUser(email: String): User =
        userRepository.save(
            User(
                email = email,
                passwordHash = "hashed_pw",
                fullName = "User $email"
            )
        )

    @Test
    fun `should support full CRUD and trim subject name`() {
        // Arrange
        val user = createUser("subj.crud@studymind.dev")
        val created = subjectRepository.save(
            Subject(
                user = user,
                name = "  Operating Systems  ",
                description = "OS fundamentals"
            )
        )
        entityManager.flushAndClear()

        // Act - Read & Update
        val loaded = subjectRepository.findByIdAndUser_Id(created.id!!, user.id!!)
        assertNotNull(loaded)
        assertEquals("Operating Systems", loaded!!.name)
        assertEquals("OS fundamentals", loaded.description)
        assertNotNull(loaded.createdAt)
        assertNotNull(loaded.updatedAt)

        loaded.name = "  Distributed Systems  "
        loaded.description = "Updated description"
        subjectRepository.save(loaded)
        entityManager.flushAndClear()

        val updated = subjectRepository.findByIdAndUser_Id(created.id!!, user.id!!)
        assertEquals("Distributed Systems", updated!!.name)
        assertEquals("Updated description", updated.description)

        // Act - Delete
        subjectRepository.delete(updated)
        entityManager.flushAndClear()

        // Assert
        assertNull(subjectRepository.findByIdAndUser_Id(created.id!!, user.id!!))
    }

    @Test
    fun `should query subjects ordered by name ascending and isolate by userId`() {
        // Arrange
        val owner = createUser("subj.owner@studymind.dev")
        val otherUser = createUser("subj.other@studymind.dev")

        val s1 = subjectRepository.save(Subject(user = owner, name = "Linear Algebra"))
        val s2 = subjectRepository.save(Subject(user = owner, name = "Algorithms"))
        val otherSubject = subjectRepository.save(Subject(user = otherUser, name = "Biology"))
        entityManager.flushAndClear()

        // Act
        val ownerSubjects = subjectRepository.findAllByUser_IdOrderByNameAsc(owner.id!!)
        val crossTenantLookup = subjectRepository.findByIdAndUser_Id(otherSubject.id!!, owner.id!!)
        val existsExact = subjectRepository.existsByUser_IdAndName(owner.id!!, "Algorithms")
        val existsOtherName = subjectRepository.existsByUser_IdAndName(owner.id!!, "Biology")
        val existsDuplicateExcludingSelf = subjectRepository.existsByUser_IdAndNameAndIdNot(owner.id!!, "Algorithms", s2.id!!)
        val existsDuplicateExcludingOther = subjectRepository.existsByUser_IdAndNameAndIdNot(owner.id!!, "Algorithms", s1.id!!)

        // Assert
        assertEquals(listOf("Algorithms", "Linear Algebra"), ownerSubjects.map { it.name })
        assertNull(crossTenantLookup)
        assertTrue(existsExact)
        assertFalse(existsOtherName)
        assertFalse(existsDuplicateExcludingSelf)
        assertTrue(existsDuplicateExcludingOther)
    }

    @Test
    fun `should allow two different users to create subjects with the same name`() {
        // Arrange
        val user1 = createUser("subj.u1@studymind.dev")
        val user2 = createUser("subj.u2@studymind.dev")

        // Act
        val sub1 = subjectRepository.save(Subject(user = user1, name = "Machine Learning"))
        val sub2 = subjectRepository.save(Subject(user = user2, name = "Machine Learning"))
        entityManager.flushAndClear()

        // Assert
        assertNotNull(sub1.id)
        assertNotNull(sub2.id)
        assertEquals(1, subjectRepository.findAllByUser_IdOrderByNameAsc(user1.id!!).size)
        assertEquals(1, subjectRepository.findAllByUser_IdOrderByNameAsc(user2.id!!).size)
    }

    @Test
    fun `should enforce unique constraint uk_subjects_user_name within same user`() {
        // Arrange
        val user = createUser("subj.dup@studymind.dev")
        subjectRepository.save(Subject(user = user, name = "Databases"))
        entityManager.flushAndClear()

        // Act & Assert
        assertPostgresConstraintViolation("23505", "uk_subjects_user_name") {
            subjectRepository.save(Subject(user = user, name = "  Databases  "))
            entityManager.flush()
        }
    }

    @Test
    fun `should enforce check constraint ck_subjects_name_not_blank`() {
        // Arrange
        val user = createUser("subj.blank@studymind.dev")

        // Act & Assert
        assertPostgresConstraintViolation("23514", "ck_subjects_name_not_blank") {
            subjectRepository.save(Subject(user = user, name = "   "))
            entityManager.flush()
        }
    }
}
