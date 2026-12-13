
package com.studymind.backend.chat.entity

import com.studymind.backend.chat.enums.StudyMode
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
    name = "chat_sessions",

    indexes = [
        Index(
            name = "idx_chat_sessions_user_updated",
            columnList = "user_id, updated_at"
        )
    ],

    check = [
        CheckConstraint(
            name = "ck_chat_sessions_title",
            constraint = "length(trim(title)) > 0"
        )
    ]
)
class ChatSession(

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
            name = "fk_chat_sessions_user"
        )
    )
    @OnDelete(action = OnDeleteAction.CASCADE)
    var user: User,

    @Column(
        name = "title",
        nullable = false,
        length = 255
    )
    var title: String = "Cuộc trò chuyện mới",

    @Enumerated(EnumType.STRING)
    @Column(
        name = "study_mode",
        nullable = false,
        length = 30,
        columnDefinition = "varchar(30) default 'QA'"
    )
    var studyMode: StudyMode = StudyMode.QA,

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
    fun normalizeTitle() {
        title = title.trim()
    }
}
