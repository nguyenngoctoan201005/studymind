
package com.studymind.backend.chat.entity

import jakarta.persistence.Column
import jakarta.persistence.Embeddable
import java.io.Serializable
import java.util.UUID

@Embeddable
data class ChatSessionDocumentId(

    @Column(
        name = "session_id",
        nullable = false
    )
    var sessionId: UUID? = null,

    @Column(
        name = "document_id",
        nullable = false
    )
    var documentId: UUID? = null

) : Serializable
