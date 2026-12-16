# StudyMind Backend – Unified API Reference & Android Integration Guide

Tài liệu tổng hợp **toàn bộ 75 REST API** (12 nhóm nghiệp vụ) của StudyMind Backend và hướng dẫn tích hợp cho ứng dụng Android (Kotlin, Jetpack Compose, Retrofit/OkHttp, MVVM).

---

## 1. Tổng quan hợp đồng chung

### 1.1. Base URL & Định dạng dữ liệu
- **Prefix:** `/api/v1`
- **Content-Type:** `application/json` (Upload tài liệu PDF/PPTX/DOCX dùng `multipart/form-data`, Chat Stream dùng SSE `text/event-stream`, Preview/Download trả binary theo đúng MIME gốc của tài liệu).
- **Timestamp:** ISO-8601 UTC (`Instant`, ví dụ `"2026-12-01T09:30:00Z"`).
- **ID:** UUID dạng chuỗi (`"8d4c73b0-1b2c-4f25-9a21-5f4c8c9e0b11"`).

### 1.2. Envelope phản hồi chuẩn

**Thành công (`ApiResponse<T>`):**
```json
{
  "success": true,
  "message": "Success",
  "data": { },
  "timestamp": "2026-12-01T09:30:00Z"
}
```
*(Các API xóa/logout/change-password trả `204 No Content` với body rỗng.)*

**Phân trang (`PageResponse<T>` nằm trong `data`):**
```json
{
  "content": [ ],
  "page": 0,
  "size": 20,
  "totalElements": 42,
  "totalPages": 3,
  "first": true,
  "last": false
}
```
- Quy ước chung: `page` bắt đầu từ `0`, `size` mặc định `20`, tối đa `100`.

**Lỗi (`ErrorResponse`):**
```json
{
  "success": false,
  "code": "COMMON_400_VALIDATION",
  "message": "Validation failed",
  "status": 400,
  "path": "/api/v1/subjects",
  "timestamp": "2026-12-01T09:30:00Z",
  "fieldErrors": {
    "name": "Subject name must not be blank"
  }
}
```
*(Trường `fieldErrors` chỉ xuất hiện khi có lỗi validation theo từng trường; không tồn tại trong lỗi khác.)*

### 1.3. Enum thực tế của hệ thống (11 Enum)

| Enum | Các giá trị hợp lệ |
|---|---|
| `UserRole` | `USER`, `ADMIN` |
| `DocumentSourceFormat` | `PDF`, `PPTX`, `DOCX` |
| `DocumentStatus` | `UPLOADED`, `PROCESSING`, `READY`, `FAILED` |
| `SummaryType` | `SHORT`, `DETAILED`, `KEY_POINTS`, `GLOSSARY`, `STUDY_GUIDE` |
| `StudyMode` | `QA`, `SOCRATIC`, `FEYNMAN`, `EXAM_DRILL` |
| `MessageRole` | `USER`, `ASSISTANT`, `SYSTEM` |
| `FlashcardReviewRating` | `AGAIN`, `HARD`, `GOOD`, `EASY` |
| `NoteColorTag` | `DEFAULT`, `BLUE`, `GREEN`, `AMBER`, `PURPLE`, `ROSE` |
| `QuizDifficulty` | `EASY`, `MEDIUM`, `HARD` |
| `QuizQuestionType` | `MCQ`, `TRUE_FALSE` |
| `QuizAttemptStatus` | `IN_PROGRESS`, `COMPLETED` |

---

## 2. Danh mục đầy đủ 75 REST API

> **Ghi chú:** Cột **Auth** = `Public` (không cần JWT) hoặc `JWT` (`Authorization: Bearer <accessToken>`). Mọi endpoint theo `{id}` đều kiểm tra quyền sở hữu và trả `404` nếu không tồn tại hoặc thuộc user khác.

### Nhóm 1: Authentication & User (7 API) — Chi tiết: [authentication-api.md](./authentication-api.md)

| # | Method | Endpoint | Auth | Thành công | Mô tả |
|---|---|---|---|---|---|
| 1 | `POST` | `/api/v1/auth/register` | Public | `201` | Đăng ký tài khoản (`fullName`, `email`, `password`) → `UserResponse` |
| 2 | `POST` | `/api/v1/auth/login` | Public | `200` | Đăng nhập (`email`, `password`) → `AuthResponse` |
| 3 | `POST` | `/api/v1/auth/refresh` | Public | `200` | Xoay vòng Refresh Token (`refreshToken`) → `AuthResponse` mới |
| 4 | `POST` | `/api/v1/auth/logout` | Public | `204` | Thu hồi Refresh Token (`refreshToken`) |
| 5 | `POST` | `/api/v1/auth/change-password` | JWT | `204` | Đổi mật khẩu (`currentPassword`, `newPassword`) & thu hồi toàn bộ phiên |
| 6 | `GET` | `/api/v1/users/me` | JWT | `200` | Lấy hồ sơ người dùng hiện tại → `UserResponse` |
| 7 | `PATCH` | `/api/v1/users/me` | JWT | `200` | Cập nhật `fullName` → `UserResponse` |

### Nhóm 2: Document Management & Reader (10 API) — Chi tiết: [document-management-api.md](./document-management-api.md)

| # | Method | Endpoint | Auth | Thành công | Mô tả |
|---|---|---|---|---|---|
| 8 | `POST` | `/api/v1/documents` | JWT | `201` | Upload 1 tài liệu **PDF / PPTX / DOCX** (`multipart/form-data`: `file`, tùy chọn `title`; tối đa `20 MB`), tự kích hoạt xử lý sau commit |
| 9 | `GET` | `/api/v1/documents` | JWT | `200` | Danh sách tài liệu (`page`, `size`, `keyword`, `status`, `subjectId`, `uncategorized`, `sort`) → `PageResponse<DocumentResponse>` |
| 10 | `GET` | `/api/v1/documents/{id}` | JWT | `200` | Chi tiết metadata tài liệu (ẩn `filePath`) → `DocumentResponse` |
| 11 | `GET` | `/api/v1/documents/{id}/pages` | JWT | `200` | Nội dung từng trang/slide đã trích xuất cho trình đọc có cấu trúc (PPTX/DOCX/PDF) → `DocumentPagesResponse` |
| 12 | `PATCH` | `/api/v1/documents/{id}` | JWT | `200` | Cập nhật `title` → `DocumentResponse` |
| 13 | `PATCH` | `/api/v1/documents/{id}/reading-progress` | JWT | `200` | Cập nhật tiến độ đọc (`pageNumber`, `readingSecondsDelta`) → `DocumentResponse` |
| 14 | `GET` | `/api/v1/documents/{id}/preview` | JWT | `200`/`206` | Stream tài liệu `inline` theo MIME gốc, hỗ trợ header `Range: bytes=...` |
| 15 | `GET` | `/api/v1/documents/{id}/download` | JWT | `200` | Tải tài liệu `attachment` theo MIME & đuôi gốc (RFC 5987 UTF-8 `filename*=UTF-8''...`) |
| 16 | `GET` | `/api/v1/documents/{id}/status` | JWT | `200` | Đọc trạng thái xử lý chỉ-đọc từ PostgreSQL → `DocumentStatusResponse` |
| 17 | `DELETE` | `/api/v1/documents/{id}` | JWT | `204` | Xóa tài liệu + file vật lý + vector Qdrant (`409` nếu `PROCESSING`, `503` nếu Qdrant lỗi); bảo toàn `MessageSource` snapshot |

### Nhóm 3: Document Processing (2 API) — Chi tiết: [document-processing-api.md](./document-processing-api.md)

| # | Method | Endpoint | Auth | Thành công | Mô tả |
|---|---|---|---|---|---|
| 18 | `POST` | `/api/v1/documents/{id}/process` | JWT | `202` | Kích hoạt xử lý bất đồng bộ cho tài liệu `UPLOADED` → `DocumentProcessingResponse` |
| 19 | `POST` | `/api/v1/documents/{id}/retry` | JWT | `202` | Xử lý lại tài liệu `FAILED` (tăng `processingVersion`, dọn vector cũ) → `DocumentProcessingResponse` |

### Nhóm 4: Conversation Management (5 API) — Chi tiết: [conversation-management-api.md](./conversation-management-api.md)

| # | Method | Endpoint | Auth | Thành công | Mô tả |
|---|---|---|---|---|---|
| 20 | `POST` | `/api/v1/conversations` | JWT | `201` | Tạo hội thoại với `documentId` hoặc `documentIds` (tối đa `10` tài liệu `READY`, tùy chọn `title`, `studyMode`) → `ChatSessionResponse` |
| 21 | `GET` | `/api/v1/conversations` | JWT | `200` | Danh sách hội thoại (`page`, `size`, `keyword`, `documentId`, `sort` mặc định `updatedAt,desc`) → `PageResponse<ChatSessionResponse>` |
| 22 | `GET` | `/api/v1/conversations/{id}` | JWT | `200` | Chi tiết metadata hội thoại & tài liệu liên kết → `ChatSessionResponse` |
| 23 | `PATCH` | `/api/v1/conversations/{id}` | JWT | `200` | Cập nhật `title` và/hoặc `studyMode` → `ChatSessionResponse` |
| 24 | `DELETE` | `/api/v1/conversations/{id}` | JWT | `204` | Xóa hội thoại + messages + sources (`ON DELETE CASCADE`), giữ nguyên tài liệu & Qdrant |

### Nhóm 5: Chat, SSE Streaming & RAG (6 API) — Chi tiết: [chat-rag-api.md](./chat-rag-api.md)

| # | Method | Endpoint | Auth | Thành công | Mô tả |
|---|---|---|---|---|---|
| 25 | `POST` | `/api/v1/conversations/{id}/messages` | JWT | `201` | Gửi câu hỏi (`content`), chạy RAG → `ChatMessageResponse` (`ASSISTANT` kèm `sources`) |
| 26 | `POST` | `/api/v1/conversations/{id}/messages/stream` | JWT | `200` (SSE) | Hỏi đáp RAG streaming (`text/event-stream`): `status`, `sources`, `delta`, `done`, `error` |
| 27 | `GET` | `/api/v1/conversations/{id}/messages` | JWT | `200` | Lịch sử tin nhắn phân trang (`page`, `size`, `sort` mặc định `messageOrder,asc`) → `PageResponse<ChatMessageResponse>` |
| 28 | `GET` | `/api/v1/messages/{id}` | JWT | `200` | Chi tiết 1 tin nhắn kèm `sources` → `ChatMessageResponse` |
| 29 | `GET` | `/api/v1/messages/{id}/sources` | JWT | `200` | Danh sách nguồn trích dẫn đã lưu của tin nhắn → `List<MessageSourceResponse>` |
| 30 | `POST` | `/api/v1/messages/{id}/regenerate` | JWT | `200` | Tạo lại câu trả lời cho tin nhắn `ASSISTANT` gần nhất theo phạm vi tài liệu hiện tại → `ChatMessageResponse` |

### Nhóm 6: Document Summary (3 API) — Chi tiết: [document-summary-api.md](./document-summary-api.md)

| # | Method | Endpoint | Auth | Thành công | Mô tả |
|---|---|---|---|---|---|
| 31 | `POST` | `/api/v1/documents/{id}/summary` | JWT | `201`/`200` | Tạo mới (`201`), trả cache (`200`) hoặc tạo lại (`regenerate=true`, `summaryType`: `SHORT`/`DETAILED`/`KEY_POINTS`/`GLOSSARY`/`STUDY_GUIDE`) → `DocumentSummaryResponse` |
| 32 | `GET` | `/api/v1/documents/{id}/summary` | JWT | `200` | Xem bản tóm tắt đã lưu (chỉ đọc DB, tùy chọn `?summaryType=`) → `DocumentSummaryResponse` |
| 33 | `DELETE` | `/api/v1/documents/{id}/summary` | JWT | `204` | Xóa bản tóm tắt (tùy chọn `?summaryType=`), giữ nguyên tài liệu & vector |

### Nhóm 7: Subject Management (6 API) — Chi tiết: [subject-management-api.md](./subject-management-api.md)

| # | Method | Endpoint | Auth | Thành công | Mô tả |
|---|---|---|---|---|---|
| 34 | `POST` | `/api/v1/subjects` | JWT | `201` | Tạo môn học (`name`, tùy chọn `description`, `examDate`, `targetWeeklyMinutes`) → `SubjectResponse` |
| 35 | `GET` | `/api/v1/subjects` | JWT | `200` | Danh sách môn học (`page`, `size`, `keyword`, `sort` mặc định `name,asc`) kèm `documentCount` → `PageResponse<SubjectResponse>` |
| 36 | `GET` | `/api/v1/subjects/{id}` | JWT | `200` | Chi tiết môn học + `documentCount` → `SubjectResponse` |
| 37 | `PATCH` | `/api/v1/subjects/{id}` | JWT | `200` | Cập nhật `name`, `description`, `examDate`/`clearExamDate`, `targetWeeklyMinutes` → `SubjectResponse` |
| 38 | `DELETE` | `/api/v1/subjects/{id}` | JWT | `204` | Xóa môn học, tự đưa tài liệu về chưa phân loại (`ON DELETE SET NULL`) |
| 39 | `PATCH` | `/api/v1/documents/{id}/subject` | JWT | `200` | Gán/đổi/bỏ phân loại môn học (`subjectId` hoặc `null`) → `DocumentResponse` |

### Nhóm 8: Multi-Document RAG (2 API) — Chi tiết: [multi-document-rag-api.md](./multi-document-rag-api.md)

| # | Method | Endpoint | Auth | Thành công | Mô tả |
|---|---|---|---|---|---|
| 40 | `GET` | `/api/v1/conversations/{id}/documents` | JWT | `200` | Lấy danh sách tài liệu hiện đang liên kết với hội thoại → `List<ConversationDocumentSummary>` |
| 41 | `PUT` | `/api/v1/conversations/{id}/documents` | JWT | `200` | Thay thế toàn bộ danh sách tài liệu `READY` (`documentIds`, tối đa `10`) → `List<ConversationDocumentSummary>` |

### Nhóm 9: Flashcards & SM-2 Spaced Repetition (12 API) — Chi tiết OpenAPI: `/swagger-ui.html`

| # | Method | Endpoint | Auth | Thành công | Mô tả |
|---|---|---|---|---|---|
| 42 | `POST` | `/api/v1/flashcards/decks` | JWT | `201` | Tạo bộ thẻ thủ công → `FlashcardDeckDetailResponse` |
| 43 | `POST` | `/api/v1/flashcards/decks/generate` | JWT | `201` | AI sinh bộ thẻ từ tài liệu/môn học → `FlashcardDeckDetailResponse` |
| 44 | `POST` | `/api/v1/flashcards/from-message` | JWT | `200` | AI sinh thẻ từ tin nhắn chat → `CreateFromMessageResponse` |
| 45 | `GET` | `/api/v1/flashcards/decks` | JWT | `200` | Danh sách bộ thẻ phân trang (`documentId`, `subjectId`) → `PageResponse<FlashcardDeckSummaryResponse>` |
| 46 | `GET` | `/api/v1/flashcards/decks/{deckId}` | JWT | `200` | Chi tiết bộ thẻ & danh sách thẻ → `FlashcardDeckDetailResponse` |
| 47 | `PATCH` | `/api/v1/flashcards/decks/{deckId}` | JWT | `200` | Cập nhật tiêu đề / mô tả bộ thẻ → `FlashcardDeckDetailResponse` |
| 48 | `DELETE` | `/api/v1/flashcards/decks/{deckId}` | JWT | `204` | Xóa bộ thẻ và toàn bộ thẻ bên trong |
| 49 | `POST` | `/api/v1/flashcards/decks/{deckId}/cards` | JWT | `201` | Thêm thẻ mới vào bộ thẻ → `FlashcardResponse` |
| 50 | `PATCH` | `/api/v1/flashcards/cards/{cardId}` | JWT | `200` | Sửa nội dung mặt trước/sau/gợi ý của thẻ → `FlashcardResponse` |
| 51 | `DELETE` | `/api/v1/flashcards/cards/{cardId}` | JWT | `204` | Xóa một thẻ |
| 52 | `GET` | `/api/v1/flashcards/due` | JWT | `200` | Hàng đợi thẻ đến hạn ôn (`deckId`, `subjectId`, `documentId`, `limit`) → `DueFlashcardsResponse` |
| 53 | `POST` | `/api/v1/flashcards/cards/{cardId}/review` | JWT | `200` | Chấm ôn tập SM-2 (`AGAIN`/`HARD`/`GOOD`/`EASY`) → `FlashcardResponse` |

### Nhóm 10: AI Quizzes & Wrong-Questions Practice (11 API) — Chi tiết OpenAPI: `/swagger-ui.html`

| # | Method | Endpoint | Auth | Thành công | Mô tả |
|---|---|---|---|---|---|
| 54 | `POST` | `/api/v1/quizzes/generate` | JWT | `201` | AI sinh bài trắc nghiệm (`EASY`/`MEDIUM`/`HARD`) → `QuizDetailResponse` |
| 55 | `GET` | `/api/v1/quizzes` | JWT | `200` | Danh sách bài quiz phân trang (`documentId`, `subjectId`) → `PageResponse<QuizSummaryResponse>` |
| 56 | `GET` | `/api/v1/quizzes/wrong-questions` | JWT | `200` | Danh sách câu làm sai (`documentId`, `subjectId`, `limit`) → `List<WrongQuestionResponse>` |
| 57 | `POST` | `/api/v1/quizzes/wrong-questions/practice` | JWT | `201` | Tạo đề ôn tập lại từ ngân hàng câu sai → `QuizDetailResponse` |
| 58 | `GET` | `/api/v1/quizzes/{id}` | JWT | `200` | Chi tiết bài quiz & danh sách câu hỏi → `QuizDetailResponse` |
| 59 | `POST` | `/api/v1/quizzes/{id}/questions/{questionId}/check` | JWT | `200` | Kiểm tra đáp án tức thì 1 câu kèm giải thích → `QuizQuestionCheckResponse` |
| 60 | `DELETE` | `/api/v1/quizzes/{id}` | JWT | `204` | Xóa bài quiz |
| 61 | `POST` | `/api/v1/quizzes/{id}/attempts` | JWT | `201` | Bắt đầu lượt làm bài → `QuizAttemptSummaryResponse` |
| 62 | `GET` | `/api/v1/quizzes/{id}/attempts` | JWT | `200` | Lịch sử các lượt làm bài của quiz → `List<QuizAttemptSummaryResponse>` |
| 63 | `POST` | `/api/v1/quizzes/attempts/{attemptId}/submit` | JWT | `200` | Nộp bài và chấm điểm kèm giải thích chi tiết → `QuizAttemptResultResponse` |
| 64 | `GET` | `/api/v1/quizzes/attempts/{attemptId}` | JWT | `200` | Xem lại kết quả chi tiết một lượt làm bài → `QuizAttemptResultResponse` |

### Nhóm 11: Bookmarks & Study Notes (10 API) — Chi tiết OpenAPI: `/swagger-ui.html`

| # | Method | Endpoint | Auth | Thành công | Mô tả |
|---|---|---|---|---|---|
| 65 | `GET` | `/api/v1/documents/{documentId}/bookmarks` | JWT | `200` | Danh sách bookmark của tài liệu → `List<BookmarkResponse>` |
| 66 | `POST` | `/api/v1/documents/{documentId}/bookmarks` | JWT | `201`/`200` | Tạo hoặc cập nhật bookmark theo trang → `BookmarkResponse` |
| 67 | `DELETE` | `/api/v1/documents/{documentId}/bookmarks/{bookmarkId}` | JWT | `204` | Xóa bookmark theo ID |
| 68 | `DELETE` | `/api/v1/documents/{documentId}/bookmarks/page/{pageNumber}` | JWT | `204` | Xóa bookmark theo số trang |
| 69 | `GET` | `/api/v1/notes` | JWT | `200` | Danh sách ghi chú phân trang (`q`, `colorTag`, `documentId`, `subjectId`) → `PageResponse<StudyNoteResponse>` |
| 70 | `GET` | `/api/v1/notes/{noteId}` | JWT | `200` | Chi tiết một ghi chú → `StudyNoteResponse` |
| 71 | `POST` | `/api/v1/notes` | JWT | `201` | Tạo ghi chú Markdown mới (6 nhãn màu) → `StudyNoteResponse` |
| 72 | `POST` | `/api/v1/notes/from-message` | JWT | `201` | Lưu câu trả lời AI thành ghi chú → `StudyNoteResponse` |
| 73 | `PATCH` | `/api/v1/notes/{noteId}` | JWT | `200` | Cập nhật tiêu đề, nội dung, màu, ghim, trang, môn học → `StudyNoteResponse` |
| 74 | `DELETE` | `/api/v1/notes/{noteId}` | JWT | `204` | Xóa ghi chú |

### Nhóm 12: Study Analytics Dashboard (1 API) — Chi tiết OpenAPI: `/swagger-ui.html`

| # | Method | Endpoint | Auth | Thành công | Mô tả |
|---|---|---|---|---|---|
| 75 | `GET` | `/api/v1/study/dashboard` | JWT | `200` | Tổng hợp streak, phút học, chuỗi 7 ngày, tiếp tục đọc, kỳ thi sắp tới, tiến độ môn học (`?zoneId=`) → `StudyDashboardResponse` |

*(Endpoint sức khỏe hạ tầng: `GET /actuator/health` là public để kiểm tra backend đang chạy.)*

---

## 3. Hợp đồng DTO & Trường Nullable cho Android Kotlin Data Classes

| DTO | Trường bắt buộc (Non-null) | Trường có thể `null` (Nullable) |
|---|---|---|
| `AuthResponse` | `accessToken`, `refreshToken`, `tokenType` (`"Bearer"`), `expiresIn` (`Long` giây, mặc định `900`) | *(không)* |
| `UserResponse` | `id`, `fullName`, `email`, `role`, `isActive`, `createdAt`, `updatedAt` | *(không)* |
| `DocumentResponse` | `id`, `title`, `fileName`, `fileSize`, `contentType`, `sourceFormat`, `totalChunks`, `processingVersion`, `status`, `maxReadPage`, `readingProgressPercent`, `createdAt`, `updatedAt` | `totalPages`, `subjectId`, `processedAt`, `lastReadPage`, `lastOpenedAt` |
| `DocumentStatusResponse` | `documentId`, `status`, `totalChunks`, `processingVersion`, `updatedAt` | `errorMessage`, `totalPages`, `processedAt` |
| `DocumentProcessingResponse` | `documentId`, `status`, `processingVersion` | *(không)* |
| `DocumentSummaryResponse` | `id`, `documentId`, `summaryType`, `content`, `modelName`, `processingVersion`, `stale`, `createdAt`, `updatedAt` | *(không)* |
| `SubjectResponse` | `id`, `name`, `targetWeeklyMinutes`, `documentCount`, `createdAt`, `updatedAt` | `description`, `examDate`, `daysUntilExam` |
| `ChatSessionResponse` | `id`, `title`, `studyMode`, `documentIds`, `documents`, `messageCount`, `createdAt`, `updatedAt` | `documentId`, `document` *(null nếu toàn bộ tài liệu đã bị xóa)* |
| `ConversationDocumentSummary` | `id`, `title`, `fileName`, `status`, `totalChunks` | `totalPages` |
| `ChatMessageResponse` | `id`, `conversationId`, `role`, `content`, `messageOrder`, `sources`, `createdAt` | `modelName` *(null với `USER`)* |
| `MessageSourceResponse` | `id`, `documentName`, `qdrantPointId`, `pageNumber`, `excerpt`, `relevanceScore`, `processingVersion`, `sourceOrder` | `documentId` *(null nếu tài liệu gốc đã bị xóa)* |

---

## 4. Hướng dẫn tích hợp Android (Kotlin + Jetpack Compose + Retrofit/OkHttp)

### 4.1. Lưu trữ & Xoay vòng Token (Access / Refresh Token)
- Lưu `accessToken` và `refreshToken` trong `EncryptedSharedPreferences` hoặc Android Keystore + DataStore (tuyệt đối không lưu SharedPreferences thường hay log ra Logcat).
- Đính kèm `Authorization: Bearer <accessToken>` trong `OkHttp Interceptor`.
- Triển khai `OkHttp Authenticator` (có `synchronized` / `Mutex` để tránh nhiều request cùng refresh song song):
  1. Khi nhận `401` (`AUTH_401_TOKEN_EXPIRED` hoặc `AUTH_401`), gọi `POST /api/v1/auth/refresh` với `refreshToken`.
  2. Vì Backend dùng **Refresh Token Rotation**, lưu **cả `accessToken` lẫn `refreshToken` mới** ngay lập tức và retry request ban đầu.
  3. Nếu `/refresh` trả `401`, xóa sạch phiên và điều hướng về màn hình Đăng nhập.
- Khi đăng xuất, gọi `POST /api/v1/auth/logout` với `refreshToken` rồi xóa token cục bộ.

### 4.2. Upload Tài liệu (`POST /api/v1/documents`)
- Dùng Retrofit `@Multipart` với `RequestBody` đọc stream từ `ContentResolver.openInputStream(uri)` và đúng MIME gốc (PDF, PPTX, DOCX), tránh đọc cả file `20 MB` vào RAM.
- Xử lý rõ mã lỗi: `413 STORAGE_413_FILE_TOO_LARGE` (> 20 MB), `415 STORAGE_415_FILE_TYPE` (không phải PDF/PPTX/DOCX), `400 STORAGE_400_INVALID_PDF` (tệp hỏng/giả mạo).

### 4.3. Preview, Structured Reader & Download
- **Preview (`GET /api/v1/documents/{id}/preview`):** Bắt buộc gửi `Authorization: Bearer <token>` và `Accept: */*`. Với PDF, tải về `context.cacheDir` rồi render bằng `android.graphics.pdf.PdfRenderer`; với PPTX/DOCX, dùng `GET /api/v1/documents/{id}/pages` để hiển thị trình đọc có cấu trúc.
- **Download (`GET /api/v1/documents/{id}/download`):** Stream response body qua OkHttp sang `MediaStore` (`Downloads`), đọc tên file Unicode từ `filename*=UTF-8''...` trong `Content-Disposition` và lưu đúng `Content-Type` + đuôi gốc (`.pdf`, `.pptx`, `.docx`).

### 4.4. Theo dõi trạng thái xử lý tài liệu
- Sau khi Upload trả `201`, tài liệu tự động xử lý bất đồng bộ (`UPLOADED → PROCESSING → READY | FAILED`).
- Poll nhẹ `GET /api/v1/documents/{id}/status` mỗi 2–3 giây khi màn hình đang hiển thị (`Lifecycle.State.STARTED`), dừng ngay khi đạt `READY`/`FAILED` hoặc rời màn hình.
- Nếu `FAILED`, hiển thị `errorMessage` và nút **"Thử lại"** gọi `POST /api/v1/documents/{id}/retry`. Nếu kẹt ở `UPLOADED` (hàng đợi từng đầy), cho phép gọi `POST /api/v1/documents/{id}/process`.

### 4.5. Hỏi đáp RAG, Multi-Document & Trích dẫn nguồn
- Đặt OkHttp `readTimeout >= 90s` cho `POST /api/v1/conversations/{id}/messages`, `POST /api/v1/messages/{id}/regenerate` và `POST /api/v1/documents/{id}/summary` (vì cần thời gian gọi Ollama/Qdrant/OpenRouter).
- Chặn double-tap trên UI khi đang chờ phản hồi để tránh `409 CHAT_409_GENERATING`.
- Hiển thị danh sách `sources` dưới mỗi bong bóng `ASSISTANT` gồm `documentName`, `Trang ${pageNumber}`, `excerpt`. Nếu `documentId != null`, nhấn vào nguồn có thể mở `preview` tài liệu và nhảy tới đúng `pageNumber`; nếu `documentId == null`, hiển thị nhãn *"Tài liệu đã bị xóa"* nhưng vẫn giữ nguyên đoạn trích.

---

## 5. Hướng dẫn cấu hình & khởi động Backend local

### 5.1. Biến môi trường cần cung cấp
Xem mẫu đầy đủ tại [`.env.example`](../.env.example). Không bao giờ commit file `.env` hay giá trị thật lên Git.

| Biến môi trường | Bắt buộc | Mô tả |
|---|---|---|
| `DB_PASSWORD` | Bắt buộc | Mật khẩu PostgreSQL cho `studymind_db` |
| `JWT_SECRET` | Bắt buộc | Chuỗi Base64 (>= 32 bytes sau decode) ký HS256 JWT |
| `TEST_DB_PASSWORD` | Khi chạy test | Mật khẩu role `studymind_test` cho `studymind_test_db` |
| `OPENROUTER_API_KEY` | Khi dùng Chat/Summary thật | Khóa API OpenRouter |
| `OPENROUTER_MODEL` | Khi dùng Chat/Summary thật | Tên model OpenRouter (ví dụ `openai/gpt-4o-mini`, `google/gemini-2.0-flash-001`) |
| `AI_CHAT_MODEL_PROVIDER` | Tùy chọn (`none`) | Đặt `openai` để dùng Spring AI ChatModel, hoặc giữ `none` (Backend tự gọi OpenRouter REST khi có `OPENROUTER_API_KEY` + `OPENROUTER_MODEL`) |
| `OLLAMA_BASE_URL` | Tùy chọn (`http://127.0.0.1:11434`) | Địa chỉ Ollama chạy `bge-m3` |
| `QDRANT_HOST` / `QDRANT_GRPC_PORT` / `QDRANT_HTTP_URL` | Tùy chọn (`127.0.0.1` / `6334` / `6333`) | Địa chỉ Qdrant |
| `UPLOAD_DIR` | Tùy chọn (`./uploads`) | Thư mục lưu PDF nội bộ |
| `SERVER_PORT` | Tùy chọn (`8080`) | Cổng HTTP của Backend |

### 5.2. Thứ tự khởi động dịch vụ phụ thuộc & Backend (Windows PowerShell)
```powershell
# 1. Khởi động PostgreSQL 17 và Qdrant 1.18.3
docker compose -f D:\StudyMind\backend\infrastructure\docker-compose.yml up -d

# 2. Xác minh Ollama đang chạy và có model bge-m3
Invoke-RestMethod http://127.0.0.1:11434/api/version
# (Nếu chưa có bge-m3: ollama pull bge-m3)

# 3. Tạo file backend/.env từ mẫu (profile dev tự động nạp qua spring.config.import) và chạy Backend
cd D:\StudyMind\backend
Copy-Item .env.example .env
# Điền DB_PASSWORD, JWT_SECRET, OPENROUTER_API_KEY, OPENROUTER_MODEL trong backend/.env
.\gradlew.bat bootRun --no-daemon

# 4. Kiểm tra sức khỏe & Swagger UI (dev profile)
# Health:  http://127.0.0.1:8080/actuator/health
# Swagger: http://127.0.0.1:8080/swagger-ui.html
```

---

## 6. Kết nối Backend từ Android Emulator & Thiết bị Android thật

### 6.1. Android Emulator (AVD)
- Android Emulator ánh xạ `localhost` (`127.0.0.1`) của máy host sang địa chỉ **`10.0.2.2`**.
- Cấu hình `BASE_URL` trong `BuildConfig` (debug):
  ```kotlin
  const val BASE_URL = "http://10.0.2.2:8080/api/v1/"
  ```
- Vì kết nối local dùng HTTP (cleartext), cấu hình `app/src/debug/res/xml/network_security_config.xml` chỉ cho phép cleartext tới `10.0.2.2`, `127.0.0.1` và `localhost` (bản `src/main/` chặn hoàn toàn HTTP cleartext cho release/production).

### 6.2. Thiết bị Android thật (Physical Device)
- **Cách 1 — USB với `adb reverse` (khuyên dùng, không cần mở Windows Firewall):**
  ```powershell
  adb reverse tcp:8080 tcp:8080
  ```
  Sau đó đặt `BASE_URL = "http://127.0.0.1:8080/api/v1/"` trên thiết bị Android thật.
- **Cách 2 — Cùng mạng Wi-Fi LAN:**
  1. Xem IPv4 LAN của máy Windows bằng `ipconfig` (ví dụ `192.168.1.15`).
  2. Mở Inbound TCP port `8080` trong Windows Defender Firewall cho mạng Private (Spring Boot mặc định bind `0.0.0.0:8080`).
  3. Đặt `BASE_URL = "http://192.168.1.15:8080/api/v1/"` và cho phép domain/IP đó trong `network_security_config.xml` (debug build).
