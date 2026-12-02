package com.studymind.backend.chat.service

import org.springframework.stereotype.Component
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

@Component
class ConversationLockRegistry {
    private val activeConversations = ConcurrentHashMap.newKeySet<UUID>()

    fun tryAcquire(conversationId: UUID): Boolean = activeConversations.add(conversationId)

    fun release(conversationId: UUID) {
        activeConversations.remove(conversationId)
    }

    fun isLocked(conversationId: UUID): Boolean = activeConversations.contains(conversationId)
}
