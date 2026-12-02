package com.example.studymind_frontend.ui.navigation

import kotlinx.serialization.Serializable

/**
 * Type-safe Navigation Compose route definitions covering S01–S10 and root graphs.
 */
@Serializable
enum class DocumentDetailTab {
    PDF,
    SUMMARY,
    CHATS
}

sealed interface StudyMindRoute {
    // S01: Splash / Session Gate
    @Serializable
    data object Splash : StudyMindRoute

    // Auth Graph (no Bottom Navigation Bar)
    @Serializable
    data object AuthGraph : StudyMindRoute

    // S02: Login
    @Serializable
    data class Login(
        val prefillEmail: String? = null,
        val registeredSuccess: Boolean = false
    ) : StudyMindRoute

    // S03: Register
    @Serializable
    data object Register : StudyMindRoute

    // Main Shell Graph (Bottom Navigation 3 Tabs)
    @Serializable
    data object MainGraph : StudyMindRoute

    // S04: Library (Default Tab 1)
    @Serializable
    data object Library : StudyMindRoute

    // S05: Subject Management
    @Serializable
    data object Subjects : StudyMindRoute

    // S06: Document Detail (PDF / Summary / Related Chats)
    @Serializable
    data class DocumentDetail(
        val documentId: String,
        val initialTab: DocumentDetailTab = DocumentDetailTab.PDF,
        val initialPage: Int? = null
    ) : StudyMindRoute

    // S07: Conversations (Tab 2)
    @Serializable
    data object Conversations : StudyMindRoute

    // S08: RAG Chat Room
    @Serializable
    data class ChatRoom(val conversationId: String) : StudyMindRoute

    // S09: Account (Tab 3)
    @Serializable
    data object Account : StudyMindRoute

    // S10: Change Password
    @Serializable
    data object ChangePassword : StudyMindRoute
}
