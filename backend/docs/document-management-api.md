# StudyMind Backend – Document Management API Documentation

Tài liệu đặc tả **10 REST API** thuộc nhóm **Document Management & Reader** (`/api/v1/documents`, cùng 3 API mở rộng `/subject`, `/process`, `/retry` thuộc nhóm Subject & Processing) của StudyMind Backend — hỗ trợ đa định dạng **PDF, PPTX, DOCX** (Spring Boot 4.2.0, Kotlin, Spring Security 7.2.0 OAuth2 Resource Server + HS256 JWT, PostgreSQL 17.12, Apache PDFBox 3.0.8, Apache POI 5.4.1, Local File Storage).

---

## 1. Xác thực, Phân quyền & Quy ước chung

### 1.1. Xác thực (Authentication)
Tất cả endpoint dưới `/api/v1/documents/**` đều yêu cầu **Bearer Access Token** hợp lệ:

```http
Authorization: Bearer <accessToken>
```

- Thiếu token, token sai định dạng, sai chữ ký hoặc hết hạn trả về `401 Unauthorized` với mã lỗi `AUTH_401` (hoặc `AUTH_401_TOKEN_EXPIRED` / `AUTH_401_TOKEN_INVALID`).
- Danh tính người dùng được trích xuất trực tiếp từ `SecurityUser` (`@AuthenticationPrincipal`), không nhận `userId` từ client.

### 1.2. Cô lập quyền sở hữu (Ownership / Chống BOLA–IDOR)
- Mọi truy vấn và thao tác theo `{id}` đều kiểm tra đồng thời `document.id = :id AND document.user_id = :currentUserId`.
- Khi tài liệu không tồn tại **hoặc** thuộc người dùng khác, hệ thống đều trả về `404 Not Found` (`DOC_404`) để không làm lộ sự tồn tại của tài nguyên người dùng khác.

### 1.3. Bảo mật đường dẫn & Metadata
- Đường dẫn lưu trữ nội bộ (`filePath`) **không bao giờ** xuất hiện trong response JSON hay thông báo lỗi.
- Tên file vật lý trên ổ đĩa được sinh bằng UUID v4 dưới thư mục `<upload-dir>/<userId>/<uuid>.<ext>` (`.pdf`, `.pptx`, hoặc `.docx`).
- Mọi đường dẫn được kiểm tra chống Path Traversal và Symlink Escape bằng `toRealPath()`.

### 1.4. Định dạng phản hồi chuẩn

**Thành công (`ApiResponse<T>`):**
```json
{
  "success": true,
  "message": "Document retrieved successfully",
  "data": { },
  "timestamp": "2026-12-01T04:00:00Z"
}
```

**Phân trang (`PageResponse<T>` nằm trong `data`):**
```json
{
  "content": [ ],
  "page": 0,
  "size": 20,
  "totalElements": 3,
  "totalPages": 1,
  "first": true,
  "last": true
}
```

**Lỗi (`ErrorResponse`):**
```json
{
  "success": false,
  "code": "DOC_404",
  "message": "Document not found",
  "status": 404,
  "path": "/api/v1/documents/00000000-0000-0000-0000-000000000000",
  "timestamp": "2026-12-01T04:00:00Z"
}
```

### 1.5. Trạng thái tài liệu thực tế (`DocumentStatus`)

| Trạng thái | Ý nghĩa |
|---|---|
| `UPLOADED` | Tài liệu đã upload và lưu thành công; chưa chạy pipeline xử lý AI/RAG. |
| `PROCESSING` | Tài liệu đang được xử lý trích xuất/chunking/embedding (Giai đoạn 4). |
| `READY` | Tài liệu đã xử lý xong, có `totalPages > 0`, `totalChunks > 0`, `processedAt != null`. |
| `FAILED` | Quá trình xử lý thất bại; `errorMessage` lưu nguyên nhân tóm tắt. |

---

## 2. Cấu trúc DTO

### 2.1. `DocumentResponse`
```json
{
  "id": "8d4c73b0-1b2c-4f25-9a21-5f4c8c9e0b11",
  "title": "Giáo trình Giải tích 1",
  "fileName": "giao-trinh-giai-tich-1.pdf",
  "fileSize": 1048576,
  "contentType": "application/pdf",
  "sourceFormat": "PDF",
  "totalPages": 120,
  "totalChunks": 0,
  "processingVersion": 1,
  "status": "UPLOADED",
  "subjectId": null,
  "processedAt": null,
  "lastReadPage": null,
  "maxReadPage": 0,
  "readingProgressPercent": 0,
  "lastOpenedAt": null,
  "createdAt": "2026-12-01T04:00:00Z",
  "updatedAt": "2026-12-01T04:00:00Z"
}
```

### 2.2. `DocumentStatusResponse`
```json
{
  "documentId": "8d4c73b0-1b2c-4f25-9a21-5f4c8c9e0b11",
  "status": "UPLOADED",
  "errorMessage": null,
  "totalPages": 120,
  "totalChunks": 0,
  "processingVersion": 1,
  "processedAt": null,
  "updatedAt": "2026-12-01T04:00:00Z"
}
```

---

## 3. Chi tiết các Endpoint

### 3.1. Upload Document (PDF / PPTX / DOCX)
- **Endpoint:** `POST /api/v1/documents`
- **Content-Type:** `multipart/form-data`
- **Form fields:**
  - `file` *(bắt buộc)*: Tệp **PDF (`.pdf`), PowerPoint (`.pptx`), hoặc Word (`.docx`)** duy nhất.
  - `title` *(tùy chọn, tối đa 255 ký tự)*: Tiêu đề tài liệu. Nếu bỏ trống hoặc chỉ gồm khoảng trắng, hệ thống tự tạo từ `fileName` đã chuẩn hóa và loại bỏ đuôi file.
- **Giới hạn & kiểm tra an toàn (từ `application.yml`):**
  - Dung lượng file tối đa: `20 MB` (`app.storage.max-file-size-bytes: 20971520`, `spring.servlet.multipart.max-file-size: 20MB`, `max-request-size: 25MB`).
  - Kiểm tra rỗng (`400 STORAGE_400_EMPTY_FILE`), vượt dung lượng (`413 STORAGE_413_FILE_TOO_LARGE`).
  - Kiểm tra đuôi file (`.pdf`, `.pptx`, `.docx`), MIME type và chữ ký thực tế (`%PDF-` cho PDF; ZIP/OOXML structure cho PPTX/DOCX) (`415 STORAGE_415_FILE_TYPE`).
  - Kiểm tra cấu trúc tệp thực tế bằng Apache PDFBox (PDF) hoặc Apache POI (PPTX/DOCX) (`400 STORAGE_400_INVALID_PDF` nếu file hỏng hoặc giả mạo header).
  - Tự động dọn file vật lý nếu transaction PostgreSQL rollback (`TransactionSynchronization.afterCompletion`).
  - **Tự động kích hoạt xử lý bất đồng bộ (Giai đoạn 4):** Sau khi transaction upload **commit thành công** (`@TransactionalEventListener(AFTER_COMMIT)`), hệ thống tự động đưa tài liệu vào pipeline trích xuất & embedding mà không làm request HTTP `201` phải chờ Ollama/Qdrant. Nếu hàng đợi tạm đầy, tài liệu vẫn giữ an toàn ở `UPLOADED` để gọi `POST /api/v1/documents/{id}/process`.
- **Response:** `201 Created` + header `Location: /api/v1/documents/{id}` + `ApiResponse<DocumentResponse>`.

---

### 3.2. Danh sách tài liệu (Tìm kiếm, Lọc, Phân trang, Sắp xếp)
- **Endpoint:** `GET /api/v1/documents`
- **Query parameters:**
  - `page` *(mặc định `0`)*: Số trang (0-based, `>= 0`).
  - `size` *(mặc định `20`, tối đa `100`)*: Số bản ghi mỗi trang (`1..100`).
  - `keyword` *(tùy chọn)*: Tìm kiếm không phân biệt hoa thường trên `title` và `fileName`. Các ký tự đặc biệt SQL LIKE (`%`, `_`, `\`) được escape an toàn.
  - `status` *(tùy chọn)*: Lọc theo `DocumentStatus` (`UPLOADED`, `PROCESSING`, `READY`, `FAILED`).
  - `subjectId` *(tùy chọn, UUID)*: Lọc tài liệu thuộc môn học của người dùng hiện tại (`404 SUBJECT_404` nếu môn học không tồn tại hoặc thuộc user khác).
  - `uncategorized` *(mặc định `false`)*: Khi `true`, chỉ trả tài liệu chưa phân loại môn học (`subjectId == null`). Không được dùng đồng thời với `subjectId` (`400 COMMON_400`).
  - `sort` *(mặc định `createdAt,desc`)*: Định dạng `field,direction`.
    - Whitelist `field`: `title`, `createdAt`, `updatedAt`, `fileSize`.
    - `direction`: `asc` hoặc `desc`.
    - Luôn tự động bổ sung tie-breaker theo `id` cùng chiều để phân trang ổn định (deterministic).
- **Response:** `200 OK` + `ApiResponse<PageResponse<DocumentResponse>>`.
- **Lỗi phổ biến:** `400 COMMON_400`, `400 COMMON_400_PAGINATION`, `400 COMMON_400_SORT`, `400 DOC_400_STATUS`, `401 AUTH_401`, `404 SUBJECT_404`.

---

### 3.3. Chi tiết tài liệu
- **Endpoint:** `GET /api/v1/documents/{id}`
- **Path parameter:** `id` (UUID).
- **Response:** `200 OK` + `ApiResponse<DocumentResponse>`.
- **Lỗi:** `400` (UUID sai định dạng), `401`, `404 DOC_404` (không tồn tại hoặc không thuộc sở hữu).

---

### 3.4. Cập nhật thông tin tài liệu (Partial Update)
- **Endpoint:** `PATCH /api/v1/documents/{id}`
- **Content-Type:** `application/json`
- **Request Body (`UpdateDocumentRequest`):**
  ```json
  {
    "title": "Giải tích 1 – Chương 1 đến 4"
  }
  ```
- **Quy tắc:**
  - Hỗ trợ đúng ngữ nghĩa PATCH: nếu `title` là `null` hoặc body là `{}` thì giữ nguyên `title` hiện tại.
  - Nếu `title` được truyền, sau khi trim phải có độ dài `1..255` ký tự (trống trả `400 COMMON_400_VALIDATION`).
  - Chỉ `title` được phép sửa ở giai đoạn này (`documents` không có cột `description`; các trường như `status`, `filePath`, `fileSize`, `totalChunks`, `userId` bị bỏ qua để chống Mass Assignment).
- **Response:** `200 OK` + `ApiResponse<DocumentResponse>`.

---

### 3.5. Xem trước tài liệu (Preview)
- **Endpoint:** `GET /api/v1/documents/{id}/preview`
- **Headers tùy chọn:** `Range: bytes=<start>-<end>` (hỗ trợ stream từng phần).
- **Response Headers:**
  - `Content-Type`: đúng MIME gốc theo `sourceFormat` (`application/pdf`, `application/vnd.openxmlformats-officedocument.presentationml.presentation`, hoặc `application/vnd.openxmlformats-officedocument.wordprocessingml.document`)
  - `Content-Disposition: inline; filename="..."; filename*=UTF-8''...`
  - `Content-Length: <bytes>` (với `200 OK`) hoặc `Content-Range` (với `206 Partial Content`)
  - `Accept-Ranges: bytes`
  - `X-Content-Type-Options: nosniff`
  - `Cache-Control: no-store, private`
- **Status Codes:** `200 OK`, `206 Partial Content`, `401`, `404` (`DOC_404` hoặc `STORAGE_404` nếu file vật lý không tồn tại), `416 Range Not Satisfiable`, `500`.

---

### 3.6. Tải xuống tài liệu (Download)
- **Endpoint:** `GET /api/v1/documents/{id}/download`
- **Response Headers:**
  - `Content-Type`: đúng MIME gốc theo `sourceFormat` (`.pdf`, `.pptx`, `.docx`)
  - `Content-Disposition: attachment; filename="..."; filename*=UTF-8''...` (an toàn với tên file tiếng Việt / Unicode theo RFC 5987, giữ đúng đuôi gốc)
  - `Content-Length: <bytes>`
  - `X-Content-Type-Options: nosniff`
  - `Cache-Control: no-store, private`
- **Status Codes:** `200 OK`, `401`, `404` (`DOC_404` / `STORAGE_404`), `500`.

---

### 3.7. Lấy nội dung trang đã trích xuất (Structured Reader cho PPTX / DOCX / PDF)
- **Endpoint:** `GET /api/v1/documents/{id}/pages`
- **Response (`200 OK`):** `ApiResponse<DocumentPagesResponse>` gồm `documentId`, `title`, `sourceFormat`, `totalPages`, và danh sách `pages` (`pageNumber`, `pageTitle`, `content`) đọc từ `document_extracted_pages` (hỗ trợ hiển thị có cấu trúc trên Android cho PPTX/DOCX).

---

### 3.8. Cập nhật tiến độ đọc (Reading Progress)
- **Endpoint:** `PATCH /api/v1/documents/{id}/reading-progress`
- **Request Body (`UpdateReadingProgressRequest`):** `{ "pageNumber": 5, "readingSecondsDelta": 45 }`
- **Hành vi:** Cập nhật `lastReadPage`, `maxReadPage`, `lastOpenedAt` trên `documents` và cộng dồn thống kê học tập vào `daily_study_stats`.
- **Response:** `200 OK` + `ApiResponse<DocumentResponse>`.

---

### 3.9. Kiểm tra trạng thái xử lý tài liệu
- **Endpoint:** `GET /api/v1/documents/{id}/status`
- **Hành vi:** Chỉ đọc (`@Transactional(readOnly = true)`) từ PostgreSQL, không thay đổi trạng thái và không gọi AI/Qdrant.
- **Response:** `200 OK` + `ApiResponse<DocumentStatusResponse>`.
- **Status Codes:** `200 OK`, `401`, `404 DOC_404`.

---

### 3.10. Xóa tài liệu
- **Endpoint:** `DELETE /api/v1/documents/{id}`
- **Quy tắc an toàn & đồng bộ PostgreSQL – Qdrant – Filesystem:**
  1. Kiểm tra quyền sở hữu kèm khóa dòng ghi (`SELECT ... FOR UPDATE`) để đồng bộ với `/process` và `/retry` (`404 DOC_404`).
  2. Nếu `status == PROCESSING` → trả `409 Conflict` (`DOC_409_PROCESSING`).
  3. Với tài liệu `READY`, `FAILED`, `totalChunks > 0` hoặc `processingVersion > 1`, xóa toàn bộ vector Qdrant khớp đồng thời `(document_id, user_id)` trong `document_chunks`. Nếu Qdrant tạm lỗi → trả **`503 VECTOR_503`**, giữ nguyên DB và PDF.
  4. Di chuyển tạm file vật lý vào `.trash/` trong vùng lưu trữ (**staged delete**), sau đó xóa bản ghi PostgreSQL trong transaction:
     - Nếu DB **commit thành công**: xóa vĩnh viễn file trong `.trash/` (`afterCompletion(STATUS_COMMITTED)`).
     - Nếu DB **rollback**: tự động khôi phục file về đúng vị trí ban đầu (`restoreStagedFile`), và nếu vector đã bị xóa trước khi rollback thì chạy compensation chuyển tài liệu sang `FAILED` (`totalChunks = 0`, `processedAt = null`) để không tồn tại trạng thái `READY` giả.
     - Nếu file vật lý đã bị mất sẵn trên ổ đĩa: ghi log cảnh báo và vẫn xóa sạch metadata DB để tránh bản ghi rác.
  5. Ảnh hưởng khóa ngoại PostgreSQL:
     - `document_summaries` & `chat_session_documents`: `ON DELETE CASCADE`.
     - `message_sources.document_id`: `ON DELETE SET NULL` — bảo toàn lịch sử chat và Citation Snapshot (`document_name`, `page_number`, `excerpt`).
- **Response:** `204 No Content` (body rỗng).
- **Status Codes:** `204`, `401`, `404`, `409`, `503` (`VECTOR_503`), `500`.

---

## 4. Bảng tổng hợp mã lỗi Document & Storage

| HTTP Status | Error Code | Mô tả |
|---|---|---|
| `400` | `COMMON_400_PARAM` | Thiếu part `file` hoặc tham số bắt buộc |
| `400` | `COMMON_400_VALIDATION` | `title` rỗng khi cập nhật hoặc vượt 255 ký tự |
| `400` | `COMMON_400_PAGINATION` | `page < 0` hoặc `size` ngoài khoảng `1..100` |
| `400` | `COMMON_400_SORT` | Trường sắp xếp ngoài whitelist hoặc chiều không hợp lệ |
| `400` | `DOC_400_STATUS` | Giá trị `status` không thuộc `DocumentStatus` |
| `400` | `STORAGE_400_EMPTY_FILE` | File tải lên có kích thước 0 byte |
| `400` | `STORAGE_400_INVALID_PDF` | File có cấu trúc PDF/PPTX/DOCX bị hỏng hoặc không hợp lệ |
| `401` | `AUTH_401` | Chưa xác thực hoặc JWT không hợp lệ |
| `404` | `DOC_404` | Tài liệu không tồn tại hoặc không thuộc người dùng hiện tại |
| `404` | `STORAGE_404` | Không tìm thấy file vật lý trên ổ đĩa |
| `409` | `DOC_409_PROCESSING` | Không thể xóa tài liệu đang ở trạng thái `PROCESSING` |
| `409` | `DOC_409_DELETE` | Xung đột trạng thái khi xóa dữ liệu chỉ mục của tài liệu |
| `413` | `STORAGE_413_FILE_TOO_LARGE` | File vượt giới hạn `20 MB` |
| `415` | `STORAGE_415_FILE_TYPE` | Chỉ hỗ trợ định dạng PDF, PPTX và DOCX |
| `416` | `Range Not Satisfiable` | Header `Range` vượt ngoài kích thước file |
| `500` | `STORAGE_500` | Lỗi I/O hệ thống lưu trữ |

---

## 5. Hướng dẫn tích hợp Android Frontend (Kotlin / Retrofit / Jetpack Compose)

1. **Upload tài liệu (`@Multipart`):**
   - Dùng `RequestBody` streaming từ `ContentResolver.openInputStream(uri)` với đúng MIME (`application/pdf`, `...presentationml.presentation`, `...wordprocessingml.document`) để tránh đọc cả file 20MB vào RAM.
   - Đính kèm part `file` và tùy chọn `title` (`MultipartBody.Part` / `@Part("title")`).
   - Đọc mã `413` để nhắc người dùng giới hạn `20 MB`, `415`/`400` khi tệp hỏng hoặc sai định dạng.
2. **Xem trước, Đọc có cấu trúc & Tải xuống:**
   - Gửi kèm header `Authorization: Bearer <accessToken>` bằng OkHttp `Authenticator`/`Interceptor`.
   - Với PDF, dùng `GET /api/v1/documents/{id}/preview` (hỗ trợ `Range: bytes=...`) tải về cache nội bộ rồi hiển thị bằng `PdfRenderer`; với PPTX/DOCX, dùng `GET /api/v1/documents/{id}/pages` để hiển thị trình đọc có cấu trúc.
   - Với `GET /api/v1/documents/{id}/download`, phân tích `filename*=UTF-8''...` trong `Content-Disposition` và giữ nguyên đuôi gốc + `Content-Type` thực tế khi lưu vào `MediaStore`.
3. **Phân trang & tìm kiếm:**
   - Sử dụng `PagingSource` với `page` (0-based), `size = 20`, debounce ô tìm kiếm `keyword`, và xử lý `last == true` để dừng tải trang tiếp theo.

---

## 6. Liên kết các nhóm API mở rộng

- **Document Processing & Embedding:** `POST /api/v1/documents/{id}/process`, `POST /api/v1/documents/{id}/retry` — xem [document-processing-api.md](./document-processing-api.md).
- **Document Summary:** `POST/GET/DELETE /api/v1/documents/{id}/summary` — xem [document-summary-api.md](./document-summary-api.md).
- **Subject Assignment:** `PATCH /api/v1/documents/{id}/subject` và quản lý môn học `/api/v1/subjects` — xem [subject-management-api.md](./subject-management-api.md).
