package com.studymind.backend.ai

import com.studymind.backend.ai.config.RagProperties
import com.studymind.backend.ai.embedding.EmbeddingService
import com.studymind.backend.ai.llm.LlmGenerationOptions
import com.studymind.backend.ai.llm.LlmMessage
import com.studymind.backend.ai.llm.LlmMessageRole
import com.studymind.backend.ai.llm.LlmResult
import com.studymind.backend.ai.llm.LlmService
import com.studymind.backend.ai.model.DocumentChunk
import com.studymind.backend.ai.model.RetrievedChunk
import com.studymind.backend.ai.rag.ConversationHistoryTurn
import com.studymind.backend.ai.rag.DocumentSearchScope
import com.studymind.backend.ai.rag.PromptBuilder
import com.studymind.backend.ai.rag.RagService
import com.studymind.backend.ai.rag.RetrievalService
import com.studymind.backend.ai.vectorstore.DocumentVectorScope
import com.studymind.backend.ai.vectorstore.VectorStoreService
import com.studymind.backend.config.OpenRouterProperties
import com.studymind.backend.document.service.ExtractedPage
import com.studymind.backend.document.service.TextPreprocessingService
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger

class RagQualityPipelineUnitTest {

    private class FakeEmbeddingService : EmbeddingService {
        val queries = mutableListOf<String>()

        override fun embedTexts(texts: List<String>): List<FloatArray> {
            queries.addAll(texts)
            return texts.map { FloatArray(1024) { 0.05f } }
        }
    }

    private class FakeVectorStore : VectorStoreService {
        val searchChunks = mutableListOf<RetrievedChunk>()
        val orderedChunks = mutableListOf<DocumentChunk>()

        override fun upsertDocumentChunks(chunks: List<DocumentChunk>, embeddings: List<FloatArray>) {}
        override fun verifyDocumentVersionChunkCount(documentId: UUID, userId: UUID, processingVersion: Int, expectedCount: Int) {}
        override fun deleteDocumentVersionVectors(documentId: UUID, userId: UUID, processingVersion: Int) {}
        override fun deleteDocumentVectors(documentId: UUID, userId: UUID) {}
        override fun countDocumentVectors(documentId: UUID, userId: UUID, processingVersion: Int?): Long = 0

        override fun searchMultiDocumentChunks(
            queryVector: FloatArray,
            userId: UUID,
            documentScopes: List<DocumentVectorScope>,
            topK: Int,
            similarityThreshold: Double
        ): List<RetrievedChunk> {
            val allowed = documentScopes.associate { it.documentId to it.processingVersion }
            return searchChunks
                .filter {
                    it.userId == userId &&
                        allowed[it.documentId] == it.processingVersion &&
                        it.score >= similarityThreshold
                }
                .sortedByDescending { it.score }
                .take(topK)
        }

        override fun getDocumentChunksOrdered(
            documentId: UUID,
            userId: UUID,
            processingVersion: Int,
            maxChunks: Int
        ): List<DocumentChunk> = orderedChunks
            .filter { it.documentId == documentId && it.userId == userId && it.processingVersion == processingVersion }
            .sortedWith(compareBy<DocumentChunk>({ it.pageNumber }, { it.chunkIndex }))
            .take(maxChunks)

        override fun getChunksByIndexes(
            documentId: UUID,
            userId: UUID,
            processingVersion: Int,
            chunkIndexes: Set<Int>
        ): List<DocumentChunk> = orderedChunks
            .filter {
                it.documentId == documentId &&
                    it.userId == userId &&
                    it.processingVersion == processingVersion &&
                    it.chunkIndex in chunkIndexes
            }
            .sortedBy { it.chunkIndex }
    }

    private class ScriptedLlmService(
        private val handler: (Int, List<LlmMessage>, LlmGenerationOptions) -> LlmResult
    ) : LlmService {
        val callCount = AtomicInteger(0)

        override fun generate(messages: List<LlmMessage>): LlmResult =
            generate(messages, LlmGenerationOptions())

        override fun generate(messages: List<LlmMessage>, options: LlmGenerationOptions): LlmResult {
            val idx = callCount.incrementAndGet()
            return handler(idx, messages, options)
        }
    }

    private fun makeRetrieved(
        docId: UUID,
        userId: UUID,
        page: Int,
        chunkIndex: Int,
        content: String,
        score: Double
    ): RetrievedChunk = RetrievedChunk(
        pointId = DocumentChunk.deterministicPointId(docId, 1, page, chunkIndex),
        chunkId = DocumentChunk.buildChunkId(docId, 1, page, chunkIndex),
        documentId = docId,
        userId = userId,
        pageNumber = page,
        chunkIndex = chunkIndex,
        processingVersion = 1,
        content = content,
        score = score
    )

    private fun makeDocChunk(
        docId: UUID,
        userId: UUID,
        page: Int,
        chunkIndex: Int,
        content: String
    ): DocumentChunk = DocumentChunk(
        pointId = DocumentChunk.deterministicPointId(docId, 1, page, chunkIndex),
        chunkId = DocumentChunk.buildChunkId(docId, 1, page, chunkIndex),
        documentId = docId,
        userId = userId,
        pageNumber = page,
        chunkIndex = chunkIndex,
        processingVersion = 1,
        content = content,
        estimatedTokens = 20
    )

    @Test
    fun `text preprocessing should unwrap soft PDF wraps, join broken hyphens, and strip repeated headers and footers`() {
        val preprocessor = TextPreprocessingService()

        val raw = """
            Thuật toán sắp xếp nhanh sử dụng chiến lược chia để trị
            và có độ phức tạp trung bình O(n log n) trong thực tế.
            Phân tích algo-
            rithm này rất quan trọng.

            - Mục 1: Phân hoạch mảng
            - Mục 2: Đệ quy hai nửa
        """.trimIndent()

        val cleaned = preprocessor.preprocess(raw)
        assertTrue(cleaned.contains("chia để trị và có độ phức tạp trung bình"))
        assertTrue(cleaned.contains("Phân tích algorithm này rất quan trọng."))
        assertTrue(cleaned.contains("- Mục 1: Phân hoạch mảng\n- Mục 2: Đệ quy hai nửa"))

        val pages = (1..5).map { p ->
            ExtractedPage(
                pageNumber = p,
                text = "Đại học Bách Khoa - Giáo trình Giải thuật\nNội dung chính của trang $p.\nTrang $p / 5"
            )
        }
        val stripped = preprocessor.stripRepeatedHeadersAndFooters(pages)
        assertEquals(5, stripped.size)
        stripped.forEachIndexed { idx, page ->
            assertFalse(page.text.contains("Đại học Bách Khoa"))
            assertFalse(page.text.contains("Trang ${idx + 1} / 5"))
            assertEquals("Nội dung chính của trang ${idx + 1}.", page.text)
        }
    }

    @Test
    fun `hybrid reranking should promote exact keyword and section matches over slightly higher dense score`() {
        val userId = UUID.randomUUID()
        val docId = UUID.randomUUID()
        val embedding = FakeEmbeddingService()
        val vectorStore = FakeVectorStore()
        val props = RagProperties(topK = 2, candidateTopK = 10, similarityThreshold = 0.30, lexicalWeight = 0.25)

        vectorStore.searchChunks.addAll(
            listOf(
                makeRetrieved(docId, userId, page = 1, chunkIndex = 0, content = "Giới thiệu chung về quy chế đào tạo đại học.", score = 0.62),
                makeRetrieved(docId, userId, page = 4, chunkIndex = 3, content = "Điều 12 quy định sinh viên phải đạt tối thiểu 120 tín chỉ để tốt nghiệp.", score = 0.58)
            )
        )

        val retrieval = RetrievalService(embedding, vectorStore, props)
        val result = retrieval.retrieveExpandedChunks(
            searchQuery = "Điều 12 quy định bao nhiêu tín chỉ?",
            originalQuestion = "Điều 12 quy định bao nhiêu tín chỉ?",
            userId = userId,
            scopes = listOf(DocumentSearchScope(docId, "Quy chế đào tạo", 1))
        )

        assertEquals(2, result.size)
        assertEquals(4, result[0].primary.pageNumber)
        assertTrue(result[0].primary.content.contains("Điều 12"))
    }

    @Test
    fun `multi-document retrieval should guarantee fair representation across docs with a single embedding call`() {
        val userId = UUID.randomUUID()
        val docA = UUID.randomUUID()
        val docB = UUID.randomUUID()
        val embedding = FakeEmbeddingService()
        val vectorStore = FakeVectorStore()
        val props = RagProperties(topK = 3, candidateTopK = 3, similarityThreshold = 0.30, neighborExpansionEnabled = false)

        // Doc A dominates global top-3 with higher scores, Doc B has a relevant chunk at rank 4
        vectorStore.searchChunks.addAll(
            listOf(
                makeRetrieved(docA, userId, 1, 0, "TCP hướng kết nối và kiểm soát tắc nghẽn.", 0.90),
                makeRetrieved(docA, userId, 2, 1, "TCP dùng bắt tay 3 bước.", 0.88),
                makeRetrieved(docA, userId, 3, 2, "TCP đảm bảo thứ tự gói tin.", 0.86),
                makeRetrieved(docB, userId, 1, 0, "UDP phi kết nối, overhead thấp, phù hợp streaming.", 0.79)
            )
        )

        val retrieval = RetrievalService(embedding, vectorStore, props)
        val result = retrieval.retrieveExpandedChunks(
            searchQuery = "So sánh TCP và UDP",
            originalQuestion = "So sánh TCP và UDP",
            userId = userId,
            scopes = listOf(
                DocumentSearchScope(docA, "Tài liệu TCP", 1),
                DocumentSearchScope(docB, "Tài liệu UDP", 1)
            )
        )

        assertEquals(1, embedding.queries.size, "Must embed only once even with balanced multi-doc probing")
        assertEquals(3, result.size)
        assertTrue(result.any { it.primary.documentId == docA })
        assertTrue(result.any { it.primary.documentId == docB }, "Doc B must be represented in multi-doc retrieval")
    }

    @Test
    fun `retrieval should attach adjacent neighbor chunks and support overview fallback for broad questions`() {
        val userId = UUID.randomUUID()
        val docId = UUID.randomUUID()
        val embedding = FakeEmbeddingService()
        val vectorStore = FakeVectorStore()
        val props = RagProperties(topK = 2, similarityThreshold = 0.35, neighborExpansionEnabled = true, maxNeighborExpansionChunks = 1)

        vectorStore.orderedChunks.addAll(
            listOf(
                makeDocChunk(docId, userId, 1, 0, "Mở đầu định nghĩa cây đỏ đen."),
                makeDocChunk(docId, userId, 1, 1, "Mỗi nút có màu đỏ hoặc đen và nút gốc luôn màu đen."),
                makeDocChunk(docId, userId, 2, 2, "Chiều cao cây đỏ đen luôn không vượt quá 2 log(n + 1).")
            )
        )
        vectorStore.searchChunks.add(
            makeRetrieved(docId, userId, 1, 1, "Mỗi nút có màu đỏ hoặc đen và nút gốc luôn màu đen.", 0.85)
        )

        val retrieval = RetrievalService(embedding, vectorStore, props)
        val expanded = retrieval.retrieveExpandedChunks(
            searchQuery = "Tính chất cây đỏ đen",
            originalQuestion = "Tính chất cây đỏ đen",
            userId = userId,
            scopes = listOf(DocumentSearchScope(docId, "DSA", 1))
        )

        assertEquals(1, expanded.size)
        assertNotNull(expanded[0].beforeNeighbor)
        assertNotNull(expanded[0].afterNeighbor)
        assertEquals(0, expanded[0].beforeNeighbor!!.chunkIndex)
        assertEquals(2, expanded[0].afterNeighbor!!.chunkIndex)

        // Overview fallback when vector search returns no matches above threshold
        vectorStore.searchChunks.clear()
        val overview = retrieval.retrieveExpandedChunks(
            searchQuery = "Tài liệu này nói về gì?",
            originalQuestion = "Tài liệu này nói về gì?",
            userId = userId,
            scopes = listOf(DocumentSearchScope(docId, "DSA", 1))
        )
        assertEquals(2, overview.size)
        assertEquals(0, overview[0].primary.chunkIndex)

        // Unrelated off-topic question must still return empty
        val unrelated = retrieval.retrieveExpandedChunks(
            searchQuery = "Ai vô địch World Cup 2022?",
            originalQuestion = "Ai vô địch World Cup 2022?",
            userId = userId,
            scopes = listOf(DocumentSearchScope(docId, "DSA", 1))
        )
        assertTrue(unrelated.isEmpty())
    }

    @Test
    fun `rag service should rewrite follow-up queries, align and renumber inline citations, and preserve code brackets`() {
        val userId = UUID.randomUUID()
        val docId = UUID.randomUUID()
        val embedding = FakeEmbeddingService()
        val vectorStore = FakeVectorStore()
        val props = RagProperties(
            topK = 5,
            similarityThreshold = 0.30,
            lexicalWeight = 0.0,
            queryRewritingEnabled = true,
            neighborExpansionEnabled = false
        )

        val chunk1 = makeRetrieved(docId, userId, 1, 0, "Giới thiệu tổng quan về đồ thị có trọng số.", 0.90)
        val chunk2 = makeRetrieved(docId, userId, 3, 1, "Thuật toán Dijkstra dùng min-heap có độ phức tạp O((V + E) log V).", 0.84)
        val chunk3 = makeRetrieved(docId, userId, 5, 2, "Dijkstra yêu cầu mọi trọng số cạnh đều không âm.", 0.79)
        vectorStore.searchChunks.addAll(listOf(chunk1, chunk2, chunk3))

        val llm = ScriptedLlmService { callIdx, _, options ->
            if (callIdx == 1) {
                assertEquals(512, options.maxTokens)
                LlmResult("Độ phức tạp thời gian và điều kiện áp dụng của thuật toán Dijkstra là gì?", "test-model")
            } else {
                LlmResult(
                    content = "Độ phức tạp của Dijkstra với min-heap là `O((V + E) log V)` [2], ví dụ mảng `dist[2]` lưu khoảng cách, và yêu cầu trọng số không âm [3]. Xem thêm [Nguồn 2].",
                    modelName = "test-model"
                )
            }
        }

        val retrieval = RetrievalService(embedding, vectorStore, props)
        val promptBuilder = PromptBuilder(props)
        val ragService = RagService(retrieval, promptBuilder, llm, props, OpenRouterProperties(model = "test-model"))

        val history = listOf(
            ConversationHistoryTurn(LlmMessageRole.USER, "Thuật toán Dijkstra dùng để làm gì?"),
            ConversationHistoryTurn(LlmMessageRole.ASSISTANT, "Dijkstra tìm đường đi ngắn nhất từ một đỉnh nguồn.")
        )

        val response = ragService.answerQuestion(
            question = "Độ phức tạp của nó là bao nhiêu?",
            userId = userId,
            scopes = listOf(DocumentSearchScope(docId, "Giải thuật đồ thị", 1)),
            recentHistory = history
        )

        assertEquals(2, llm.callCount.get(), "Expected 1 rewrite call + 1 RAG answer call")
        assertEquals(
            "Độ phức tạp thời gian và điều kiện áp dụng của thuật toán Dijkstra là gì?",
            embedding.queries.single()
        )

        // Citations compacted strictly to cited chunks [2, 3] -> renumbered to [1, 2]
        assertEquals(2, response.citations.size)
        assertEquals(3, response.citations[0].pageNumber)
        assertEquals(1, response.citations[0].sourceOrder)
        assertEquals(5, response.citations[1].pageNumber)
        assertEquals(2, response.citations[1].sourceOrder)

        // Inline citations remapped [2]->[1], [3]->[2], [Nguồn 2]->[1], while `dist[2]` inside inline code stayed intact!
        assertTrue(response.answer.contains("`dist[2]`"))
        assertTrue(response.answer.contains("[1], ví dụ mảng `dist[2]`"))
        assertTrue(response.answer.contains("không âm [2]. Xem thêm [1]."))
        assertFalse(response.answer.contains("[3]"))
    }

    @Test
    fun `rag service should gracefully fall back to heuristic query when rewrite LLM call fails`() {
        val userId = UUID.randomUUID()
        val docId = UUID.randomUUID()
        val embedding = FakeEmbeddingService()
        val vectorStore = FakeVectorStore()
        val props = RagProperties(topK = 3, similarityThreshold = 0.30, queryRewritingEnabled = true, neighborExpansionEnabled = false)
        vectorStore.searchChunks.add(
            makeRetrieved(docId, userId, 2, 0, "QuickSort có độ phức tạp trung bình O(n log n).", 0.88)
        )

        val llm = ScriptedLlmService { callIdx, _, _ ->
            if (callIdx == 1) {
                throw RuntimeException("Transient rewrite timeout")
            }
            LlmResult("QuickSort đạt O(n log n) trung bình [1].", "test-model")
        }

        val ragService = RagService(
            RetrievalService(embedding, vectorStore, props),
            PromptBuilder(props),
            llm,
            props,
            OpenRouterProperties(model = "test-model")
        )

        val response = ragService.answerQuestion(
            question = "Ví dụ?",
            userId = userId,
            scopes = listOf(DocumentSearchScope(docId, "DSA", 1)),
            recentHistory = listOf(ConversationHistoryTurn(LlmMessageRole.USER, "QuickSort hoạt động thế nào?"))
        )

        assertTrue(embedding.queries.single().contains("QuickSort hoạt động thế nào?"))
        assertTrue(embedding.queries.single().contains("Ví dụ?"))
        assertEquals(1, response.citations.size)
        assertNull(response.citations.first().documentName.takeIf { it.isBlank() })
    }

    @Test
    fun `lexical-verified rescue should recover unaccented Vietnamese queries while still blocking off-topic queries`() {
        val userId = UUID.randomUUID()
        val docId = UUID.randomUUID()
        val embedding = FakeEmbeddingService()
        val vectorStore = FakeVectorStore()
        val props = RagProperties(
            topK = 5,
            similarityThreshold = 0.35,
            lexicalRescueThreshold = 0.20,
            lexicalRescueMinScore = 0.45,
            neighborExpansionEnabled = false
        )

        vectorStore.searchChunks.add(
            makeRetrieved(
                docId,
                userId,
                page = 3,
                chunkIndex = 4,
                content = "Đại hội IX (4/2001) đề ra chủ trương xây dựng quan hệ đối tác và Nghị quyết 07 về hội nhập kinh tế quốc tế.",
                score = 0.26
            )
        )

        val retrieval = RetrievalService(embedding, vectorStore, props)

        // Unaccented Vietnamese query matches diacritic-folded keywords -> rescued cleanly
        val rescued = retrieval.retrieveExpandedChunks(
            searchQuery = "Dai hoi nao de ra chu truong hoi nhap?",
            originalQuestion = "Dai hoi nao de ra chu truong hoi nhap?",
            userId = userId,
            scopes = listOf(DocumentSearchScope(docId, "LSĐ_TT_1", 1))
        )
        assertEquals(1, rescued.size)
        assertEquals(3, rescued[0].primary.pageNumber)

        // Off-topic query at score 0.26 has 0 lexical overlap -> still rejected
        val offTopic = retrieval.retrieveExpandedChunks(
            searchQuery = "Ai vo dich World Cup 2022?",
            originalQuestion = "Ai vo dich World Cup 2022?",
            userId = userId,
            scopes = listOf(DocumentSearchScope(docId, "LSĐ_TT_1", 1))
        )
        assertTrue(offTopic.isEmpty())
    }

    @Test
    fun `rag service should strip noisy citations on refusal answers and center BS07 excerpt around matched query terms`() {
        val userId = UUID.randomUUID()
        val docId = UUID.randomUUID()
        val props = RagProperties(maxExcerptCharacters = 180)
        val ragService = RagService(
            RetrievalService(FakeEmbeddingService(), FakeVectorStore(), props),
            PromptBuilder(props),
            ScriptedLlmService { _, _, _ -> LlmResult("unused", "test") },
            props,
            OpenRouterProperties(model = "test")
        )

        val longContent = "Phần mở đầu giới thiệu chung về bối cảnh lịch sử giai đoạn 1986 đến 1996 với rất nhiều thông tin nền tảng ban đầu của tài liệu học phần lịch sử. ".repeat(3) +
            "Đại hội X (4/2006) định nghĩa chủ động hội nhập kinh tế quốc tế là hoàn toàn chủ động quyết định đường lối, chính sách hội nhập."
        val chunk = makeRetrieved(docId, userId, page = 3, chunkIndex = 5, content = longContent, score = 0.72)

        // 1. Refusal without inline citations -> citations stripped cleanly
        val (_, refusalCitations) = ragService.alignAnswerAndCitations(
            rawAnswer = "Tài liệu hiện tại không cung cấp thông tin về đội vô địch World Cup 2022.",
            titlesByDocId = mapOf(docId to "LSĐ_TT_1"),
            chunks = listOf(chunk),
            queryForExcerpt = "Ai vô địch World Cup 2022?"
        )
        assertTrue(refusalCitations.isEmpty(), "Refusal answers must not attach noisy citation chips")

        // 2. Grounded answer -> excerpt centered on 'Đại hội X' / 'chủ động hội nhập', not first 180 chars
        val (_, groundedCitations) = ragService.alignAnswerAndCitations(
            rawAnswer = "Theo Đại hội X, chủ động hội nhập là hoàn toàn chủ động quyết định đường lối [1].",
            titlesByDocId = mapOf(docId to "LSĐ_TT_1"),
            chunks = listOf(chunk),
            queryForExcerpt = "Đại hội X chủ động hội nhập là gì?"
        )
        assertEquals(1, groundedCitations.size)
        val excerpt = groundedCitations.single().excerpt
        assertTrue(excerpt.length <= 180, "Excerpt exceeded maxExcerptCharacters: ${excerpt.length}")
        assertTrue(excerpt.contains("Đại hội X"), "Expected excerpt centered on Đại hội X, got: $excerpt")
        assertTrue(excerpt.contains("chủ động hội nhập"), "Expected excerpt centered on chủ động hội nhập, got: $excerpt")
    }
}
