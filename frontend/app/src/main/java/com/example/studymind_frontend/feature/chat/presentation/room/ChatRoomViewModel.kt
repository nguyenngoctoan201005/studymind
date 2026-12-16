package com.example.studymind_frontend.feature.chat.presentation.room

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.example.studymind_frontend.core.common.ApiErrorCode
import com.example.studymind_frontend.core.common.AppError
import com.example.studymind_frontend.core.common.AppResult
import com.example.studymind_frontend.core.common.UiErrorMapper
import com.example.studymind_frontend.core.config.AppConfig
import com.example.studymind_frontend.feature.chat.domain.model.ChatMessage
import com.example.studymind_frontend.feature.chat.domain.model.ChatStreamEvent
import com.example.studymind_frontend.feature.chat.domain.model.MessageRole
import com.example.studymind_frontend.feature.chat.domain.model.MessageSource
import com.example.studymind_frontend.feature.chat.domain.model.StudyMode
import com.example.studymind_frontend.feature.chat.domain.repository.ChatRepository
import com.example.studymind_frontend.feature.chat.domain.validation.ChatValidation
import com.example.studymind_frontend.feature.chat.presentation.components.RenameConversationDialogState
import com.example.studymind_frontend.feature.document.domain.model.DocumentQuery
import com.example.studymind_frontend.feature.document.domain.model.DocumentStatus
import com.example.studymind_frontend.feature.document.domain.model.SubjectFilter
import com.example.studymind_frontend.feature.document.domain.repository.DocumentRepository
import com.example.studymind_frontend.feature.flashcard.domain.repository.FlashcardRepository
import com.example.studymind_frontend.feature.note.domain.repository.NoteRepository
import com.example.studymind_frontend.feature.subject.domain.repository.SubjectRepository
import com.example.studymind_frontend.ui.navigation.StudyMindRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class ChatRoomViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val chatRepository: ChatRepository,
    private val documentRepository: DocumentRepository,
    private val subjectRepository: SubjectRepository,
    private val flashcardRepository: FlashcardRepository,
    private val noteRepository: NoteRepository
) : ViewModel() {

    private val conversationId: String = runCatching {
        savedStateHandle.toRoute<StudyMindRoute.ChatRoom>().conversationId
    }.getOrElse {
        savedStateHandle.get<String>("conversationId").orEmpty()
    }

    private val _uiState = MutableStateFlow(ChatRoomUiState(conversationId = conversationId))
    val uiState: StateFlow<ChatRoomUiState> = _uiState.asStateFlow()

    private val _events = Channel<ChatRoomEvent>(Channel.BUFFERED)
    val events: Flow<ChatRoomEvent> = _events.receiveAsFlow()

    private var scopeSearchJob: Job? = null
    private var activeStreamJob: Job? = null
    private var pendingStreamOptimisticId: String? = null
    private var pendingStreamQuestion: String? = null

    init {
        loadInitial()
    }

    fun loadInitial() {
        viewModelScope.launch {
            _uiState.update { it.copy(isInitialLoading = true, initialError = null) }
            coroutineScope {
                val detailDeferred = async { chatRepository.getConversationDetail(conversationId) }
                val messagesDeferred = async { chatRepository.getMessagesPage(conversationId, page = 0, size = PAGE_SIZE) }

                val detailResult = detailDeferred.await()
                val messagesResult = messagesDeferred.await()

                when {
                    detailResult is AppResult.Error -> {
                        _uiState.update {
                            it.copy(
                                isInitialLoading = false,
                                initialError = UiErrorMapper.map(detailResult.error).message
                            )
                        }
                    }
                    messagesResult is AppResult.Error -> {
                        _uiState.update {
                            it.copy(
                                isInitialLoading = false,
                                conversation = (detailResult as AppResult.Success).data,
                                initialError = UiErrorMapper.map(messagesResult.error).message
                            )
                        }
                    }
                    else -> {
                        val conv = (detailResult as AppResult.Success).data
                        val page = (messagesResult as AppResult.Success).data
                        _uiState.update {
                            it.copy(
                                isInitialLoading = false,
                                initialError = null,
                                conversation = conv,
                                messages = page.messages.sortedByDescending { m -> m.messageOrder },
                                nextOlderPage = 1,
                                hasMoreOlderMessages = !page.isLast
                            )
                        }
                    }
                }
            }
        }
    }

    fun loadOlderMessages() {
        val state = _uiState.value
        if (state.isLoadingOlderMessages || !state.hasMoreOlderMessages || state.isInitialLoading) return

        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingOlderMessages = true) }
            when (val result = chatRepository.getMessagesPage(conversationId, page = state.nextOlderPage, size = PAGE_SIZE)) {
                is AppResult.Success -> {
                    val page = result.data
                    _uiState.update { current ->
                        val merged = mergeNewestFirst(current.messages, page.messages)
                        current.copy(
                            messages = merged,
                            nextOlderPage = current.nextOlderPage + 1,
                            hasMoreOlderMessages = !page.isLast,
                            isLoadingOlderMessages = false
                        )
                    }
                }
                is AppResult.Error -> {
                    _uiState.update { it.copy(isLoadingOlderMessages = false) }
                    _events.send(ChatRoomEvent.ShowMessage(UiErrorMapper.map(result.error).message))
                }
            }
        }
    }

    fun onComposerTextChange(value: String) {
        if (value.length > ChatValidation.MAX_QUESTION_LENGTH) return
        _uiState.update {
            it.copy(
                composerText = value,
                inlineBannerError = null,
                isIndeterminateTimeoutBanner = false
            )
        }
    }

    fun onDismissInlineError() {
        _uiState.update { it.copy(inlineBannerError = null, isIndeterminateTimeoutBanner = false) }
    }

    fun onPromptChipClick(prompt: String) {
        if (_uiState.value.isGenerating || !_uiState.value.hasReadyDocument) return
        _uiState.update { it.copy(composerText = prompt) }
        onSendMessage()
    }

    fun onSendMessage() {
        val state = _uiState.value
        if (state.isGenerating || !state.hasReadyDocument) return

        val question = state.composerText.trim()
        val validationError = ChatValidation.validateQuestion(question)
        if (validationError != null) {
            _uiState.update { it.copy(inlineBannerError = validationError) }
            return
        }

        val previousMaxOrder = state.messages.filterNot { it.isOptimistic }.maxOfOrNull { it.messageOrder } ?: 0
        val optimisticId = "optimistic_${System.currentTimeMillis()}"
        val optimisticUserMsg = ChatMessage(
            id = optimisticId,
            conversationId = conversationId,
            role = MessageRole.USER,
            content = question,
            messageOrder = previousMaxOrder + 1,
            modelName = null,
            sources = emptyList(),
            createdAt = "",
            isOptimistic = true
        )

        pendingStreamOptimisticId = optimisticId
        pendingStreamQuestion = question

        activeStreamJob?.cancel()
        activeStreamJob = viewModelScope.launch {
            _uiState.update { current ->
                current.copy(
                    composerText = "",
                    isSending = true,
                    streamingStatusMessage = "Đang tìm đoạn tài liệu liên quan...",
                    streamingText = "",
                    streamingSources = emptyList(),
                    inlineBannerError = null,
                    isIndeterminateTimeoutBanner = false,
                    messages = listOf(optimisticUserMsg) + current.messages
                )
            }

            val accumulated = StringBuilder()
            var lastUiFlushMs = 0L

            chatRepository.sendMessageStream(conversationId, question).collect { event ->
                when (event) {
                    is ChatStreamEvent.Status -> {
                        _uiState.update { it.copy(streamingStatusMessage = event.message) }
                    }

                    is ChatStreamEvent.Sources -> {
                        _uiState.update { it.copy(streamingSources = event.sources) }
                    }

                    is ChatStreamEvent.Delta -> {
                        accumulated.append(event.text)
                        val now = System.currentTimeMillis()
                        if (lastUiFlushMs == 0L || now - lastUiFlushMs >= STREAM_UI_THROTTLE_MS) {
                            lastUiFlushMs = now
                            val snapshot = accumulated.toString()
                            _uiState.update {
                                it.copy(
                                    streamingText = snapshot,
                                    streamingStatusMessage = null
                                )
                            }
                        }
                    }

                    is ChatStreamEvent.Done -> {
                        pendingStreamOptimisticId = null
                        pendingStreamQuestion = null
                        val assistantMsg = event.message
                        val finalizedUserMsg = optimisticUserMsg.copy(
                            id = "user_order_${(assistantMsg.messageOrder - 1).coerceAtLeast(1)}",
                            messageOrder = (assistantMsg.messageOrder - 1).coerceAtLeast(1),
                            isOptimistic = false
                        )
                        _uiState.update { current ->
                            val withoutOptimistic = current.messages.filterNot { it.id == optimisticId }
                            val updated = mergeNewestFirst(
                                listOf(assistantMsg, finalizedUserMsg),
                                withoutOptimistic
                            )
                            current.copy(
                                isSending = false,
                                streamingStatusMessage = null,
                                streamingText = "",
                                streamingSources = emptyList(),
                                messages = updated,
                                conversation = current.conversation?.copy(
                                    messageCount = current.conversation.messageCount + 2
                                )
                            )
                        }
                        _events.send(ChatRoomEvent.NotifyConversationsChanged)
                    }

                    is ChatStreamEvent.Error -> {
                        pendingStreamOptimisticId = null
                        pendingStreamQuestion = null
                        val error = event.error
                        if (error is AppError.Timeout && error.isIndeterminateState) {
                            _uiState.update {
                                it.copy(
                                    streamingStatusMessage = null,
                                    streamingText = "",
                                    streamingSources = emptyList()
                                )
                            }
                            reconcileAfterSendTimeout(
                                optimisticId = optimisticId,
                                submittedQuestion = question,
                                previousMaxOrder = previousMaxOrder
                            )
                        } else {
                            // Preserve user's typed question on failure
                            _uiState.update { current ->
                                current.copy(
                                    isSending = false,
                                    streamingStatusMessage = null,
                                    streamingText = "",
                                    streamingSources = emptyList(),
                                    composerText = question,
                                    messages = current.messages.filterNot { it.id == optimisticId },
                                    inlineBannerError = UiErrorMapper.map(error).message,
                                    isIndeterminateTimeoutBanner = false
                                )
                            }
                            val apiError = error as? AppError.Api
                            if (apiError?.errorCode == ApiErrorCode.CONVERSATION_DOCUMENT_UNAVAILABLE) {
                                refreshConversationMetadata()
                            }
                        }
                    }
                }
            }
        }
    }

    fun onCancelStreaming() {
        val job = activeStreamJob ?: return
        if (!job.isActive) return
        job.cancel()
        activeStreamJob = null
        val optId = pendingStreamOptimisticId
        val restoreQuestion = pendingStreamQuestion
        pendingStreamOptimisticId = null
        pendingStreamQuestion = null

        _uiState.update { current ->
            current.copy(
                isSending = false,
                streamingStatusMessage = null,
                streamingText = "",
                streamingSources = emptyList(),
                composerText = restoreQuestion ?: current.composerText,
                messages = if (optId != null) current.messages.filterNot { it.id == optId } else current.messages
            )
        }
        viewModelScope.launch {
            _events.send(ChatRoomEvent.ShowMessage("Đã dừng tạo câu trả lời."))
        }
    }

    private suspend fun reconcileAfterSendTimeout(
        optimisticId: String,
        submittedQuestion: String,
        previousMaxOrder: Int
    ) {
        when (val synced = chatRepository.getMessagesPage(conversationId, page = 0, size = 5)) {
            is AppResult.Success -> {
                val latest = synced.data.messages
                val hasNewPersistedAssistant = latest.any {
                    it.role == MessageRole.ASSISTANT && it.messageOrder > previousMaxOrder
                }
                if (hasNewPersistedAssistant) {
                    _uiState.update { current ->
                        val withoutOptimistic = current.messages.filterNot { it.id == optimisticId }
                        current.copy(
                            isSending = false,
                            messages = mergeNewestFirst(latest, withoutOptimistic),
                            inlineBannerError = null,
                            isIndeterminateTimeoutBanner = false
                        )
                    }
                    _events.send(ChatRoomEvent.NotifyConversationsChanged)
                    _events.send(ChatRoomEvent.ShowMessage("Đã đồng bộ câu trả lời mới từ máy chủ."))
                    return
                }
            }
            is AppResult.Error -> Unit
        }

        // Not persisted yet: remove thinking/optimistic bubble, restore question so user can manually retry
        _uiState.update { current ->
            current.copy(
                isSending = false,
                composerText = submittedQuestion,
                messages = current.messages.filterNot { it.id == optimisticId },
                inlineBannerError = "Quá thời gian chờ phản hồi và chưa thấy câu trả lời được lưu. Yêu cầu cũ có thể vẫn đang xử lý — hãy kiểm tra lại hoặc gửi lại thủ công.",
                isIndeterminateTimeoutBanner = true
            )
        }
    }

    fun onRegenerateMessage(message: ChatMessage) {
        val state = _uiState.value
        if (state.isGenerating || !state.hasReadyDocument) return
        if (message.id != state.regenerableAssistantMessageId) return

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    regeneratingMessageId = message.id,
                    inlineBannerError = null,
                    isIndeterminateTimeoutBanner = false
                )
            }

            when (val result = chatRepository.regenerateMessage(message.id)) {
                is AppResult.Success -> {
                    val regenerated = result.data
                    _uiState.update { current ->
                        val nextList = current.messages.map { item ->
                            if (item.id == message.id || item.messageOrder == regenerated.messageOrder) regenerated else item
                        }
                        current.copy(
                            regeneratingMessageId = null,
                            messages = nextList.sortedByDescending { it.messageOrder }
                        )
                    }
                    _events.send(ChatRoomEvent.NotifyConversationsChanged)
                }

                is AppResult.Error -> {
                    val error = result.error
                    if (error is AppError.Timeout && error.isIndeterminateState) {
                        reconcileAfterRegenerateTimeout(message)
                    } else {
                        _uiState.update {
                            it.copy(
                                regeneratingMessageId = null,
                                inlineBannerError = UiErrorMapper.map(error).message,
                                isIndeterminateTimeoutBanner = false
                            )
                        }
                    }
                }
            }
        }
    }

    private suspend fun reconcileAfterRegenerateTimeout(original: ChatMessage) {
        when (val synced = chatRepository.getMessagesPage(conversationId, page = 0, size = 5)) {
            is AppResult.Success -> {
                val latestMatch = synced.data.messages.firstOrNull {
                    it.role == MessageRole.ASSISTANT && it.messageOrder == original.messageOrder
                }
                if (latestMatch != null && (latestMatch.id != original.id || latestMatch.content != original.content)) {
                    _uiState.update { current ->
                        val withoutOld = current.messages.filterNot { it.id == original.id }
                        current.copy(
                            regeneratingMessageId = null,
                            messages = mergeNewestFirst(listOf(latestMatch), withoutOld),
                            inlineBannerError = null,
                            isIndeterminateTimeoutBanner = false
                        )
                    }
                    _events.send(ChatRoomEvent.ShowMessage("Đã đồng bộ câu trả lời mới từ máy chủ."))
                    return
                }
            }
            is AppResult.Error -> Unit
        }

        _uiState.update {
            it.copy(
                regeneratingMessageId = null,
                inlineBannerError = "Quá thời gian chờ tạo lại câu trả lời. Bạn có thể kiểm tra lại hoặc bấm Tạo lại thủ công.",
                isIndeterminateTimeoutBanner = true
            )
        }
    }

    // --- BS06: Manage Conversation Document Scope (1..10 READY) ---

    fun onOpenManageScopeSheet() {
        val state = _uiState.value
        if (state.isGenerating) return

        val initialReadyIds = state.conversation?.documents
            ?.filter { it.status == DocumentStatus.READY }
            ?.map { it.id }
            .orEmpty()

        _uiState.update {
            it.copy(
                manageScopeSheet = ManageScopeSheetState(
                    selectedDocumentIds = initialReadyIds,
                    isLoading = true
                )
            )
        }
        loadScopePickerData()
    }

    fun onDismissManageScopeSheet() {
        if (_uiState.value.manageScopeSheet?.isSaving == true) return
        _uiState.update { it.copy(manageScopeSheet = null) }
    }

    fun onScopeSearchQueryChange(query: String) {
        _uiState.update { state ->
            state.copy(manageScopeSheet = state.manageScopeSheet?.copy(searchQuery = query))
        }
        scopeSearchJob?.cancel()
        scopeSearchJob = viewModelScope.launch {
            if (query.isNotBlank()) delay(AppConfig.SEARCH_DEBOUNCE_MS)
            loadScopePickerDocuments()
        }
    }

    fun onScopeSubjectFilterChange(filter: SubjectFilter) {
        _uiState.update { state ->
            state.copy(manageScopeSheet = state.manageScopeSheet?.copy(subjectFilter = filter))
        }
        loadScopePickerDocuments()
    }

    fun onToggleScopeDocument(documentId: String) {
        _uiState.update { state ->
            val sheet = state.manageScopeSheet ?: return@update state
            val current = sheet.selectedDocumentIds
            val next = if (documentId in current) {
                current - documentId
            } else if (current.size < ChatValidation.MAX_DOCUMENTS_PER_CONVERSATION) {
                current + documentId
            } else {
                current
            }
            state.copy(manageScopeSheet = sheet.copy(selectedDocumentIds = next, saveError = null))
        }
    }

    fun loadScopePickerData() {
        viewModelScope.launch {
            coroutineScope {
                val subjectsDeferred = async { subjectRepository.getAllSubjects() }
                val linkedDeferred = async { chatRepository.getConversationDocuments(conversationId) }
                val docsDeferred = async {
                    val sheet = _uiState.value.manageScopeSheet
                    documentRepository.getDocumentsForPicker(
                        DocumentQuery(
                            keyword = sheet?.searchQuery.orEmpty(),
                            subjectFilter = sheet?.subjectFilter ?: SubjectFilter.All
                        )
                    )
                }

                val subjectsRes = subjectsDeferred.await()
                val linkedRes = linkedDeferred.await()
                val docsRes = docsDeferred.await()

                _uiState.update { state ->
                    val sheet = state.manageScopeSheet ?: return@update state
                    val syncedSelected = if (linkedRes is AppResult.Success) {
                        linkedRes.data.filter { it.status == DocumentStatus.READY }.map { it.id }
                    } else {
                        sheet.selectedDocumentIds
                    }
                    state.copy(
                        manageScopeSheet = sheet.copy(
                            subjects = (subjectsRes as? AppResult.Success)?.data ?: sheet.subjects,
                            selectedDocumentIds = syncedSelected,
                            documents = (docsRes as? AppResult.Success)?.data ?: sheet.documents,
                            isLoading = false,
                            loadError = (docsRes as? AppResult.Error)?.let { UiErrorMapper.map(it.error).message }
                        )
                    )
                }
            }
        }
    }

    private fun loadScopePickerDocuments() {
        viewModelScope.launch {
            val sheet = _uiState.value.manageScopeSheet ?: return@launch
            _uiState.update { it.copy(manageScopeSheet = sheet.copy(isLoading = true, loadError = null)) }
            val result = documentRepository.getDocumentsForPicker(
                DocumentQuery(
                    keyword = sheet.searchQuery,
                    subjectFilter = sheet.subjectFilter
                )
            )
            when (result) {
                is AppResult.Success -> _uiState.update { state ->
                    state.copy(
                        manageScopeSheet = state.manageScopeSheet?.copy(
                            documents = result.data,
                            isLoading = false,
                            loadError = null
                        )
                    )
                }
                is AppResult.Error -> _uiState.update { state ->
                    state.copy(
                        manageScopeSheet = state.manageScopeSheet?.copy(
                            isLoading = false,
                            loadError = UiErrorMapper.map(result.error).message
                        )
                    )
                }
            }
        }
    }

    fun onConfirmSaveScope() {
        val sheet = _uiState.value.manageScopeSheet ?: return
        if (sheet.isSaving || _uiState.value.isGenerating) return

        val err = ChatValidation.validateSelectedDocumentIds(sheet.selectedDocumentIds)
        if (err != null) {
            _uiState.update { it.copy(manageScopeSheet = sheet.copy(saveError = err)) }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(manageScopeSheet = sheet.copy(isSaving = true, saveError = null)) }
            when (val res = chatRepository.updateConversationDocuments(conversationId, sheet.selectedDocumentIds)) {
                is AppResult.Success -> {
                    _uiState.update { state ->
                        state.copy(
                            manageScopeSheet = null,
                            conversation = state.conversation?.copy(documents = res.data)
                        )
                    }
                    _events.send(ChatRoomEvent.NotifyConversationsChanged)
                    _events.send(ChatRoomEvent.ShowMessage("Đã cập nhật phạm vi tài liệu (${res.data.size} tài liệu)."))
                }
                is AppResult.Error -> {
                    _uiState.update { state ->
                        state.copy(
                            manageScopeSheet = state.manageScopeSheet?.copy(
                                isSaving = false,
                                saveError = UiErrorMapper.map(res.error).message
                            )
                        )
                    }
                }
            }
        }
    }

    // --- BS07: Citation Preview Sheet ---

    fun onSourceClick(messageId: String, source: MessageSource) {
        _uiState.update { it.copy(previewingSource = source) }
        if (source.excerpt.isBlank()) {
            viewModelScope.launch {
                val res = chatRepository.getMessageSources(messageId)
                if (res is AppResult.Success) {
                    val hydrated = res.data.firstOrNull { it.id == source.id }
                    if (hydrated != null) {
                        _uiState.update { state ->
                            if (state.previewingSource?.id == source.id) {
                                state.copy(previewingSource = hydrated)
                            } else {
                                state
                            }
                        }
                    }
                }
            }
        }
    }

    fun onDismissCitationSheet() {
        _uiState.update { it.copy(previewingSource = null) }
    }

    // --- StudyMode Switcher & Create Flashcard from Message ---

    fun onOpenStudyModeSheet() {
        if (_uiState.value.isGenerating) return
        _uiState.update { it.copy(showStudyModeSheet = true) }
    }

    fun onDismissStudyModeSheet() {
        if (_uiState.value.isUpdatingStudyMode) return
        _uiState.update { it.copy(showStudyModeSheet = false) }
    }

    fun onSelectStudyMode(mode: StudyMode) {
        val current = _uiState.value.conversation ?: return
        if (current.studyMode == mode) {
            _uiState.update { it.copy(showStudyModeSheet = false) }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isUpdatingStudyMode = true) }
            when (val res = chatRepository.updateStudyMode(conversationId, mode)) {
                is AppResult.Success -> {
                    _uiState.update {
                        it.copy(
                            conversation = res.data,
                            isUpdatingStudyMode = false,
                            showStudyModeSheet = false
                        )
                    }
                    _events.send(ChatRoomEvent.NotifyConversationsChanged)
                    _events.send(ChatRoomEvent.ShowMessage("Đã chuyển sang chế độ ${mode.label}."))
                }
                is AppResult.Error -> {
                    _uiState.update { it.copy(isUpdatingStudyMode = false, showStudyModeSheet = false) }
                    _events.send(ChatRoomEvent.ShowMessage(UiErrorMapper.map(res.error).message))
                }
            }
        }
    }

    fun onCreateFlashcardFromMessage(message: ChatMessage) {
        if (_uiState.value.creatingFlashcardMessageId != null || !message.canCreateFlashcard) return
        viewModelScope.launch {
            _uiState.update { it.copy(creatingFlashcardMessageId = message.id) }
            when (val res = flashcardRepository.createFromMessage(message.id)) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(creatingFlashcardMessageId = null) }
                    val count = res.data.createdCards.size
                    _events.send(
                        ChatRoomEvent.ShowMessage("Đã tạo $count thẻ Flashcard vào bộ \"${res.data.deckTitle}\".")
                    )
                }
                is AppResult.Error -> {
                    _uiState.update { it.copy(creatingFlashcardMessageId = null) }
                    _events.send(ChatRoomEvent.ShowMessage(UiErrorMapper.map(res.error).message))
                }
            }
        }
    }

    fun onSaveNoteFromMessage(message: ChatMessage) {
        if (_uiState.value.savingNoteMessageId != null || !message.canSaveAsNote) return
        viewModelScope.launch {
            _uiState.update { it.copy(savingNoteMessageId = message.id) }
            when (val res = noteRepository.createNoteFromMessage(message.id)) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(savingNoteMessageId = null) }
                    _events.send(ChatRoomEvent.ShowMessage("Đã lưu câu trả lời vào Sổ tay ghi chú."))
                }
                is AppResult.Error -> {
                    _uiState.update { it.copy(savingNoteMessageId = null) }
                    _events.send(ChatRoomEvent.ShowMessage(UiErrorMapper.map(res.error).message))
                }
            }
        }
    }

    // --- DG06: Rename Conversation ---

    fun onOpenRenameDialog() {
        val conv = _uiState.value.conversation ?: return
        _uiState.update {
            it.copy(renameDialog = RenameConversationDialogState(conv.id, conv.title))
        }
    }

    fun onDismissRenameDialog() {
        if (_uiState.value.renameDialog?.isSubmitting == true) return
        _uiState.update { it.copy(renameDialog = null) }
    }

    fun onRenameTitleChange(title: String) {
        _uiState.update { state ->
            state.copy(renameDialog = state.renameDialog?.copy(title = title, titleError = null, bannerError = null))
        }
    }

    fun onConfirmRename() {
        val dialog = _uiState.value.renameDialog ?: return
        if (dialog.isSubmitting) return
        val err = ChatValidation.validateTitle(dialog.title)
        if (err != null) {
            _uiState.update { it.copy(renameDialog = dialog.copy(titleError = err)) }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(renameDialog = dialog.copy(isSubmitting = true)) }
            when (val res = chatRepository.renameConversation(dialog.conversationId, dialog.title)) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(conversation = res.data, renameDialog = null) }
                    _events.send(ChatRoomEvent.NotifyConversationsChanged)
                    _events.send(ChatRoomEvent.ShowMessage("Đã đổi tên hội thoại."))
                }
                is AppResult.Error -> {
                    _uiState.update { state ->
                        state.copy(
                            renameDialog = state.renameDialog?.copy(
                                isSubmitting = false,
                                bannerError = UiErrorMapper.map(res.error).message
                            )
                        )
                    }
                }
            }
        }
    }

    // --- DG07: Delete Conversation (strictly blocked while generating per spec #9) ---

    fun onRequestDeleteConversation() {
        if (_uiState.value.isGenerating) return
        _uiState.update { it.copy(showDeleteDialog = true) }
    }

    fun onDismissDeleteDialog() {
        if (_uiState.value.isDeleting) return
        _uiState.update { it.copy(showDeleteDialog = false) }
    }

    fun onConfirmDeleteConversation() {
        if (_uiState.value.isGenerating || _uiState.value.isDeleting) return
        viewModelScope.launch {
            _uiState.update { it.copy(isDeleting = true) }
            when (val res = chatRepository.deleteConversation(conversationId)) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(showDeleteDialog = false, isDeleting = false) }
                    _events.send(ChatRoomEvent.NotifyConversationsChanged)
                    _events.send(ChatRoomEvent.ShowMessage("Đã xóa cuộc hội thoại."))
                    _events.send(ChatRoomEvent.NavigateBackAfterDelete)
                }
                is AppResult.Error -> {
                    _uiState.update { it.copy(showDeleteDialog = false, isDeleting = false) }
                    _events.send(ChatRoomEvent.ShowMessage(UiErrorMapper.map(res.error).message))
                }
            }
        }
    }

    private fun refreshConversationMetadata() {
        viewModelScope.launch {
            val res = chatRepository.getConversationDetail(conversationId)
            if (res is AppResult.Success) {
                _uiState.update { it.copy(conversation = res.data) }
            }
        }
    }

    private fun mergeNewestFirst(
        primary: List<ChatMessage>,
        secondary: List<ChatMessage>
    ): List<ChatMessage> {
        val byKey = LinkedHashMap<String, ChatMessage>()
        primary.forEach { byKey[it.id] = it }
        secondary.forEach { msg ->
            if (!byKey.containsKey(msg.id) && byKey.values.none { !it.isOptimistic && it.messageOrder == msg.messageOrder }) {
                byKey[msg.id] = msg
            }
        }
        return byKey.values.sortedByDescending { it.messageOrder }
    }

    companion object {
        private const val PAGE_SIZE = 20
        private const val STREAM_UI_THROTTLE_MS = 45L
    }
}
