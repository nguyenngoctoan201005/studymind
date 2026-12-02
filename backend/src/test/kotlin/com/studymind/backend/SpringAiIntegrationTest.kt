
package com.studymind.backend

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.springframework.ai.document.Document
import org.springframework.ai.embedding.EmbeddingModel
import org.springframework.ai.vectorstore.SearchRequest
import org.springframework.ai.vectorstore.VectorStore
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import java.util.UUID

@SpringBootTest(
    properties = [
        "spring.ai.vectorstore.qdrant.collection-name=embedding_test"
    ]
)
class SpringAiIntegrationTest {

    @Autowired
    private lateinit var embeddingModel: EmbeddingModel

    @Autowired
    private lateinit var vectorStore: VectorStore

    @Test
    fun testEmbedding() {

        val text = "Java là ngôn ngữ lập trình hướng đối tượng."

        val vector = embeddingModel.embed(text)

        println("Vector dimensions: ${vector.size}")
        println("First 10 values: ${vector.take(10)}")

        assertEquals(1024, vector.size)
        assertTrue(vector.all { it.isFinite() })
        assertTrue(vector.any { it != 0f })

        println("PASS: Embedding Model")
    }

    @Test
    fun testVectorStore() {

        val pointId = UUID.randomUUID().toString()
        val userId = UUID.randomUUID().toString()
        val documentId = UUID.randomUUID().toString()

        val content =
            "Lập trình hướng đối tượng có bốn tính chất: " +
            "đóng gói, kế thừa, đa hình và trừu tượng."

        val document = Document.builder()
            .id(pointId)
            .text(content)
            .metadata(
                mapOf(
                    "user_id" to userId,
                    "document_id" to documentId,
                    "page_number" to 1,
                    "chunk_index" to 0,
                    "processing_version" to 1
                )
            )
            .build()

        val request = SearchRequest.builder()
            .query("Lập trình hướng đối tượng có những tính chất nào?")
            .topK(5)
            .similarityThreshold(0.0)
            .filterExpression(
                "user_id == '$userId' && " +
                "document_id == '$documentId' && " +
                "processing_version == 1"
            )
            .build()

        try {
            // 1. Lưu Document vào Qdrant
            vectorStore.add(listOf(document))

            println("PASS: Insert Document")
            println("Point ID: $pointId")

            // 2. Tìm kiếm Document
            val results = vectorStore.similaritySearch(request)

            assertEquals(1, results.size)

            val result = results.first()

            assertEquals(pointId, result.id)

            println("PASS: Similarity Search")

            // 3. Kiểm tra Metadata
            assertEquals(userId, result.metadata["user_id"])
            assertEquals(documentId, result.metadata["document_id"])

            assertEquals(
                1,
                (result.metadata["processing_version"] as Number).toInt()
            )

            println("PASS: Payload Filter")

            // 4. Kiểm tra tiếng Việt
            assertEquals(content, result.text)

            println("PASS: Vietnamese Content")
            println("Content: ${result.text}")
            println("Score: ${result.score}")

        } finally {
            // 5. Xóa dữ liệu kiểm thử
            vectorStore.delete(listOf(pointId))
        }

        // 6. Kiểm tra sau khi xóa
        val remainingResults =
            vectorStore.similaritySearch(request)

        assertTrue(remainingResults.isEmpty())

        println("PASS: Delete Document")
    }
}
