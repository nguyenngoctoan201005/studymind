# StudyMind Backend – Subject Management API Documentation

Tài liệu đặc tả 6 API mới thuộc nhóm **Subject Management** và phần mở rộng lọc theo môn học trên `GET /api/v1/documents` của StudyMind Backend (Kotlin, Spring Boot 4.2.0, Spring Security 7.2.0 JWT, PostgreSQL 17.12).

---

## 1. Danh sách API

Tất cả endpoint bắt buộc **Bearer JWT Access Token** (`Authorization: Bearer <accessToken>`) và kiểm tra quyền sở hữu. Tài nguyên không tồn tại hoặc thuộc người dùng khác đều trả `404` (`SUBJECT_404` hoặc `DOC_404`). Nhóm API này không gọi Ollama, OpenRouter hay Qdrant.

| Method | Endpoint | Chức năng | HTTP Status |
|---|---|---|---|
| `POST` | `/api/v1/subjects` | Tạo môn học mới cho người dùng hiện tại | `201`, `400`, `401`, `409` |
| `GET` | `/api/v1/subjects` | Danh sách môn học (tìm kiếm, phân trang, sắp xếp, `documentCount`) | `200`, `400`, `401` |
| `GET` | `/api/v1/subjects/{id}` | Chi tiết metadata môn học và số lượng tài liệu | `200`, `401`, `404` |
| `PATCH` | `/api/v1/subjects/{id}` | Cập nhật `name`, `description`, `examDate` (`clearExamDate`) và/hoặc `targetWeeklyMinutes` | `200`, `400`, `401`, `404`, `409` |
| `DELETE` | `/api/v1/subjects/{id}` | Xóa môn học và bỏ phân loại tài liệu liên kết (`ON DELETE SET NULL`) | `204`, `401`, `404` |
| `PATCH` | `/api/v1/documents/{id}/subject` | Gán, đổi hoặc bỏ phân loại môn học (`subjectId = null`) của tài liệu | `200`, `400`, `401`, `404` |
| `GET` | `/api/v1/documents` *(mở rộng)* | Bổ sung `subjectId` và `uncategorized=true` kết hợp `keyword`, `status`, `page`, `size`, `sort` | `200`, `400`, `401`, `404` |

---

## 2. Cấu trúc Response (`SubjectResponse`)

```json
{
  "id": "4c92a6d1-7b1f-4e82-9a3e-01b2c3d4e5f6",
  "name": "Giải tích 1",
  "description": "Môn toán đại cương học kỳ 1",
  "examDate": "2027-01-15",
  "daysUntilExam": 30,
  "targetWeeklyMinutes": 180,
  "documentCount": 4,
  "createdAt": "2026-12-01T09:30:00Z",
  "updatedAt": "2026-12-01T09:30:00Z"
}
```

- Không nhúng danh sách tài liệu trong `SubjectResponse`; sử dụng `GET /api/v1/documents?subjectId={id}` để tải danh sách tài liệu phân trang của môn học.

---

## 3. Chi tiết từng Endpoint

### 3.1. `POST /api/v1/subjects`
- **Request Body (`CreateSubjectRequest`):**
  ```json
  {
    "name": "Giải tích 1",
    "description": "Môn toán đại cương",
    "examDate": "2027-01-15",
    "targetWeeklyMinutes": 240
  }
  ```
  - `name`: bắt buộc, chuẩn hóa khoảng trắng và trim, độ dài `1..150` ký tự (`ck_subjects_name_not_blank`).
  - `description`: tùy chọn, tối đa `2000` ký tự (chuỗi rỗng chuyển thành `null`).
  - `examDate`: tùy chọn (`YYYY-MM-DD`).
  - `targetWeeklyMinutes`: tùy chọn (`15..10080`, mặc định `180`).
- **Tính duy nhất:** Trùng tên không phân biệt hoa thường trong cùng người dùng trả `409 SUBJECT_409`. Xử lý an toàn cả trường hợp request đồng thời bằng ràng buộc duy nhất `uk_subjects_user_name(user_id, name)`. Người dùng khác vẫn được tạo môn học trùng tên.
- **Response:** `201 Created` + header `Location: /api/v1/subjects/{id}` + `ApiResponse<SubjectResponse>`.

### 3.2. `GET /api/v1/subjects`
- **Query Params:**
  - `page` *(mặc định `0`, `>= 0`)*
  - `size` *(mặc định `20`, tối đa `100`)*
  - `keyword` *(tùy chọn)*: Tìm không phân biệt hoa thường trên `name` và `description` (escape `%`, `_`, `\`).
  - `sort` *(mặc định `name,asc`)*: Whitelist `name`, `createdAt`, `updatedAt` + tie-breaker `id`.
- **Hiệu năng:** Tính `documentCount` cho cả trang bằng 1 truy vấn `GROUP BY` (`countByUserIdAndSubjectIdIn`), không N+1 query.

### 3.3. `GET /api/v1/subjects/{id}`
- Trả `ApiResponse<SubjectResponse>` kèm `documentCount`; `404 SUBJECT_404` nếu không tồn tại hoặc không thuộc sở hữu.

### 3.4. `PATCH /api/v1/subjects/{id}`
- **Request Body (`UpdateSubjectRequest`):**
  ```json
  {
    "name": "Giải tích 1 nâng cao",
    "description": "Cập nhật đề cương",
    "examDate": "2027-01-20",
    "clearExamDate": false,
    "targetWeeklyMinutes": 300
  }
  ```
- Hỗ trợ PATCH: bỏ qua trường `null`; truyền `"description": ""` để xóa mô tả về `null`; truyền `"clearExamDate": true` để xóa ngày thi về `null`; kiểm tra trùng tên (`409 SUBJECT_409`); bỏ qua mọi trường nội bộ (`userId`, `id`).

### 3.5. `DELETE /api/v1/subjects/{id}`
- Xóa môn học trong transaction; khóa ngoại `fk_documents_subject` (`ON DELETE SET NULL`) tự động đưa toàn bộ tài liệu thuộc môn học về trạng thái chưa phân loại (`subject_id = NULL`).
- **Không** xóa tài liệu, file PDF, vector Qdrant, bản tóm tắt hay lịch sử hội thoại.
- **Response:** `204 No Content`.

### 3.6. `PATCH /api/v1/documents/{id}/subject`
- **Request Body (`AssignDocumentSubjectRequest`):**
  ```json
  {
    "subjectId": "4c92a6d1-7b1f-4e82-9a3e-01b2c3d4e5f6"
  }
  ```
  - Truyền `"subjectId": null` để bỏ phân loại môn học.
- Kiểm tra đồng thời quyền sở hữu tài liệu (`404 DOC_404`) và quyền sở hữu môn học (`404 SUBJECT_404`).
- Chỉ cập nhật quan hệ Document–Subject, **không** thay đổi `status`, `processingVersion`, `totalChunks` và không chạy lại Embedding.

### 3.7. Mở rộng `GET /api/v1/documents`
- Bổ sung 2 query parameter:
  - `subjectId` *(UUID, tùy chọn)*: Lọc tài liệu thuộc môn học của người dùng hiện tại (trả `404 SUBJECT_404` nếu `subjectId` không tồn tại hoặc thuộc người dùng khác).
  - `uncategorized` *(boolean, mặc định `false`)*: Khi `true`, chỉ trả tài liệu chưa được phân loại (`subject_id IS NULL`).
- Nếu truyền đồng thời cả `subjectId` và `uncategorized=true` → trả `400 COMMON_400`.
- Kết hợp hoàn toàn với `keyword`, `status`, `page`, `size` và `sort` hiện có.
