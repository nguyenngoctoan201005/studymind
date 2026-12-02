# StudyMind Backend – Unified API Reference & Android Integration Guide

Tài liệu tổng hợp **toàn bộ 38 REST API** (8 nhóm nghiệp vụ) của StudyMind Backend và hướng dẫn tích hợp cho ứng dụng Android (Kotlin, Jetpack Compose, Retrofit/OkHttp, MVVM).

---

## 1. Tổng quan hợp đồng chung

### 1.1. Base URL & Định dạng dữ liệu
- **Prefix:** `/api/v1`
- **Content-Type:** `application/json` (riêng Upload PDF dùng `multipart/form-data`, Preview/Download trả binary `application/pdf`).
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

### 1.3. Enum thực tế của hệ thống

| Enum | Các giá trị hợp lệ |
|---|---|
| `UserRole` | `USER`, `ADMIN` |
| `DocumentStatus` | `UPLOADED`, `PROCESSING`, `READY`, `FAILED` |
| `SummaryType` | `SHORT`, `DETAILED`, `KEY_POINTS` |
| `MessageRole` | `USER`, `ASSISTANT`, `SYSTEM` |

---

## 2. Danh mục đầy đủ 38 REST API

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

### Nhóm 2: Document Management (8 API) — Chi tiết: [document-management-api.md](./document-management-api.md)

| # | Method | Endpoint | Auth | Thành công | Mô tả |
|---|---|---|---|---|---|
| 8 | `POST` | `/api/v1/documents` | JWT | `201` | Upload 1 PDF (`multipart/form-data`: `file`, tùy chọn `title`; tối đa `20 MB`), tự kích hoạt xử lý sau commit |
| 9 | `GET` | `/api/v1/documents` | JWT | `200` | Danh sách tài liệu (`page`, `size`, `keyword`, `status`, `subjectId`, `uncategorized`, `sort`) → `PageResponse<DocumentResponse>` |
| 10 | `GET` | `/api/v1/documents/{id}` | JWT | `200` | Chi tiết metadata tài liệu (ẩn `filePath`) → `DocumentResponse` |
| 11 | `PATCH` | `/api/v1/documents/{id}` | JWT | `200` | Cập nhật `title` → `DocumentResponse` |
| 12 | `GET` | `/api/v1/documents/{id}/preview` | JWT | `200`/`206` | Stream PDF `inline`, hỗ trợ header `Range: bytes=...` |
| 13 | `GET` | `/api/v1/documents/{id}/download` | JWT | `200` | Tải PDF `attachment` (RFC 5987 UTF-8 `filename*=UTF-8''...`) |
| 14 | `GET` | `/api/v1/documents/{id}/status` | JWT | `200` | Đọc trạng thái xử lý chỉ-đọc từ PostgreSQL → `DocumentStatusResponse` |
| 15 | `DELETE` | `/api/v1/documents/{id}` | JWT | `204` | Xóa tài liệu + file PDF + vector Qdrant (`409` nếu `PROCESSING`, `503` nếu Qdrant lỗi); bảo toàn `MessageSource` snapshot |

### Nhóm 3: Document Processing (2 API) — Chi tiết: [document-processing-api.md](./document-processing-api.md)

| # | Method | Endpoint | Auth | Thành công | Mô tả |
|---|---|---|---|---|---|
| 16 | `POST` | `/api/v1/documents/{id}/process` | JWT | `202` | Kích hoạt xử lý bất đồng bộ cho tài liệu `UPLOADED` → `DocumentProcessingResponse` |
| 17 | `POST` | `/api/v1/documents/{id}/retry` | JWT | `202` | Xử lý lại tài liệu `FAILED` (tăng `processingVersion`, dọn vector cũ) → `DocumentProcessingResponse` |

### Nhóm 4: Conversation Management (5 API) — Chi tiết: [conversation-management-api.md](./conversation-management-api.md)

| # | Method | Endpoint | Auth | Thành công | Mô tả |
|---|---|---|---|---|---|
| 18 | `POST` | `/api/v1/conversations` | JWT | `201` | Tạo hội thoại với `documentId` hoặc `documentIds` (tối đa `10` tài liệu `READY`, tùy chọn `title`) → `ChatSessionResponse` |
| 19 | `GET` | `/api/v1/conversations` | JWT | `200` | Danh sách hội thoại (`page`, `size`, `keyword`, `documentId`, `sort` mặc định `updatedAt,desc`) → `PageResponse<ChatSessionResponse>` |
| 20 | `GET` | `/api/v1/conversations/{id}` | JWT | `200` | Chi tiết metadata hội thoại & tài liệu liên kết (không gồm lịch sử tin nhắn) → `ChatSessionResponse` |
| 21 | `PATCH` | `/api/v1/conversations/{id}` | JWT | `200` | Đổi tên hội thoại (`title`) → `ChatSessionResponse` |
| 22 | `DELETE` | `/api/v1/conversations/{id}` | JWT | `204` | Xóa hội thoại + messages + sources (`ON DELETE CASCADE`), giữ nguyên PDF & Qdrant |

### Nhóm 5: Chat & RAG (5 API) — Chi tiết: [chat-rag-api.md](./chat-rag-api.md)

| # | Method | Endpoint | Auth | Thành công | Mô tả |
|---|---|---|---|---|---|
| 23 | `POST` | `/api/v1/conversations/{id}/messages` | JWT | `201` | Gửi câu hỏi (`content`), chạy RAG (1 hoặc nhiều tài liệu `READY`) → `ChatMessageResponse` (`ASSISTANT` kèm `sources`) |
| 24 | `GET` | `/api/v1/conversations/{id}/messages` | JWT | `200` | Lịch sử tin nhắn phân trang (`page`, `size`, `sort` mặc định `messageOrder,asc`) → `PageResponse<ChatMessageResponse>` |
| 25 | `GET` | `/api/v1/messages/{id}` | JWT | `200` | Chi tiết 1 tin nhắn kèm `sources` → `ChatMessageResponse` |
| 26 | `GET` | `/api/v1/messages/{id}/sources` | JWT | `200` | Danh sách nguồn trích dẫn đã lưu của tin nhắn → `List<MessageSourceResponse>` |
| 27 | `POST` | `/api/v1/messages/{id}/regenerate` | JWT | `200` | Tạo lại câu trả lời cho tin nhắn `ASSISTANT` gần nhất theo phạm vi tài liệu hiện tại → `ChatMessageResponse` |

### Nhóm 6: Document Summary (3 API) — Chi tiết: [document-summary-api.md](./document-summary-api.md)

| # | Method | Endpoint | Auth | Thành công | Mô tả |
|---|---|---|---|---|---|
| 28 | `POST` | `/api/v1/documents/{id}/summary` | JWT | `201`/`200` | Tạo mới (`201`), trả cache (`200`) hoặc tạo lại (`regenerate=true`, `summaryType=SHORT\|DETAILED\|KEY_POINTS`) → `DocumentSummaryResponse` |
| 29 | `GET` | `/api/v1/documents/{id}/summary` | JWT | `200` | Xem bản tóm tắt đã lưu (chỉ đọc DB, tùy chọn `?summaryType=`) → `DocumentSummaryResponse` |
| 30 | `DELETE` | `/api/v1/documents/{id}/summary` | JWT | `204` | Xóa bản tóm tắt (tùy chọn `?summaryType=`), giữ nguyên tài liệu & vector |

### Nhóm 7: Subject Management (6 API) — Chi tiết: [subject-management-api.md](./subject-management-api.md)

| # | Method | Endpoint | Auth | Thành công | Mô tả |
|---|---|---|---|---|---|
| 31 | `POST` | `/api/v1/subjects` | JWT | `201` | Tạo môn học (`name`, tùy chọn `description`; `409` nếu trùng tên cùng user) → `SubjectResponse` |
| 32 | `GET` | `/api/v1/subjects` | JWT | `200` | Danh sách môn học (`page`, `size`, `keyword`, `sort` mặc định `name,asc`) kèm `documentCount` → `PageResponse<SubjectResponse>` |
| 33 | `GET` | `/api/v1/subjects/{id}` | JWT | `200` | Chi tiết môn học + `documentCount` → `SubjectResponse` |
| 34 | `PATCH` | `/api/v1/subjects/{id}` | JWT | `200` | Cập nhật `name` và/hoặc `description` (`""` xóa mô tả) → `SubjectResponse` |
| 35 | `DELETE` | `/api/v1/subjects/{id}` | JWT | `204` | Xóa môn học, tự đưa tài liệu về chưa phân loại (`ON DELETE SET NULL`) |
| 36 | `PATCH` | `/api/v1/documents/{id}/subject` | JWT | `200` | Gán/đổi/bỏ phân loại môn học (`subjectId` hoặc `null`) → `DocumentResponse` |

### Nhóm 8: Multi-Document RAG (2 API) — Chi tiết: [multi-document-rag-api.md](./multi-document-rag-api.md)

| # | Method | Endpoint | Auth | Thành công | Mô tả |
|---|---|---|---|---|---|
| 37 | `GET` | `/api/v1/conversations/{id}/documents` | JWT | `200` | Lấy danh sách tài liệu hiện đang liên kết với hội thoại → `List<ConversationDocumentSummary>` |
| 38 | `PUT` | `/api/v1/conversations/{id}/documents` | JWT | `200` | Thay thế toàn bộ danh sách tài liệu `READY` (`documentIds`, tối đa `10`) → `List<ConversationDocumentSummary>` |

*(Endpoint sức khỏe hạ tầng: `GET /actuator/health` là public để kiểm tra backend đang chạy.)*

---

## 3. Hợp đồng DTO & Trường Nullable cho Android Kotlin Data Classes

| DTO | Trường bắt buộc (Non-null) | Trường có thể `null` (Nullable) |
|---|---|---|
| `AuthResponse` | `accessToken`, `refreshToken`, `tokenType` (`"Bearer"`), `expiresIn` (`Long` giây, mặc định `900`) | *(không)* |
| `UserResponse` | `id`, `fullName`, `email`, `role`, `isActive`, `createdAt`, `updatedAt` | *(không)* |
| `DocumentResponse` | `id`, `title`, `fileName`, `fileSize`, `contentType`, `totalChunks`, `processingVersion`, `status`, `createdAt`, `updatedAt` | `totalPages`, `subjectId`, `processedAt` |
| `DocumentStatusResponse` | `documentId`, `status`, `totalChunks`, `processingVersion`, `updatedAt` | `errorMessage`, `totalPages`, `processedAt` |
| `DocumentProcessingResponse` | `documentId`, `status`, `processingVersion` | *(không)* |
| `DocumentSummaryResponse` | `id`, `documentId`, `summaryType`, `content`, `modelName`, `processingVersion`, `stale`, `createdAt`, `updatedAt` | *(không)* |
| `SubjectResponse` | `id`, `name`, `documentCount`, `createdAt`, `updatedAt` | `description` |
| `ChatSessionResponse` | `id`, `title`, `documentIds`, `documents`, `messageCount`, `createdAt`, `updatedAt` | `documentId`, `document` *(null nếu toàn bộ tài liệu đã bị xóa)* |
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

### 4.2. Upload PDF (`POST /api/v1/documents`)
- Dùng Retrofit `@Multipart` với `RequestBody` đọc stream từ `ContentResolver.openInputStream(uri)` (MIME `application/pdf`), tránh đọc cả file `20 MB` vào RAM.
- Xử lý rõ mã lỗi: `413 STORAGE_413_FILE_TOO_LARGE` (> 20 MB), `415 STORAGE_415_FILE_TYPE` (không phải PDF), `400 STORAGE_400_INVALID_PDF` (PDF hỏng/giả mạo).

### 4.3. Preview & Download PDF
- **Preview (`GET /api/v1/documents/{id}/preview`):** Bắt buộc gửi `Authorization: Bearer <token>` (không mở trực tiếp URL trần trong trình duyệt ngoài vì không có header auth). Khuyến nghị tải về `context.cacheDir` bằng OkHttp rồi render bằng `android.graphics.pdf.PdfRenderer` trong Compose, hoặc dùng `Range: bytes=...` khi cần tải từng phần.
- **Download (`GET /api/v1/documents/{id}/download`):** Stream response body qua OkHttp sang `MediaStore` (`Downloads`), đọc tên file Unicode từ `filename*=UTF-8''...` trong `Content-Disposition`.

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

# 3. Nạp biến môi trường (ví dụ từ Windows User Env + OpenRouter) và chạy Backend profile dev
$env:DB_PASSWORD = [Environment]::GetEnvironmentVariable("DB_PASSWORD", "User")
$env:JWT_SECRET = [Environment]::GetEnvironmentVariable("JWT_SECRET", "User")
$env:OPENROUTER_API_KEY = "<your-openrouter-api-key>"
$env:OPENROUTER_MODEL = "<your-openrouter-model>"
cd D:\StudyMind\backend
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
- Vì kết nối local dùng HTTP (cleartext), bật `android:usesCleartextTraffic="true"` **chỉ trong `src/debug/AndroidManifest.xml`** (hoặc `network_security_config.xml` chỉ cho phép `10.0.2.2` và `localhost`), tuyệt đối không bật cleartext cho bản release/production.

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
