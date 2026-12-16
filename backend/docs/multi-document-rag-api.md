# StudyMind Backend – Multi-Document RAG API Documentation

Tài liệu đặc tả mở rộng **Multi-Document RAG** trên hệ thống StudyMind Backend (2 API mới + 5 API mở rộng, tái sử dụng bảng `chat_session_documents`, Ollama `bge-m3`, Qdrant `document_chunks` và OpenRouter `LlmService`).

---

## 1. Danh sách API mới & API mở rộng

Tất cả endpoint bắt buộc **Bearer JWT** và kiểm tra quyền sở hữu (trả `404` nếu hội thoại hoặc tài liệu không tồn tại/thuộc người dùng khác).

### API mới
| Method | Endpoint | Chức năng | HTTP Status |
|---|---|---|---|
| `GET` | `/api/v1/conversations/{id}/documents` | Lấy danh sách tài liệu đang liên kết với hội thoại | `200`, `401`, `404` |
| `PUT` | `/api/v1/conversations/{id}/documents` | Thay thế toàn bộ danh sách tài liệu `READY` dùng để hỏi đáp trong 1 transaction | `200`, `400`, `401`, `404`, `409` |

### API hiện có đã mở rộng (tương thích ngược 100%)
| Method | Endpoint | Nội dung mở rộng |
|---|---|---|
| `POST` | `/api/v1/conversations` | Hỗ trợ `documentIds: [UUID, ...]` (tối đa `max-documents-per-conversation = 10`) và giữ nguyên hỗ trợ `documentId` đơn lẻ |
| `GET` | `/api/v1/conversations` | Trả `documentIds` và `documents` đầy đủ (nạp batch `GROUP BY`/`IN` không N+1), giữ `documentId`/`document` cho tương thích cũ |
| `GET` | `/api/v1/conversations/{id}` | Trả danh sách `documents` & `documentIds` liên kết (rỗng nếu các tài liệu đã bị xóa) |
| `POST` | `/api/v1/conversations/{id}/messages` & `/messages/stream` | Hỏi đáp RAG (REST & SSE streaming) trên tất cả tài liệu `READY` đang liên kết, sinh citation từ nhiều tài liệu |
| `POST` | `/api/v1/messages/{id}/regenerate` | Tạo lại câu trả lời `ASSISTANT` gần nhất theo phạm vi tài liệu hiện tại của hội thoại |

---

## 2. Hợp đồng Quản lý Danh sách Tài liệu

### 2.1. Tạo hội thoại nhiều tài liệu (`POST /api/v1/conversations`)
```json
{
  "documentIds": [
    "8d4c73b0-1b2c-4f25-9a21-5f4c8c9e0b11",
    "3a91e4c2-7f51-4b88-8b20-1c4d9f2003ef"
  ],
  "title": "So sánh SQL và NoSQL"
}
```
- **Quy tắc chung cho `POST` & `PUT`:**
  - Danh sách không được rỗng (`400 COMMON_400_VALIDATION`).
  - **Từ chối ID trùng lặp** trong cùng request (`400 COMMON_400_VALIDATION`: *"Duplicate document IDs are not allowed"*).
  - Giới hạn tối đa `app.ai.rag.max-documents-per-conversation` (mặc định **`10`** tài liệu; vượt giới hạn → `400`).
  - Tất cả tài liệu phải thuộc người dùng hiện tại (`404 DOC_404`) và đều có trạng thái `READY` (`409 DOC_409_NOT_READY`).
  - Nếu bỏ trống `title` khi tạo với nhiều tài liệu: sinh mặc định `<Tên tài liệu đầu> (+<N-1> tài liệu)`.

### 2.2. Thay thế danh sách tài liệu (`PUT /api/v1/conversations/{id}/documents`)
```json
{
  "documentIds": [
    "3a91e4c2-7f51-4b88-8b20-1c4d9f2003ef",
    "9b02c1f7-2c11-40aa-9123-7a8e01f224aa"
  ]
}
```
- **Nguyên tử:** Kiểm tra hợp lệ toàn bộ danh sách mới trước khi xóa/ghi lại `chat_session_documents` trong 1 transaction; nếu bất kỳ tài liệu nào lỗi, danh sách cũ giữ nguyên 100%.
- **Chống xung đột với luồng sinh câu trả lời:** Dùng chung `ConversationLockRegistry`; nếu hội thoại đang chạy `sendMessage` hoặc `regenerateMessage`, trả ngay `409 CHAT_409_GENERATING`.
- **Bảo toàn dữ liệu:** Không xóa `documents`, `chat_messages` hay `message_sources` đã lưu trước đó.

---

## 3. Cơ chế Multi-Document Retrieval & Kiểm soát Chi phí

1. **Tạo embedding duy nhất 1 lần:** Câu hỏi được embedding một lần bằng Ollama `bge-m3` (`1024` chiều).
2. **Truy xuất Qdrant bằng 1 truy vấn boolean tổng hợp (`VectorStoreService.searchMultiDocumentChunks`):**
   - `MUST`: `user_id == currentUserId`
   - `MUST`: `Filter(SHOULD: [ (document_id == d1 AND processing_version == v1), (document_id == d2 AND processing_version == v2), ... ])`
   - Tận dụng trực tiếp 3 payload index hiện có (`user_id`, `document_id`, `processing_version`), kèm bước xác minh defense-in-depth trên từng point trả về.
3. **Xếp hạng, Hybrid Scoring & giới hạn ngữ cảnh:**
   - Gộp toàn bộ kết quả ứng viên (`candidateTopK = 20`), loại trùng `pointId`, áp dụng Hybrid Vector + Lexical Scoring (`lexicalWeight = 0.18`), Lexical Rescue (`lexicalRescueThreshold = 0.20`), Neighbor Chunk Expansion (`maxNeighborExpansionChunks = 3`), chọn `topK = 8` với ngưỡng chính `similarityThreshold = 0.35` và trần cứng `maxContextCharacters = 18000`.
   - Prompt gắn rõ `[Nguồn #i | Tài liệu: <title> | Trang <page>]` để LLM đối chiếu/so sánh chính xác từng tài liệu.
4. **Kiểm soát số lần gọi LLM:** Gọi OpenRouter **1 lần** để sinh câu trả lời chính (`maxTokens = 2048`) bất kể số lượng tài liệu liên kết (có thể thêm 1 lượt gọi nhẹ cho **Query Rewriting** khi `RAG_QUERY_REWRITING_ENABLED=true` trên câu hỏi nối tiếp). Khi không có chunk nào đạt ngưỡng → trả câu fallback an toàn mà không gọi OpenRouter.
5. **Xác minh phạm vi trước khi lưu (Scope Drift Guard):**
   - Trước khi commit `USER`/`ASSISTANT`/`MessageSource`, khóa dòng `ChatSession` (`PESSIMISTIC_WRITE`) và kiểm tra lại tập `(documentId -> processingVersion)` của các tài liệu `READY` hiện tại; nếu thay đổi trong lúc AI đang chạy → trả `409 CHAT_409_SCOPE_CHANGED` và không lưu dữ liệu lỗi thời.
   - Nếu 1 số tài liệu bị xóa/không còn `READY`, hệ thống tự động lọc và tiếp tục dùng các tài liệu `READY` còn lại; chỉ khi không còn tài liệu `READY` nào mới trả `409 CHAT_409_DOCUMENT_UNAVAILABLE`.

---

## 4. Configuration bổ sung (`application.yml`)

| Property | Biến môi trường | Mặc định | Mô tả |
|---|---|---|---|
| `app.ai.rag.max-documents-per-conversation` | `RAG_MAX_DOCS_PER_CONVERSATION` | `10` | Số tài liệu tối đa liên kết trong một cuộc hội thoại (`1..50`) |
