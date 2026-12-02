
package com.studymind.backend.chat.entity

import com.studymind.backend.document.entity.Document
import jakarta.persistence.*
import org.hibernate.annotations.OnDelete
import org.hibernate.annotations.OnDeleteAction

@Entity
@Table(
    name = "chat_session_documents",
    indexes = [
        Index(
            name = "idx_chat_session_documents_session",
            columnList = "session_id"
        )
    ]
)
class ChatSessionDocument(

    @EmbeddedId
    var id: ChatSessionDocumentId =
        ChatSessionDocumentId(),

    @MapsId("sessionId")
    @ManyToOne(
        fetch = FetchType.LAZY,
        optional = false
    )
    @JoinColumn(
        name = "session_id",
        nullable = false,
        updatable = false,
        foreignKey = ForeignKey(
            name = "fk_chat_session_documents_session"
        )
    )
    @OnDelete(action = OnDeleteAction.CASCADE)
    var session: ChatSession,

    @MapsId("documentId")
    @ManyToOne(
        fetch = FetchType.LAZY,
        optional = false
    )
    @JoinColumn(
        name = "document_id",
        nullable = false,
        updatable = false,
        foreignKey = ForeignKey(
            name = "fk_chat_session_documents_document"
        )
    )
    @OnDelete(action = OnDeleteAction.CASCADE)
    var document: Document
)
