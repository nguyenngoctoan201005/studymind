
package com.studymind.backend.subject.entity

import com.studymind.backend.user.entity.User
import jakarta.persistence.*
import org.hibernate.annotations.CreationTimestamp
import org.hibernate.annotations.UpdateTimestamp
import org.hibernate.annotations.OnDelete
import org.hibernate.annotations.OnDeleteAction
import java.time.Instant
import java.util.UUID

@Entity
@Table(
    name = "subjects",

    uniqueConstraints = [
        UniqueConstraint(
            name = "uk_subjects_user_name",
            columnNames = ["user_id", "name"]
        )
    ],

    check = [
        CheckConstraint(
            name = "ck_subjects_name_not_blank",
            constraint = "length(trim(name)) > 0"
        )
    ]
)
class Subject(

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(
        name = "id",
        nullable = false,
        updatable = false
    )
    var id: UUID? = null,

    @ManyToOne(
        fetch = FetchType.LAZY,
        optional = false
    )
    @JoinColumn(
        name = "user_id",
        nullable = false,
        updatable = false,
        foreignKey = ForeignKey(
            name = "fk_subjects_user"
        )
    )
    @OnDelete(action = OnDeleteAction.CASCADE)
    var user: User,

    @Column(
        name = "name",
        nullable = false,
        length = 150
    )
    var name: String,

    @Column(
        name = "description",
        columnDefinition = "TEXT"
    )
    var description: String? = null,

    @CreationTimestamp
    @Column(
        name = "created_at",
        nullable = false,
        updatable = false
    )
    var createdAt: Instant? = null,

    @UpdateTimestamp
    @Column(
        name = "updated_at",
        nullable = false
    )
    var updatedAt: Instant? = null
) {
    @PrePersist
    @PreUpdate
    fun normalizeName() {
        name = name.trim()
    }
}
