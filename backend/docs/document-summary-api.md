# StudyMind Backend – Document Summary API Documentation

Tài liệu đặc tả 3 REST API thuộc nhóm **Document Summary** (`/api/v1/documents/{id}/summary`) của StudyMind Backend (Kotlin, Spring Boot 4.2.0, Spring Security 7.2.0 JWT, Qdrant `document_chunks`, OpenRouter `LlmService`, PostgreSQL 17.12).

---

## 1. Danh sách 3 API

Tất cả endpoint bắt buộc **Bearer JWT Access Token** (`Authorization: Bearer <accessToken>`) và kiểm tra quyền sở hữu tài liệu (`document.user_id == currentUserId`). Tài liệu không tồn tại hoặc thuộc người dùng khác đều trả `404 DOC_404`.

| Method | Endpoint | Chức năng | HTTP Status |
|---|---|---|---|
| `POST` | `/api/v1/documents/{id}/summary` | Tạo mới, trả cache hợp lệ hoặc tạo lại (`regenerate=true`) bản tóm tắt AI | `201`, `200`, `400`, `401`, `404`, `409`, `422`, `503` |
| `GET` | `/api/v1/documents/{id}/summary` | Xem bản tóm tắt đã lưu (chỉ đọc PostgreSQL, không gọi OpenRouter) | `200`, `400`, `401`, `404` |
| `DELETE` | `/api/v1/documents/{id}/summary` | Xóa bản tóm tắt đã lưu (không xóa PDF, Qdrant hay hội thoại) | `204`, `400`, `401`, `404` |

---

## 2. Cấu trúc Response (`DocumentSummaryResponse`)

```json
{
  "success": true,
  "message": "Document summary generated successfully",
  "data": {
    "id": "b62f1a90-41d0-4a8e-91c2-5f3d120a9b44",
    "documentId": "8d4c73b0-1b2c-4f25-9a21-5f4c8c9e0b11",
    "summaryType": "DETAILED",
    "content": "## Tóm tắt tài liệu...",
    "modelName": "openai/gpt-4o-mini",
    "processingVersion": 1,
    "stale": false,
    "createdAt": "2026-12-01T09:20:00Z",
    "updatedAt": "2026-12-01T09:20:00Z"
  },
  "timestamp": "2026-12-01T09:20:00Z"
}
```

- `summaryType`: một trong **5** giá trị `SummaryType`: `SHORT`, `DETAILED` *(mặc định)*, `KEY_POINTS`, `GLOSSARY`, `STUDY_GUIDE`.
- `stale`: `true` nếu tài liệu đã được xử lý lại (`document.processingVersion != summary.processingVersion`).

---

## 3. Chi tiết từng Endpoint

### 3.1. `POST /api/v1/documents/{id}/summary`
- **Tham số tùy chọn** (hỗ trợ cả query param lẫn JSON body):
  - `summaryType`: `SHORT` | `DETAILED` *(mặc định)* | `KEY_POINTS` | `GLOSSARY` | `STUDY_GUIDE`.
  - `regenerate`: `false` *(mặc định)* | `true`.
- **Ví dụ Request Body (tùy chọn):**
  ```json
  {
    "summaryType": "KEY_POINTS",
    "regenerate": true
  }
  ```
- **Hành vi tiết kiệm chi phí & toàn vẹn dữ liệu:**
  1. Kiểm tra quyền sở hữu (`404 DOC_404`) và trạng thái `READY` (`409 DOC_409_NOT_READY`).
  2. Nếu `regenerate == false` và đã có bản tóm tắt cùng `summaryType` khớp `document.processingVersion` hiện tại → trả ngay bản tóm tắt đã lưu (`200 OK`) mà **không gọi OpenRouter**.
  3. Chặn request đồng thời cùng tài liệu bằng khóa in-flight (`409 DOC_409_SUMMARY_GENERATING`).
  4. Không giữ DB transaction khi đọc Qdrant và gọi OpenRouter.
  5. Sau khi LLM trả kết quả, khóa dòng `Document` (`PESSIMISTIC_WRITE`), kiểm tra lại `status == READY` và `processingVersion` không thay đổi (nếu đổi → `409 DOC_409_SUMMARY_STALE`), rồi upsert theo khóa duy nhất `uk_document_summaries_type(document_id, summary_type)`.
  6. Nếu tạo lại thất bại (`503 AI_503_LLM` / `VECTOR_503`), **bảo toàn nguyên vẹn bản tóm tắt cũ**.
- **HTTP Status:** `201 Created` khi tạo mới lần đầu, `200 OK` khi trả từ cache hợp lệ hoặc regenerate thành công.

### 3.2. `GET /api/v1/documents/{id}/summary`
- **Query Param tùy chọn:** `summaryType` *(mặc định `DETAILED`)*.
- Chỉ đọc dữ liệu đã lưu trong PostgreSQL, **không gọi OpenRouter hay Qdrant**.
- Trả `404 DOC_404_SUMMARY` nếu chưa có bản tóm tắt, hoặc `404 DOC_404` nếu tài liệu không tồn tại/không thuộc sở hữu.

### 3.3. `DELETE /api/v1/documents/{id}/summary`
- **Query Param tùy chọn:** `summaryType` (nếu truyền thì xóa đúng loại đó; nếu bỏ trống thì xóa toàn bộ bản tóm tắt của tài liệu).
- **Không** xóa file PDF, `documents`, vector Qdrant hay lịch sử `chat_sessions`/`chat_messages`.
- Khi tài liệu gốc bị xóa (`DELETE /api/v1/documents/{id}`), khóa ngoại `fk_document_summaries_document` (`ON DELETE CASCADE`) tự động dọn sạch các bản tóm tắt liên quan.
- **Response:** `204 No Content`.

---

## 4. Chiến lược Tóm tắt Tài liệu Dài & Kiểm soát Chi phí

- **Đọc đầy đủ tài liệu (không dùng topK similarity search):** Sử dụng Qdrant `scrollAsync` (`WithVectors = false`) lọc bắt buộc theo `user_id`, `document_id` và `processing_version`, sắp xếp xác định theo `(pageNumber ASC, chunkIndex ASC)`. Không trích xuất lại PDF và không tạo lại embedding.
- **Single-pass vs Map-Reduce:**
  - Nếu tổng nội dung `<= maxGroupCharacters` (`20,000` ký tự): tóm tắt trực tiếp trong **1 lần gọi LLM**.
  - Nếu tài liệu dài vượt `maxGroupCharacters`: gom các chunk liên tiếp theo thứ tự trang vào tối đa `maxGroups` (`16`) nhóm (nếu tài liệu quá dài vượt `maxGroups`, lấy mẫu đều đầu–giữa–cuối để giữ trần chi phí), chạy pha **Map** tóm tắt từng nhóm rồi pha **Reduce** tổng hợp thành bản tóm tắt cuối cùng (có bước reduce trung gian nếu tổng tóm tắt nhóm vượt `maxReduceInputCharacters = 28,000`).
- **Kiểm soát chi phí & an toàn prompt:**
  - Tái sử dụng `LlmService` (OpenRouter `maxTokens` / `shortMaxTokens`, `temperature = 0.2`, `timeout = 90s`, `maxRetries = 2`).
  - Trần tổng số lần gọi LLM mỗi yêu cầu: `maxLlmCalls = 20`.
  - Nội dung tài liệu đặt trong `<document_content>`, chỉ thị rõ coi là dữ liệu tham khảo (chống Prompt Injection) và không thêm kiến thức ngoài tài liệu.

---

## 5. Configuration Properties (`app.ai.summary.*`)

| Property | Biến môi trường | Mặc định | Mô tả |
|---|---|---|---|
| `max-group-characters` | `SUMMARY_MAX_GROUP_CHARS` | `20000` | Độ dài ký tự tối đa mỗi nhóm map |
| `max-groups` | `SUMMARY_MAX_GROUPS` | `16` | Số nhóm map tối đa |
| `max-chunks-to-summarize` | `SUMMARY_MAX_CHUNKS` | `600` | Số chunk tối đa scroll từ Qdrant |
| `max-reduce-input-characters` | `SUMMARY_MAX_REDUCE_CHARS` | `28000` | Trần ký tự đầu vào cho pha reduce |
| `max-llm-calls` | `SUMMARY_MAX_LLM_CALLS` | `20` | Trần tổng số lần gọi OpenRouter mỗi request |
| `max-tokens` | `SUMMARY_MAX_TOKENS` | `3072` | `max_tokens` cho các chế độ chi tiết (`DETAILED`, `KEY_POINTS`, `GLOSSARY`, `STUDY_GUIDE`) |
| `short-max-tokens` | `SUMMARY_SHORT_MAX_TOKENS` | `1024` | `max_tokens` cho chế độ `SHORT` |
