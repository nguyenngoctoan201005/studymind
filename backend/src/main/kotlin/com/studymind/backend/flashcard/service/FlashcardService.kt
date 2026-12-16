package com.studymind.backend.flashcard.service

import com.studymind.backend.ai.rag.RagService
import com.studymind.backend.ai.vectorstore.VectorStoreService
import com.studymind.backend.analytics.service.StudyAnalyticsService
import com.studymind.backend.chat.enums.MessageRole
import com.studymind.backend.chat.repository.ChatMessageRepository
import com.studymind.backend.chat.repository.MessageSourceRepository
import com.studymind.backend.common.exception.BusinessException
import com.studymind.backend.common.exception.ErrorCode
import com.studymind.backend.common.response.PageResponse
import com.studymind.backend.document.entity.Document
import com.studymind.backend.document.enums.DocumentStatus
import com.studymind.backend.document.repository.DocumentRepository
import com.studymind.backend.flashcard.dto.CreateFlashcardDeckRequest
import com.studymind.backend.flashcard.dto.CreateFlashcardRequest
import com.studymind.backend.flashcard.dto.CreateFlashcardsFromMessageRequest
import com.studymind.backend.flashcard.dto.CreateFromMessageResponse
import com.studymind.backend.flashcard.dto.DueFlashcardsResponse
import com.studymind.backend.flashcard.dto.FlashcardDeckDetailResponse
import com.studymind.backend.flashcard.dto.FlashcardDeckSummaryResponse
import com.studymind.backend.flashcard.dto.FlashcardResponse
import com.studymind.backend.flashcard.dto.GenerateFlashcardDeckRequest
import com.studymind.backend.flashcard.dto.ReviewFlashcardRequest
import com.studymind.backend.flashcard.dto.UpdateFlashcardDeckRequest
import com.studymind.backend.flashcard.dto.UpdateFlashcardRequest
import com.studymind.backend.flashcard.entity.Flashcard
import com.studymind.backend.flashcard.entity.FlashcardDeck
import com.studymind.backend.flashcard.entity.FlashcardReviewLog
import com.studymind.backend.flashcard.repository.FlashcardDeckRepository
import com.studymind.backend.flashcard.repository.FlashcardRepository
import com.studymind.backend.flashcard.repository.FlashcardReviewLogRepository
import com.studymind.backend.quiz.service.SourceChunkItem
import com.studymind.backend.subject.entity.Subject
import com.studymind.backend.subject.repository.SubjectRepository
import com.studymind.backend.user.repository.UserRepository
import org.slf4j.LoggerFactory
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Sort
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.util.UUID

@Service
class FlashcardService(
    private val deckRepository: FlashcardDeckRepository,
    private val cardRepository: FlashcardRepository,
    private val reviewLogRepository: FlashcardReviewLogRepository,
    private val documentRepository: DocumentRepository,
    private val subjectRepository: SubjectRepository,
    private val userRepository: UserRepository,
    private val chatMessageRepository: ChatMessageRepository,
    private val messageSourceRepository: MessageSourceRepository,
    private val vectorStoreService: VectorStoreService,
    private val flashcardGenerationService: FlashcardGenerationService,
    private val sm2Scheduler: Sm2Scheduler,
    private val studyAnalyticsService: StudyAnalyticsService
) {
    private val log = LoggerFactory.getLogger(FlashcardService::class.java)

    @Transactional
    fun createDeck(userId: UUID, request: CreateFlashcardDeckRequest): FlashcardDeckDetailResponse {
        val doc = request.documentId?.let {
            documentRepository.findDetailByIdAndUserId(it, userId)
                ?: throw BusinessException(ErrorCode.DOCUMENT_NOT_FOUND)
        }
        val subject = request.subjectId?.let {
            subjectRepository.findByIdAndUser_Id(it, userId)
                ?: throw BusinessException(ErrorCode.SUBJECT_NOT_FOUND)
        } ?: doc?.subject

        val deck = deckRepository.saveAndFlush(
            FlashcardDeck(
                user = userRepository.getReferenceById(userId),
                subject = subject,
                document = doc,
                title = request.title.trim(),
                description = request.description?.trim()?.ifEmpty { null }
            )
        )
        return toDeckDetailResponse(deck, subject?.name, doc?.title, emptyList(), Instant.now())
    }

    fun generateDeck(userId: UUID, request: GenerateFlashcardDeckRequest): FlashcardDeckDetailResponse {
        if (request.documentId == null && request.subjectId == null) {
            throw BusinessException(
                errorCode = ErrorCode.VALIDATION_ERROR,
                message = "Validation failed",
                fieldErrors = mapOf("documentId" to "Either documentId or subjectId must be provided")
            )
        }
        if (request.pageFrom != null && request.pageTo != null && request.pageFrom > request.pageTo) {
            throw BusinessException(
                errorCode = ErrorCode.VALIDATION_ERROR,
                message = "Validation failed",
                fieldErrors = mapOf("pageTo" to "pageTo must be greater than or equal to pageFrom")
            )
        }

        val resolved = resolveGenerationScope(userId, request)
        val sourceChunks = loadSourceChunks(userId, resolved.documents, request.pageFrom, request.pageTo)
        if (sourceChunks.isEmpty()) {
            throw BusinessException(ErrorCode.FLASHCARD_SOURCE_EMPTY)
        }

        val generated = flashcardGenerationService.generateDeckFromChunks(
            scopeLabel = resolved.scopeLabel,
            sourceChunks = sourceChunks,
            cardCount = request.cardCount
        )

        val finalTitle = request.title?.trim()?.takeIf { it.isNotEmpty() }
            ?: generated.suggestedTitle
            ?: "Flashcards: ${resolved.scopeLabel}".take(255)

        return saveGeneratedDeck(
            userId = userId,
            subject = resolved.subject,
            document = resolved.primaryDocument,
            title = finalTitle,
            description = generated.suggestedDescription,
            drafts = generated.cards
        )
    }

    @Transactional
    fun saveGeneratedDeck(
        userId: UUID,
        subject: Subject?,
        document: Document?,
        title: String,
        description: String?,
        drafts: List<GeneratedFlashcardDraft>
    ): FlashcardDeckDetailResponse {
        val now = Instant.now()
        val deck = deckRepository.saveAndFlush(
            FlashcardDeck(
                user = userRepository.getReferenceById(userId),
                subject = subject?.id?.let { subjectRepository.getReferenceById(it) },
                document = document?.id?.let { documentRepository.getReferenceById(it) },
                title = title.take(255),
                description = description
            )
        )

        val savedCards = drafts.map { draft ->
            cardRepository.save(
                Flashcard(
                    deck = deck,
                    frontText = draft.frontText,
                    backText = draft.backText,
                    hint = draft.hint,
                    sourceDocument = draft.sourceDocumentId?.let { documentRepository.getReferenceById(it) },
                    sourceDocumentName = draft.sourceDocumentName,
                    sourcePageNumber = draft.sourcePageNumber,
                    nextReviewAt = now
                )
            )
        }
        cardRepository.flush()

        log.info("Generated flashcard deck id={} userId={} cards={}", deck.id, userId, savedCards.size)
        return toDeckDetailResponse(deck, subject?.name, document?.title, savedCards, now)
    }

    fun createCardsFromMessage(
        userId: UUID,
        request: CreateFlashcardsFromMessageRequest
    ): CreateFromMessageResponse {
        val msgContext = loadMessageContextForFlashcards(userId, request)
        val drafts = flashcardGenerationService.generateFromChatMessage(
            question = msgContext.precedingQuestion,
            assistantAnswer = msgContext.assistantAnswer,
            primarySourceDocId = msgContext.primaryDocId,
            primarySourceDocName = msgContext.primaryDocName,
            primarySourcePage = msgContext.primaryPageNumber,
            maxCards = request.maxCards
        )
        return persistMessageFlashcards(userId, request.deckId, msgContext, drafts)
    }

    internal data class MessageFlashcardContext(
        val messageId: UUID,
        val sessionTitle: String,
        val precedingQuestion: String?,
        val assistantAnswer: String,
        val primaryDocId: UUID?,
        val primaryDocName: String?,
        val primaryPageNumber: Int?
    )

    @Transactional(readOnly = true)
    internal fun loadMessageContextForFlashcards(
        userId: UUID,
        request: CreateFlashcardsFromMessageRequest
    ): MessageFlashcardContext {
        val message = chatMessageRepository.findByIdAndUserId(request.messageId, userId)
            ?: throw BusinessException(ErrorCode.CHAT_MESSAGE_NOT_FOUND)
        if (message.role != MessageRole.ASSISTANT) {
            throw BusinessException(
                errorCode = ErrorCode.VALIDATION_ERROR,
                message = "Flashcards can only be generated from ASSISTANT messages"
            )
        }

        if (request.deckId != null && deckRepository.findByIdAndUser_Id(request.deckId, userId) == null) {
            throw BusinessException(ErrorCode.FLASHCARD_DECK_NOT_FOUND)
        }

        val sessionId = requireNotNull(message.session.id)
        val precedingUser = chatMessageRepository
            .findFirstBySession_IdAndRoleAndMessageOrderLessThanOrderByMessageOrderDesc(
                sessionId = sessionId,
                role = MessageRole.USER,
                messageOrder = message.messageOrder
            )

        val sources = messageSourceRepository.findAllByMessage_IdOrderBySourceOrderAsc(request.messageId)
        if (sources.isEmpty() || RagService.isInsufficientContextAnswer(message.content)) {
            throw BusinessException(
                errorCode = ErrorCode.FLASHCARD_SOURCE_EMPTY,
                message = "Cannot create flashcards from an answer that is not grounded in the document"
            )
        }
        val firstSource = sources.firstOrNull()

        return MessageFlashcardContext(
            messageId = request.messageId,
            sessionTitle = message.session.title,
            precedingQuestion = precedingUser?.content,
            assistantAnswer = message.content,
            primaryDocId = firstSource?.document?.id,
            primaryDocName = firstSource?.documentName,
            primaryPageNumber = firstSource?.pageNumber
        )
    }

    @Transactional
    internal fun persistMessageFlashcards(
        userId: UUID,
        requestedDeckId: UUID?,
        ctx: MessageFlashcardContext,
        drafts: List<GeneratedFlashcardDraft>
    ): CreateFromMessageResponse {
        val now = Instant.now()
        val deck = if (requestedDeckId != null) {
            deckRepository.findByIdAndUser_Id(requestedDeckId, userId)
                ?: throw BusinessException(ErrorCode.FLASHCARD_DECK_NOT_FOUND)
        } else {
            val existingForDoc = ctx.primaryDocId?.let {
                deckRepository.findFirstByUser_IdAndDocument_IdOrderByUpdatedAtDesc(userId, it)
            }
            existingForDoc ?: run {
                val doc = ctx.primaryDocId?.let { documentRepository.findDetailByIdAndUserId(it, userId) }
                deckRepository.saveAndFlush(
                    FlashcardDeck(
                        user = userRepository.getReferenceById(userId),
                        subject = doc?.subject,
                        document = doc,
                        title = "Thẻ từ: ${doc?.title ?: ctx.sessionTitle}".take(255),
                        description = "Các thẻ ghi nhớ được lưu từ phòng hỏi đáp AI."
                    )
                )
            }
        }

        val messageRef = chatMessageRepository.getReferenceById(ctx.messageId)
        val savedCards = drafts.map { draft ->
            cardRepository.save(
                Flashcard(
                    deck = deck,
                    frontText = draft.frontText,
                    backText = draft.backText,
                    hint = draft.hint,
                    sourceDocument = draft.sourceDocumentId?.let { documentRepository.getReferenceById(it) },
                    sourceDocumentName = draft.sourceDocumentName,
                    sourcePageNumber = draft.sourcePageNumber,
                    sourceMessage = messageRef,
                    nextReviewAt = now
                )
            )
        }
        cardRepository.flush()

        deck.updatedAt = now
        deckRepository.saveAndFlush(deck)

        return CreateFromMessageResponse(
            deckId = requireNotNull(deck.id),
            deckTitle = deck.title,
            createdCards = savedCards.map { toCardResponse(it, deck.title, now) }
        )
    }

    @Transactional(readOnly = true)
    fun listDecks(
        userId: UUID,
        documentId: UUID? = null,
        subjectId: UUID? = null,
        page: Int = 0,
        size: Int = 20
    ): PageResponse<FlashcardDeckSummaryResponse> {
        if (page < 0 || size !in 1..MAX_PAGE_SIZE) {
            throw BusinessException(ErrorCode.INVALID_PAGINATION)
        }
        val now = Instant.now()
        val pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "updatedAt"))
        val deckPage = deckRepository.searchUserDecks(userId, documentId, subjectId, pageable)

        val deckIds = deckPage.content.mapNotNull { it.id }
        val statsByDeckId = if (deckIds.isEmpty()) {
            emptyMap()
        } else {
            cardRepository.countStatsByDeckIds(deckIds, now).associateBy { it.getDeckId() }
        }

        val mapped = deckPage.map { deck ->
            val did = requireNotNull(deck.id)
            val stats = statsByDeckId[did]
            FlashcardDeckSummaryResponse(
                id = did,
                title = deck.title,
                description = deck.description,
                subjectId = deck.subject?.id,
                subjectName = deck.subject?.name,
                documentId = deck.document?.id,
                documentTitle = deck.document?.title,
                totalCards = stats?.getTotalCards() ?: 0L,
                dueCards = stats?.getDueCards() ?: 0L,
                masteredCards = stats?.getMasteredCards() ?: 0L,
                createdAt = deck.createdAt ?: now,
                updatedAt = deck.updatedAt ?: now
            )
        }
        return PageResponse.from(mapped)
    }

    @Transactional(readOnly = true)
    fun getDeckDetail(userId: UUID, deckId: UUID): FlashcardDeckDetailResponse {
        val deck = deckRepository.findByIdAndUser_Id(deckId, userId)
            ?: throw BusinessException(ErrorCode.FLASHCARD_DECK_NOT_FOUND)
        val cards = cardRepository.findAllByDeckIdOrderByCreatedAtAsc(deckId)
        return toDeckDetailResponse(deck, deck.subject?.name, deck.document?.title, cards, Instant.now())
    }

    @Transactional
    fun updateDeck(userId: UUID, deckId: UUID, request: UpdateFlashcardDeckRequest): FlashcardDeckDetailResponse {
        val deck = deckRepository.findByIdAndUser_Id(deckId, userId)
            ?: throw BusinessException(ErrorCode.FLASHCARD_DECK_NOT_FOUND)
        if (request.title != null) {
            val cleaned = request.title.trim()
            if (cleaned.isEmpty()) {
                throw BusinessException(
                    errorCode = ErrorCode.VALIDATION_ERROR,
                    message = "Validation failed",
                    fieldErrors = mapOf("title" to "Title must not be blank")
                )
            }
            deck.title = cleaned
        }
        if (request.description != null) {
            deck.description = request.description.trim().ifEmpty { null }
        }
        deck.updatedAt = Instant.now()
        val saved = deckRepository.saveAndFlush(deck)
        val cards = cardRepository.findAllByDeckIdOrderByCreatedAtAsc(deckId)
        return toDeckDetailResponse(saved, saved.subject?.name, saved.document?.title, cards, Instant.now())
    }

    @Transactional
    fun deleteDeck(userId: UUID, deckId: UUID) {
        val deck = deckRepository.findByIdAndUser_Id(deckId, userId)
            ?: throw BusinessException(ErrorCode.FLASHCARD_DECK_NOT_FOUND)
        deckRepository.delete(deck)
        deckRepository.flush()
    }

    @Transactional
    fun addCard(userId: UUID, deckId: UUID, request: CreateFlashcardRequest): FlashcardResponse {
        val deck = deckRepository.findByIdAndUser_Id(deckId, userId)
            ?: throw BusinessException(ErrorCode.FLASHCARD_DECK_NOT_FOUND)
        val sourceDoc = request.sourceDocumentId?.let {
            documentRepository.findByIdAndUser_Id(it, userId)
                ?: throw BusinessException(ErrorCode.DOCUMENT_NOT_FOUND)
        } ?: deck.document
        val now = Instant.now()
        val saved = cardRepository.saveAndFlush(
            Flashcard(
                deck = deck,
                frontText = request.frontText.trim(),
                backText = request.backText.trim(),
                hint = request.hint?.trim()?.ifEmpty { null },
                sourceDocument = sourceDoc,
                sourceDocumentName = sourceDoc?.title,
                sourcePageNumber = request.sourcePageNumber,
                nextReviewAt = now
            )
        )
        deck.updatedAt = now
        deckRepository.saveAndFlush(deck)
        return toCardResponse(saved, deck.title, now)
    }

    @Transactional
    fun updateCard(userId: UUID, cardId: UUID, request: UpdateFlashcardRequest): FlashcardResponse {
        val card = cardRepository.findByIdAndUserId(cardId, userId)
            ?: throw BusinessException(ErrorCode.FLASHCARD_NOT_FOUND)
        if (request.frontText != null) {
            val cleaned = request.frontText.trim()
            if (cleaned.isEmpty()) {
                throw BusinessException(
                    errorCode = ErrorCode.VALIDATION_ERROR,
                    message = "Validation failed",
                    fieldErrors = mapOf("frontText" to "Front text must not be blank")
                )
            }
            card.frontText = cleaned
        }
        if (request.backText != null) {
            val cleaned = request.backText.trim()
            if (cleaned.isEmpty()) {
                throw BusinessException(
                    errorCode = ErrorCode.VALIDATION_ERROR,
                    message = "Validation failed",
                    fieldErrors = mapOf("backText" to "Back text must not be blank")
                )
            }
            card.backText = cleaned
        }
        if (request.hint != null) {
            card.hint = request.hint.trim().ifEmpty { null }
        }
        val saved = cardRepository.saveAndFlush(card)
        return toCardResponse(saved, card.deck.title, Instant.now())
    }

    @Transactional
    fun deleteCard(userId: UUID, cardId: UUID) {
        val card = cardRepository.findByIdAndUserId(cardId, userId)
            ?: throw BusinessException(ErrorCode.FLASHCARD_NOT_FOUND)
        cardRepository.delete(card)
        cardRepository.flush()
    }

    @Transactional(readOnly = true)
    fun getDueCards(
        userId: UUID,
        deckId: UUID? = null,
        subjectId: UUID? = null,
        documentId: UUID? = null,
        limit: Int = 30
    ): DueFlashcardsResponse {
        val now = Instant.now()
        val safeLimit = limit.coerceIn(1, 100)
        val totalDue = cardRepository.countDueCards(userId, now, deckId, subjectId, documentId)
        val cards = cardRepository.findDueCards(
            userId = userId,
            now = now,
            deckId = deckId,
            subjectId = subjectId,
            documentId = documentId,
            pageable = PageRequest.of(0, safeLimit)
        )
        return DueFlashcardsResponse(
            totalDueCount = totalDue,
            cards = cards.map { toCardResponse(it, it.deck.title, now) }
        )
    }

    @Transactional
    fun reviewCard(userId: UUID, cardId: UUID, request: ReviewFlashcardRequest): FlashcardResponse {
        val card = cardRepository.findByIdAndUserId(cardId, userId)
            ?: throw BusinessException(ErrorCode.FLASHCARD_NOT_FOUND)
        val now = Instant.now()

        val prevInterval = card.intervalDays
        val prevEase = card.easeFactor

        val schedule = sm2Scheduler.schedule(
            currentEaseFactor = card.easeFactor,
            currentIntervalDays = card.intervalDays,
            currentRepetitions = card.repetitions,
            rating = request.rating,
            now = now
        )

        card.easeFactor = schedule.easeFactor
        card.intervalDays = schedule.intervalDays
        card.repetitions = schedule.repetitions
        card.nextReviewAt = schedule.nextReviewAt
        card.lastReviewedAt = now
        val savedCard = cardRepository.saveAndFlush(card)

        reviewLogRepository.saveAndFlush(
            FlashcardReviewLog(
                flashcard = savedCard,
                user = userRepository.getReferenceById(userId),
                rating = request.rating,
                previousIntervalDays = prevInterval,
                newIntervalDays = schedule.intervalDays,
                previousEaseFactor = prevEase,
                newEaseFactor = schedule.easeFactor,
                reviewedAt = now
            )
        )

        studyAnalyticsService.recordFlashcardReviewActivity(userId)

        return toCardResponse(savedCard, card.deck.title, now)
    }

    private data class ResolvedScope(
        val scopeLabel: String,
        val subject: Subject?,
        val primaryDocument: Document?,
        val documents: List<Document>
    )

    private fun resolveGenerationScope(userId: UUID, request: GenerateFlashcardDeckRequest): ResolvedScope {
        if (request.documentId != null) {
            val doc = documentRepository.findDetailByIdAndUserId(request.documentId, userId)
                ?: throw BusinessException(ErrorCode.DOCUMENT_NOT_FOUND)
            if (doc.status != DocumentStatus.READY) {
                throw BusinessException(
                    errorCode = ErrorCode.DOCUMENT_NOT_READY,
                    message = "Document '${doc.title}' must be in READY status before generating flashcards"
                )
            }
            val maxPages = doc.totalPages
            if (maxPages != null) {
                if (request.pageFrom != null && request.pageFrom > maxPages) {
                    throw BusinessException(
                        errorCode = ErrorCode.VALIDATION_ERROR,
                        message = "Trang bắt đầu (${request.pageFrom}) không được vượt quá tổng số trang của tài liệu ($maxPages trang).",
                        fieldErrors = mapOf("pageFrom" to "Trang bắt đầu không được vượt quá $maxPages")
                    )
                }
                if (request.pageTo != null && request.pageTo > maxPages) {
                    throw BusinessException(
                        errorCode = ErrorCode.VALIDATION_ERROR,
                        message = "Trang kết thúc (${request.pageTo}) không được vượt quá tổng số trang của tài liệu ($maxPages trang).",
                        fieldErrors = mapOf("pageTo" to "Trang kết thúc không được vượt quá $maxPages")
                    )
                }
            }
            return ResolvedScope(
                scopeLabel = doc.title,
                subject = doc.subject,
                primaryDocument = doc,
                documents = listOf(doc)
            )
        }

        val subjectId = requireNotNull(request.subjectId)
        val subject = subjectRepository.findByIdAndUser_Id(subjectId, userId)
            ?: throw BusinessException(ErrorCode.SUBJECT_NOT_FOUND)

        val readyDocs = documentRepository
            .findAllByUser_IdAndSubject_IdAndStatusOrderByCreatedAtDesc(userId, subjectId, DocumentStatus.READY)
            .take(MAX_SUBJECT_DOCS)
        if (readyDocs.isEmpty()) {
            throw BusinessException(
                errorCode = ErrorCode.DOCUMENT_NOT_READY,
                message = "Subject '${subject.name}' has no READY documents to generate flashcards"
            )
        }
        return ResolvedScope(
            scopeLabel = subject.name,
            subject = subject,
            primaryDocument = if (readyDocs.size == 1) readyDocs.first() else null,
            documents = readyDocs
        )
    }

    private fun loadSourceChunks(
        userId: UUID,
        documents: List<Document>,
        pageFrom: Int?,
        pageTo: Int?
    ): List<SourceChunkItem> {
        val perDocLimit = (MAX_TOTAL_SOURCE_CHUNKS / documents.size.coerceAtLeast(1)).coerceAtLeast(40)
        val items = mutableListOf<SourceChunkItem>()
        for (doc in documents) {
            val docId = requireNotNull(doc.id)
            val ordered = vectorStoreService.getDocumentChunksOrdered(
                documentId = docId,
                userId = userId,
                processingVersion = doc.processingVersion,
                maxChunks = perDocLimit
            )
            val filtered = ordered.filter { chunk ->
                val afterStart = pageFrom == null || chunk.pageNumber >= pageFrom
                val beforeEnd = pageTo == null || chunk.pageNumber <= pageTo
                afterStart && beforeEnd
            }
            for (chunk in filtered) {
                items.add(
                    SourceChunkItem(
                        refIndex = items.size + 1,
                        documentId = docId,
                        documentTitle = doc.title,
                        chunk = chunk
                    )
                )
            }
        }
        return items
    }

    private fun toDeckDetailResponse(
        deck: FlashcardDeck,
        subjectName: String?,
        documentTitle: String?,
        cards: List<Flashcard>,
        now: Instant
    ): FlashcardDeckDetailResponse {
        val dueCount = cards.count { !it.nextReviewAt.isAfter(now) }.toLong()
        val masteredCount = cards.count { it.repetitions >= 3 && it.intervalDays >= 7 }.toLong()
        return FlashcardDeckDetailResponse(
            id = requireNotNull(deck.id),
            title = deck.title,
            description = deck.description,
            subjectId = deck.subject?.id,
            subjectName = subjectName,
            documentId = deck.document?.id,
            documentTitle = documentTitle,
            totalCards = cards.size.toLong(),
            dueCards = dueCount,
            masteredCards = masteredCount,
            createdAt = deck.createdAt ?: now,
            updatedAt = deck.updatedAt ?: now,
            cards = cards.map { toCardResponse(it, deck.title, now) }
        )
    }

    private fun toCardResponse(card: Flashcard, deckTitle: String, now: Instant): FlashcardResponse =
        FlashcardResponse(
            id = requireNotNull(card.id),
            deckId = requireNotNull(card.deck.id),
            deckTitle = deckTitle,
            frontText = card.frontText,
            backText = card.backText,
            hint = card.hint,
            sourceDocumentId = card.sourceDocument?.id,
            sourceDocumentName = card.sourceDocumentName,
            sourcePageNumber = card.sourcePageNumber,
            sourceMessageId = card.sourceMessage?.id,
            easeFactor = card.easeFactor,
            intervalDays = card.intervalDays,
            repetitions = card.repetitions,
            nextReviewAt = card.nextReviewAt,
            lastReviewedAt = card.lastReviewedAt,
            isDue = !card.nextReviewAt.isAfter(now),
            previewIntervals = sm2Scheduler.previewIntervals(card.easeFactor, card.intervalDays, card.repetitions),
            createdAt = card.createdAt ?: now
        )

    companion object {
        private const val MAX_PAGE_SIZE = 100
        private const val MAX_SUBJECT_DOCS = 5
        private const val MAX_TOTAL_SOURCE_CHUNKS = 300
    }
}
