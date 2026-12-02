
package com.studymind.backend.chat.entity

import com.studymind.backend.chat.enums.MessageRole
import jakarta.persistence.*
import org.hibernate.annotations.CreationTimestamp
import org.hibernate.annotations.OnDelete
import org.hibernate.annotations.OnDeleteAction
import java.time.Instant
import java.util.UUID

@Entity
@Table(
    name = "chat_messages",

    uniqueConstraints = [
        UniqueConstraint(
            name = "uk_chat_messages_session_order",
            columnNames = [
                "session_id",
                "message_order"
            ]
        )
    ],

    check = [
        CheckConstraint(
            name = "ck_chat_messages_order",
            constraint = "message_order >= 1"
        ),
        CheckConstraint(
            name = "ck_chat_messages_content",
            constraint = "length(trim(content)) > 0"
        ),
        CheckConstraint(
            name = "ck_chat_messages_assistant_model",
            constraint = """
                role <> 'ASSISTANT'
                OR (
                    model_name IS NOT NULL
                    AND length(trim(model_name)) > 0
                )
            """
        )
    ]
)
class ChatMessage(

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
        name = "session_id",
        nullable = false,
        updatable = false,
        foreignKey = ForeignKey(
            name = "fk_chat_messages_session"
        )
    )
    @OnDelete(action = OnDeleteAction.CASCADE)
    var session: ChatSession,

    @Enumerated(EnumType.STRING)
    @Column(
        name = "role",
        nullable = false,
        length = 20,
        updatable = false
    )
    var role: MessageRole,

    @Column(
        name = "content",
        nullable = false,
        columnDefinition = "TEXT"
    )
    var content: String,

    @Column(
        name = "message_order",
        nullable = false,
        updatable = false
    )
    var messageOrder: Int,

    @Column(
        name = "model_name",
        length = 150
    )
    var modelName: String? = null,

    @CreationTimestamp
    @Column(
        name = "created_at",
        nullable = false,
        updatable = false
    )
    var createdAt: Instant? = null
)
