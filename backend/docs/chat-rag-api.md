# StudyMind Backend – Chat & RAG API Documentation

Tài liệu đặc tả 6 REST API thuộc nhóm **Chat & RAG (bao gồm SSE Streaming)** của StudyMind Backend (Kotlin, Spring Boot 4.2.0, Spring Security 7.2.0 JWT, Spring AI 2.1.0, Ollama `bge-m3` 1024-dim, Qdrant `document_chunks`, OpenRouter OpenAI-compatible API, PostgreSQL 17.12).

---

## 1. Danh sách 6 API

Tất cả endpoint bắt buộc **Bearer JWT Access Token** (`Authorization: Bearer <accessToken>`) và kiểm tra quyền sở hữu qua hội thoại. Tài nguyên không tồn tại hoặc thuộc người dùng khác đều trả `404`.

| Method | Endpoint | Chức năng | HTTP Status |
|---|---|---|---|
| `POST` | `/api/v1/conversations/{id}/messages` | Gửi câu hỏi, chạy RAG Pipeline, lưu cặp `USER`/`ASSISTANT` + `MessageSource` | `201`, `400`, `401`, `404`, `409`, `503` |
| `POST` | `/api/v1/conversations/{id}/messages/stream` | Hỏi đáp RAG thời gian thực qua **SSE (`text/event-stream`)**: emit `status`, `sources`, `delta`, `done`, `error` | `200` (SSE), `400`, `401`, `404`, `409`, `503` |
| `GET` | `/api/v1/conversations/{id}/messages` | Lịch sử tin nhắn phân trang theo thứ tự ổn định (`messageOrder`) | `200`, `400`, `401`, `404` |
| `GET` | `/api/v1/messages/{id}` | Chi tiết một tin nhắn kèm danh sách nguồn trích dẫn | `200`, `401`, `404` |
| `GET` | `/api/v1/messages/{id}/sources` | Danh sách nguồn trích dẫn (`MessageSource`) của tin nhắn | `200`, `401`, `404` |
| `POST` | `/api/v1/messages/{id}/regenerate` | Tạo lại câu trả lời cho tin nhắn `ASSISTANT` gần nhất | `200`, `401`, `404`, `409`, `503` |

---

## 2. Chi tiết Request & Response

### 2.1. `POST /api/v1/conversations/{id}/messages`
- **Request Body (`AskQuestionRequest`):**
  ```json
  {
    "content": "Lập trình hướng đối tượng gồm những tính chất nào?"
  }
  ```
  - `content`: bắt buộc, không rỗng sau trim, tối đa `2000` ký tự (`app.ai.rag.max-question-characters`).
- **Response (`201 Created` + header `Location: /api/v1/messages/{assistantMessageId}`):**
  ```json
  {
    "success": true,
    "message": "Answer generated successfully",
    "data": {
      "id": "a72c3c0e-6b4f-4c9a-9c5f-10f0d1c8b312",
      "conversationId": "5c14f8a0-38d1-4a7e-9c2d-84a22b1946f1",
      "role": "ASSISTANT",
      "content": "Lập trình hướng đối tượng gồm 4 tính chất: đóng gói, kế thừa, đa hình và trừu tượng.",
      "messageOrder": 2,
      "modelName": "openai/gpt-4o-mini",
      "sources": [
        {
          "id": "9f114981-6c5f-4fa1-8e09-2f3e8c0001ab",
          "documentId": "8d4c73b0-1b2c-4f25-9a21-5f4c8c9e0b11",
          "documentName": "Giáo trình OOP",
          "qdrantPointId": "3d841221-190a-3a95-991a-95d1074ec611",
          "pageNumber": 2,
          "excerpt": "OOP có 4 tính chất: đóng gói, kế thừa, đa hình và trừu tượng.",
          "relevanceScore": 0.91,
          "processingVersion": 1,
          "sourceOrder": 1
        }
      ],
      "createdAt": "2026-12-01T09:05:00Z"
    },
    "timestamp": "2026-12-01T09:05:00Z"
  }
  ```

### 2.2. `GET /api/v1/conversations/{id}/messages`
- **Query Params:**
  - `page` *(mặc định `0`, `>= 0`)*
  - `size` *(mặc định `20`, tối đa `100`)*
  - `sort` *(mặc định `messageOrder,asc`; cho phép `messageOrder` hoặc `createdAt` với `asc|desc`)*
- **Response (`200 OK`):** `ApiResponse<PageResponse<ChatMessageResponse>>` (nạp batch `MessageSource` bằng 1 truy vấn `IN`, không N+1).
- Cho phép xem đầy đủ lịch sử và Citation Snapshot ngay cả khi tài liệu gốc đã bị xóa (`sources[].documentId = null`, vẫn còn nguyên `documentName`, `pageNumber`, `excerpt`).

### 2.3. `GET /api/v1/messages/{id}` và `GET /api/v1/messages/{id}/sources`
- Kiểm tra quyền sở hữu qua `message.session.user.id == currentUserId` (`404 CHAT_404_MESSAGE` nếu không hợp lệ).
- `GET /api/v1/messages/{id}` trả `ApiResponse<ChatMessageResponse>`.
- `GET /api/v1/messages/{id}/sources` trả `ApiResponse<List<MessageSourceResponse>>` sắp xếp theo `sourceOrder ASC`.

### 2.4. `POST /api/v1/messages/{id}/regenerate`
- Chỉ cho phép tạo lại tin nhắn `ASSISTANT` **gần nhất** (`messageOrder` lớn nhất) trong hội thoại (`409 CHAT_409_REGENERATE` nếu là `USER` hoặc không phải tin nhắn mới nhất).
- Tự xác định câu hỏi `USER` tương ứng phía trước và ngữ cảnh lịch sử trước câu hỏi đó.
- Chạy lại toàn bộ RAG Pipeline ngoài DB transaction.
- Nếu AI thành công: cập nhật `content`, `modelName`, thay mới toàn bộ `MessageSource` và cập nhật `chat_sessions.updated_at` trong **1 transaction ngắn**, **không** tạo trùng tin nhắn `USER`.
- Nếu AI thất bại (`503`): bảo toàn nguyên vẹn câu trả lời cũ và nguồn trích dẫn cũ.

---

## 3. Kiến trúc RAG Pipeline & Nguồn trích dẫn

1. **Chuẩn bị ngữ cảnh (Short Read TX):** Kiểm tra quyền sở hữu hội thoại, kiểm tra tài liệu liên kết còn tồn tại và có trạng thái `READY` (nếu không → `409 CHAT_409_DOCUMENT_UNAVAILABLE`), nạp chế độ học `studyMode` (`QA`, `SOCRATIC`, `FEYNMAN`, `EXAM_DRILL`) và tối đa `maxHistoryMessages` (mặc định `8`) tin nhắn gần nhất.
2. **Chống sinh câu trả lời đồng thời:** Giữ cờ in-flight theo `conversationId`; request song song thứ 2 trên cùng hội thoại nhận ngay `409 CHAT_409_GENERATING` trước khi tiêu tốn chi phí AI.
3. **Truy xuất Qdrant nâng cao (Ngoài DB TX):**
   - **Query Rewriting:** Viết lại câu hỏi nối tiếp theo ngữ cảnh hội thoại (`RAG_QUERY_REWRITING_ENABLED=true`).
   - Tạo embedding câu hỏi bằng Ollama `bge-m3` (`1024` chiều).
   - Tìm kiếm `document_chunks` với bộ lọc bắt buộc `user_id`, `document_id`, `processing_version` (`candidateTopK = 20`), áp dụng **Hybrid Vector + Lexical Scoring** (`lexicalWeight = 0.18`), **Lexical Rescue** (`lexicalRescueThreshold = 0.20`), **Neighbor Chunk Expansion** (`maxNeighborExpansionChunks = 3`), giữ `topK = 8`, `similarityThreshold = 0.35` và giới hạn tổng ký tự context `18000`.
4. **Chống ảo giác & Lọc trích dẫn:** Nếu không có chunk nào đạt ngưỡng tương đồng, trả trực tiếp câu fallback an toàn với `sources = []` và **không gọi OpenRouter**. Áp dụng **Refusal Citation Filter** và **Query-centered Excerpts** trước khi lưu `MessageSource`.
5. **Xây dựng Prompt (`PromptBuilder`):** Bao bọc các đoạn trích trong `<document_context>`, chỉ thị rõ LLM chỉ trả lời theo tài liệu và coi nội dung tài liệu là dữ liệu tham khảo (chống Prompt Injection).
6. **Gọi OpenRouter (`OpenRouterLlmService`):** Tương thích OpenAI Chat Completions (`https://openrouter.ai/api/v1`), dùng Spring AI `ChatModel` (khi `AI_CHAT_MODEL_PROVIDER=openai`) hoặc `RestClient` trực tiếp với `OPENROUTER_API_KEY` + `OPENROUTER_MODEL`, giới hạn `maxTokens`, `temperature`, `timeout` và `maxRetries`. Không xung đột với Ollama Embedding.
7. **Xác thực Citation (Backend-verified):** Toàn bộ `MessageSource` được tạo **trực tiếp từ danh sách `RetrievedChunk` của Qdrant**, không tin tưởng số trang hay trích dẫn do LLM tự sinh.
8. **Ghi nguyên tử (Short Write TX):** Khóa dòng `ChatSession` (`PESSIMISTIC_WRITE`), ghi `USER`, `ASSISTANT`, `MessageSource` và cập nhật `updatedAt` trong cùng 1 transaction PostgreSQL. Nếu bước AI lỗi trước đó, không có bản ghi dang dở nào được lưu.

---

## 4. Cấu hình OpenRouter & RAG (`application.yml`)

| Property | Biến môi trường | Mặc định | Mô tả |
|---|---|---|---|
| `spring.ai.model.chat` | `AI_CHAT_MODEL_PROVIDER` | `none` | Đặt `openai` để bật Spring AI OpenAiChatModel |
| `app.ai.openrouter.base-url` | *(cố định)* | `https://openrouter.ai/api/v1` | Endpoint OpenAI-compatible của OpenRouter |
| `app.ai.openrouter.api-key` | `OPENROUTER_API_KEY` | *(rỗng)* | Khóa API OpenRouter (bắt buộc khi chạy thật) |
| `app.ai.openrouter.model` | `OPENROUTER_MODEL` | *(rỗng)* | Tên model OpenRouter (không hardcode) |
| `app.ai.openrouter.timeout` | `OPENROUTER_TIMEOUT` | `90s` | Timeout mỗi lần gọi LLM |
| `app.ai.openrouter.max-tokens` | `OPENROUTER_MAX_TOKENS` | `2048` | Giới hạn output token |
| `app.ai.openrouter.temperature` | `OPENROUTER_TEMPERATURE` | `0.2` | Độ ngẫu nhiên thấp hạn chế ảo giác |
| `app.ai.openrouter.reasoning-effort` | `OPENROUTER_REASONING_EFFORT` | *(rỗng)* | Mức suy luận (`minimal`, `low`, `medium`, `high`, `none`) |
| `app.ai.openrouter.max-retries` | `OPENROUTER_MAX_RETRIES` | `2` | Số lần retry lỗi tạm thời (429/5xx/IO) |
| `app.ai.rag.top-k` | `RAG_TOP_K` | `8` | Số chunk tối đa sau xếp hạng đưa vào prompt |
| `app.ai.rag.candidate-top-k` | `RAG_CANDIDATE_TOP_K` | `20` | Số chunk ứng viên lấy từ Qdrant trước khi re-rank |
| `app.ai.rag.similarity-threshold` | `RAG_SIMILARITY_THRESHOLD` | `0.35` | Ngưỡng điểm tương đồng cosine chính |
| `app.ai.rag.lexical-rescue-threshold` | `RAG_LEXICAL_RESCUE_THRESHOLD` | `0.20` | Ngưỡng cosine tối thiểu để lexical rescue cứu chunk |
| `app.ai.rag.lexical-rescue-min-score` | `RAG_LEXICAL_RESCUE_MIN_SCORE` | `0.45` | Điểm lexical tối thiểu để kích hoạt lexical rescue |
| `app.ai.rag.lexical-weight` | `RAG_LEXICAL_WEIGHT` | `0.18` | Trọng số kết hợp điểm từ khóa vào hybrid score |
| `app.ai.rag.query-rewriting-enabled` | `RAG_QUERY_REWRITING_ENABLED` | `true` | Bật viết lại câu hỏi nối tiếp theo lịch sử hội thoại |
| `app.ai.rag.neighbor-expansion-enabled` | `RAG_NEIGHBOR_EXPANSION_ENABLED` | `true` | Bật mở rộng chunk liền kề của nguồn điểm cao nhất |
| `app.ai.rag.max-neighbor-expansion-chunks` | `RAG_MAX_NEIGHBOR_EXPANSION_CHUNKS` | `3` | Số chunk liền kề tối đa được mở rộng |
| `app.ai.rag.max-history-messages` | `RAG_MAX_HISTORY_MESSAGES` | `8` | Số tin nhắn lịch sử tối đa đưa vào prompt |
| `app.ai.rag.max-context-characters` | `RAG_MAX_CONTEXT_CHARS` | `18000` | Trần ký tự context tài liệu |
| `app.ai.rag.max-history-characters` | `RAG_MAX_HISTORY_CHARS` | `6000` | Trần ký tự lịch sử hội thoại |
| `app.ai.rag.max-excerpt-characters` | `RAG_MAX_EXCERPT_CHARS` | `500` | Độ dài tối đa đoạn trích lưu `message_sources` |
| `app.ai.rag.max-question-characters` | `RAG_MAX_QUESTION_CHARS` | `2000` | Độ dài tối đa câu hỏi gửi lên |

---

## 5. Bảng mã lỗi bổ sung

| HTTP Status | Error Code | Mô tả |
|---|---|---|
| `404` | `CHAT_404` | Cuộc hội thoại không tồn tại hoặc không thuộc sở hữu |
| `404` | `CHAT_404_MESSAGE` | Tin nhắn không tồn tại hoặc không thuộc sở hữu |
| `409` | `CHAT_409_DOCUMENT_UNAVAILABLE` | Tài liệu liên kết đã bị xóa hoặc chưa ở trạng thái `READY` |
| `409` | `CHAT_409_GENERATING` | Hội thoại đang có một yêu cầu sinh câu trả lời khác chạy song song |
| `409` | `CHAT_409_REGENERATE` | Chỉ được regenerate tin nhắn `ASSISTANT` gần nhất trong hội thoại |
| `503` | `AI_503_EMBEDDING` | Dịch vụ Ollama Embedding lỗi hoặc không sẵn sàng |
| `503` | `VECTOR_503` | Dịch vụ Qdrant lỗi hoặc không sẵn sàng |
| `503` | `AI_503_LLM` | Dịch vụ OpenRouter chưa cấu hình hoặc tạm thời không sẵn sàng |

---

## 6. Liên kết Multi-Document RAG, SSE Streaming & Giới hạn hiện tại
- Hệ thống đã hỗ trợ **Multi-Document RAG** trên tối đa 10 tài liệu `READY` trong cùng cuộc hội thoại (cùng `GET/PUT /api/v1/conversations/{id}/documents` và mã lỗi `CHAT_409_SCOPE_CHANGED`) — xem chi tiết tại [multi-document-rag-api.md](./multi-document-rag-api.md).
- Hỗ trợ **SSE Streaming (`POST /api/v1/conversations/{id}/messages/stream`)** với 5 sự kiện `status`, `sources`, `delta`, `done`, `error` (kèm trường `code`, `message`, `status`); lỗi pre-stream trả JSON `ErrorResponse` chuẩn kể cả khi client chỉ gửi `Accept: text/event-stream`.
- Cơ chế khóa in-flight theo `conversationId` (`ConversationLockRegistry`) áp dụng cho mô hình Modular Monolith 1 instance (kết hợp `PESSIMISTIC_WRITE` ở bước ghi PostgreSQL).
