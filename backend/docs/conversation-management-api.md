# StudyMind Backend – Conversation Management API Documentation

Tài liệu đặc tả 5 REST API thuộc nhóm **Conversation Management** (`/api/v1/conversations`) của StudyMind Backend (Kotlin, Spring Boot 4.2.0, Spring Security 7.2.0 JWT, PostgreSQL 17.12).

---

## 1. Xác thực, Phân quyền & Quy ước chung

- **Xác thực:** Toàn bộ 5 endpoint dưới `/api/v1/conversations/**` yêu cầu `Authorization: Bearer <accessToken>` hợp lệ (thiếu/sai/hết hạn trả `401 AUTH_401`).
- **Quyền sở hữu (Chống BOLA/IDOR):** Mọi thao tác chỉ thực hiện trên hội thoại và tài liệu có `user_id == currentUserId`. Hội thoại không tồn tại hoặc thuộc người dùng khác đều trả `404 CHAT_404`; tài liệu không tồn tại hoặc thuộc người dùng khác trả `404 DOC_404`.
- **Quan hệ dữ liệu hiện có:** Sử dụng trực tiếp bảng `chat_sessions` (`ChatSession`) và bảng liên kết `chat_session_documents` (`ChatSessionDocument`). Khi tài liệu liên kết bị xóa sau này, liên kết `chat_session_documents` được dọn theo `ON DELETE CASCADE`, trong khi `chat_sessions` và `message_sources` vẫn tồn tại an toàn (trường `documentId` và `document` trả về `null`).
- **Phạm vi:** Chỉ quản lý metadata cuộc hội thoại; lịch sử tin nhắn và hỏi đáp RAG thuộc nhóm **Chat & RAG API**.

---

## 2. Cấu trúc Response (`ChatSessionResponse`)

```json
{
  "id": "5c14f8a0-38d1-4a7e-9c2d-84a22b1946f1",
  "title": "Ôn tập Giải tích 1",
  "studyMode": "QA",
  "documentId": "8d4c73b0-1b2c-4f25-9a21-5f4c8c9e0b11",
  "document": {
    "id": "8d4c73b0-1b2c-4f25-9a21-5f4c8c9e0b11",
    "title": "Giáo trình Giải tích 1",
    "fileName": "giao-trinh-giai-tich-1.pdf",
    "status": "READY",
    "totalPages": 120,
    "totalChunks": 215
  },
  "documentIds": ["8d4c73b0-1b2c-4f25-9a21-5f4c8c9e0b11"],
  "documents": [
    {
      "id": "8d4c73b0-1b2c-4f25-9a21-5f4c8c9e0b11",
      "title": "Giáo trình Giải tích 1",
      "fileName": "giao-trinh-giai-tich-1.pdf",
      "status": "READY",
      "totalPages": 120,
      "totalChunks": 215
    }
  ],
  "messageCount": 0,
  "createdAt": "2026-12-01T08:45:00Z",
  "updatedAt": "2026-12-01T08:45:00Z"
}
```

- Hỗ trợ đa tài liệu qua `documentIds` / `documents` (cùng 2 endpoint `GET/PUT /api/v1/conversations/{id}/documents` chi tiết tại [multi-document-rag-api.md](./multi-document-rag-api.md)) và giữ nguyên `documentId` / `document` để tương thích ngược.
- Nếu tất cả tài liệu liên kết đã bị xóa, `documentId`/`document` là `null` và `documentIds`/`documents` là `[]`.
- Không trả danh sách `messages` và không lộ `filePath` nội bộ.

---

## 3. Chi tiết 5 Endpoint

### 3.1. Tạo cuộc hội thoại
- **Endpoint:** `POST /api/v1/conversations`
- **Request Body (`CreateChatSessionRequest`):**
  ```json
  {
    "documentIds": ["8d4c73b0-1b2c-4f25-9a21-5f4c8c9e0b11"],
    "title": "Ôn tập Chương 1",
    "studyMode": "QA"
  }
  ```
  - `documentIds` *(hoặc `documentId` đơn lẻ, bắt buộc có ít nhất 1 UUID, tối đa 10)*: Tài liệu thuộc người dùng hiện tại và phải ở trạng thái `READY`.
  - `title` *(tùy chọn, tối đa 255 ký tự)*: Nếu bỏ trống hoặc chỉ gồm khoảng trắng, hệ thống tự dùng tiêu đề tài liệu liên kết (fallback `"Cuộc trò chuyện mới"`).
  - `studyMode` *(tùy chọn, mặc định `QA`)*: `QA`, `SOCRATIC`, `FEYNMAN`, `EXAM_DRILL`.
- **Response:** `201 Created` + header `Location: /api/v1/conversations/{id}` + `ApiResponse<ChatSessionResponse>`.
- **Mã lỗi:**
  - `400 COMMON_400_VALIDATION`: Thiếu `documentId` hoặc `title` vượt 255 ký tự.
  - `401 AUTH_401`: Chưa xác thực.
  - `404 DOC_404`: Tài liệu không tồn tại hoặc không thuộc sở hữu.
  - `409 DOC_409_NOT_READY`: Tài liệu chưa ở trạng thái `READY` (`UPLOADED`, `PROCESSING`, `FAILED`).

---

### 3.2. Danh sách, tìm kiếm & phân trang hội thoại
- **Endpoint:** `GET /api/v1/conversations`
- **Query Parameters:**
  - `page` *(mặc định `0`)*: Trang 0-based (`>= 0`).
  - `size` *(mặc định `20`, tối đa `100`)*: Kích thước trang (`1..100`).
  - `keyword` *(tùy chọn)*: Tìm theo `title` không phân biệt hoa thường (escape an toàn ký tự `%`, `_`, `\`).
  - `documentId` *(tùy chọn, UUID)*: Lọc các cuộc hội thoại đang liên kết với tài liệu chỉ định.
  - `sort` *(mặc định `updatedAt,desc`)*: Ưu tiên hội thoại có hoạt động gần nhất. Whitelist `field`: `updatedAt`, `createdAt`, `title`; chiều `asc` hoặc `desc`; luôn bổ sung tie-breaker theo `id`.
- **Response:** `200 OK` + `ApiResponse<PageResponse<ChatSessionResponse>>`.
- **Mã lỗi:** `400 COMMON_400_PAGINATION`, `400 COMMON_400_SORT`, `401 AUTH_401`.

---

### 3.3. Chi tiết cuộc hội thoại
- **Endpoint:** `GET /api/v1/conversations/{id}`
- **Response:** `200 OK` + `ApiResponse<ChatSessionResponse>` (chỉ metadata hội thoại, thông tin tài liệu liên kết và `messageCount`; không trả toàn bộ lịch sử tin nhắn).
- **Mã lỗi:** `400`, `401`, `404 CHAT_404`.

---

### 3.4. Cập nhật cuộc hội thoại (đổi tên / chế độ học)
- **Endpoint:** `PATCH /api/v1/conversations/{id}`
- **Request Body (`UpdateChatSessionRequest`):**
  ```json
  {
    "title": "Ôn tập Chương 1 & 2",
    "studyMode": "SOCRATIC"
  }
  ```
- **Quy tắc:**
  - Cho phép cập nhật `title` (nếu truyền thì không rỗng sau khi trim, độ dài `1..255` theo `ck_chat_sessions_title`) và/hoặc `studyMode` (`QA`, `SOCRATIC`, `FEYNMAN`, `EXAM_DRILL`).
  - Mọi trường ngoài danh sách cho phép (`userId`, `documentId`, `id`, ...) đều bị bỏ qua để chống Mass Assignment.
- **Response:** `200 OK` + `ApiResponse<ChatSessionResponse>`.
- **Mã lỗi:** `400 COMMON_400_VALIDATION`, `401`, `404 CHAT_404`.

---

### 3.5. Xóa cuộc hội thoại
- **Endpoint:** `DELETE /api/v1/conversations/{id}`
- **Hành vi trong transaction:**
  - Xóa bản ghi `chat_sessions`; PostgreSQL `ON DELETE CASCADE` tự động xóa `chat_session_documents`, `chat_messages` và `message_sources` thuộc riêng hội thoại đó.
  - **Không** xóa tài liệu `documents`, file PDF, vector Qdrant hoặc các cuộc hội thoại khác.
- **Response:** `204 No Content`.
- **Mã lỗi:** `401`, `404 CHAT_404`.

---

## 4. Bảng tổng hợp mã lỗi

| HTTP Status | Error Code | Mô tả |
|---|---|---|
| `400` | `COMMON_400_VALIDATION` | Thiếu `documentId`, `title` rỗng hoặc vượt 255 ký tự |
| `400` | `COMMON_400_PAGINATION` | `page < 0` hoặc `size` ngoài `1..100` |
| `400` | `COMMON_400_SORT` | Trường sắp xếp ngoài `updatedAt`, `createdAt`, `title` |
| `401` | `AUTH_401` | Thiếu hoặc sai JWT Access Token |
| `404` | `DOC_404` | Tài liệu không tồn tại hoặc thuộc người dùng khác |
| `404` | `CHAT_404` | Cuộc hội thoại không tồn tại hoặc thuộc người dùng khác |
| `409` | `DOC_409_NOT_READY` | Tài liệu chưa ở trạng thái `READY` |
