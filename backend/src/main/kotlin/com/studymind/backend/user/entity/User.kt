
package com.studymind.backend.user.entity

import com.studymind.backend.user.enums.UserRole
import jakarta.persistence.*
import org.hibernate.annotations.CreationTimestamp
import org.hibernate.annotations.UpdateTimestamp
import org.hibernate.annotations.ColumnDefault
import java.time.Instant
import java.util.Locale
import java.util.UUID

@Entity
@Table(
    name = "users",
    uniqueConstraints = [
        UniqueConstraint(
            name = "uk_users_email",
            columnNames = ["email"]
        )
    ],
    check = [
        CheckConstraint(
            name = "ck_users_email_lowercase",
            constraint = "email = lower(email)"
        )
    ]
)
class User(

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    var id: UUID? = null,

    @Column(name = "email", nullable = false, length = 255)
    var email: String,

    @Column(name = "password_hash", nullable = false, length = 255)
    var passwordHash: String,

    @Column(name = "full_name", nullable = false, length = 150)
    var fullName: String,

    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false, length = 20)
    @ColumnDefault("'USER'")
    var role: UserRole = UserRole.USER,

    @Column(name = "is_active", nullable = false)
    @ColumnDefault("true")
    var isActive: Boolean = true,

    @CreationTimestamp
    @Column(
        name = "created_at",
        nullable = false,
        updatable = false
    )
    var createdAt: Instant? = null,

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    var updatedAt: Instant? = null

) {
    @PrePersist
    @PreUpdate
    fun normalizeEmail() {
        email = email.trim().lowercase(Locale.ROOT)
    }
}
