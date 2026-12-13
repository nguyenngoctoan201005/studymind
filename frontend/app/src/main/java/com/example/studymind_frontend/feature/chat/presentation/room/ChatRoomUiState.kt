package com.example.studymind_frontend.feature.chat.presentation.room

import com.example.studymind_frontend.feature.chat.domain.model.ChatMessage
import com.example.studymind_frontend.feature.chat.domain.model.Conversation
import com.example.studymind_frontend.feature.chat.domain.model.MessageRole
import com.example.studymind_frontend.feature.chat.domain.model.MessageSource
import com.example.studymind_frontend.feature.chat.domain.model.StudyMode
import com.example.studymind_frontend.feature.chat.presentation.components.RenameConversationDialogState
import com.example.studymind_frontend.feature.document.domain.model.DocumentItem
import com.example.studymind_frontend.feature.document.domain.model.SubjectFilter
import com.example.studymind_frontend.feature.subject.domain.model.Subject

data class ManageScopeSheetState(
    val searchQuery: String = "",
    val subjectFilter: SubjectFilter = SubjectFilter.All,
    val subjects: List<Subject> = emptyList(),
    val documents: List<DocumentItem> = emptyList(),
    val selectedDocumentIds: List<String> = emptyList(),
    val isLoading: Boolean = false,
    val loadError: String? = null,
    val isSaving: Boolean = false,
    val saveError: String? = null
)

data class ChatRoomUiState(
    val conversationId: String = "",
    val isInitialLoading: Boolean = true,
    val initialError: String? = null,
    val conversation: Conversation? = null,
    // Ordered newest-first (index 0 = bottom of reverseLayout LazyColumn)
    val messages: List<ChatMessage> = emptyList(),
    val nextOlderPage: Int = 1,
    val hasMoreOlderMessages: Boolean = false,
    val isLoadingOlderMessages: Boolean = false,
    // Composer & Generation states
    val composerText: String = "",
    val isSending: Boolean = false,
    val streamingStatusMessage: String? = null,
    val streamingText: String = "",
    val streamingSources: List<MessageSource> = emptyList(),
    val regeneratingMessageId: String? = null,
    val inlineBannerError: String? = null,
    val isIndeterminateTimeoutBanner: Boolean = false,
    // Overlays: BS06, BS07, DG06, DG07, StudyMode & Flashcard from message
    val manageScopeSheet: ManageScopeSheetState? = null,
    val previewingSource: MessageSource? = null,
    val renameDialog: RenameConversationDialogState? = null,
    val showDeleteDialog: Boolean = false,
    val isDeleting: Boolean = false,
    val showStudyModeSheet: Boolean = false,
    val isUpdatingStudyMode: Boolean = false,
    val creatingFlashcardMessageId: String? = null,
    val savingNoteMessageId: String? = null
) {
    val isGenerating: Boolean
        get() = isSending || regeneratingMessageId != null

    val hasReadyDocument: Boolean
        get() = conversation?.hasReadyDocument == true

    /**
     * Backend allows regenerating ONLY the latest ASSISTANT message in the conversation.
     */
    val regenerableAssistantMessageId: String?
        get() {
            if (isGenerating || !hasReadyDocument) return null
            val newestNonOptimistic = messages.firstOrNull { !it.isOptimistic } ?: return null
            return if (newestNonOptimistic.role == MessageRole.ASSISTANT) newestNonOptimistic.id else null
        }

    val contextualPromptChips: List<String>
        get() {
            val mode = conversation?.studyMode ?: StudyMode.QA
            return when (mode) {
                StudyMode.SOCRATIC -> listOf(
                    "Hãy dẫn dắt tôi từng bước để hiểu khái niệm trọng tâm nhất",
                    "Tôi muốn tự suy luận nguyên lý cốt lõi của chương này",
                    "Đặt câu hỏi gợi mở về điểm dễ nhầm lẫn nhất trong tài liệu"
                )
                StudyMode.FEYNMAN -> listOf(
                    "Giải thích khái niệm khó nhất bằng ví dụ đời thường dễ hiểu",
                    "Tóm lược bản chất tài liệu như giảng cho người mới bắt đầu",
                    "Minh họa sự khác nhau giữa các thuật ngữ chính bằng ví dụ thực tế"
                )
                StudyMode.EXAM_DRILL -> listOf(
                    "Hãy hỏi tôi câu vấn đáp ôn thi đầu tiên",
                    "Kiểm tra khả năng phân biệt các khái niệm quan trọng nhất",
                    "Hỏi tôi một câu tình huống nâng cao từ tài liệu"
                )
                StudyMode.QA -> {
                    val readyCount = conversation?.readyDocuments?.size ?: 0
                    if (readyCount >= 2) {
                        listOf(
                            "So sánh điểm giống và khác nhau giữa các tài liệu",
                            "Tổng hợp bảng đối chiếu khái niệm chính",
                            "Những nội dung nào bổ sung cho nhau giữa các tài liệu này?"
                        )
                    } else {
                        listOf(
                            "Tóm tắt các khái niệm cốt lõi",
                            "Giải thích phần khó hiểu nhất trong tài liệu",
                            "Tạo 5 câu hỏi ôn tập trọng tâm"
                        )
                    }
                }
            }
        }
}

sealed interface ChatRoomEvent {
    data class ShowMessage(val message: String) : ChatRoomEvent
    data object NotifyConversationsChanged : ChatRoomEvent
    data object NavigateBackAfterDelete : ChatRoomEvent
}
