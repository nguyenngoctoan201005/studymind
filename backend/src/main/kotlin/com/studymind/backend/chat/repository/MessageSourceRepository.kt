
package com.studymind.backend.chat.repository

import com.studymind.backend.chat.entity.MessageSource
import org.springframework.data.jpa.repository.JpaRepository
import java.util.UUID

interface MessageSourceRepository :
    JpaRepository<MessageSource, UUID> {
    fun findAllByMessage_IdOrderBySourceOrderAsc(
        messageId: UUID
    ): List<MessageSource>

    fun findAllByMessage_IdInOrderByMessage_IdAscSourceOrderAsc(
        messageIds: Collection<UUID>
    ): List<MessageSource>

    fun deleteAllByMessage_Id(
        messageId: UUID
    ): Long

}
