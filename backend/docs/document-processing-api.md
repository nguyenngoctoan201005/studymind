# StudyMind Backend – Document Processing & Embedding API Documentation

Tài liệu đặc tả **Document Processing & Embedding Pipeline** của StudyMind Backend — hỗ trợ đa định dạng **PDF, PPTX, DOCX** (Kotlin, JDK 21, Spring Boot 4.2.0, Apache PDFBox 3.0.8, Apache POI 5.4.1, Spring AI 2.1.0, Ollama `bge-m3`, Qdrant 1.18.3, PostgreSQL 17.12).

---

## 1. Tổng quan API

Tất cả endpoint đều yêu cầu **Bearer JWT Access Token** (`Authorization: Bearer <accessToken>`) và kiểm tra quyền sở hữu tài liệu (`document.user_id == currentUserId`). Tài liệu không tồn tại hoặc thuộc người dùng khác đều trả `404 Not Found` (`DOC_404`).

### 1.1. Hai API mới

| Method | Endpoint | Chức năng | HTTP Status |
|---|---|---|---|
| `POST` | `/api/v1/documents/{id}/process` | Yêu cầu xử lý bất đồng bộ tài liệu `UPLOADED` | `202`, `401`, `404`, `409`, `503` |
| `POST` | `/api/v1/documents/{id}/retry` | Xử lý lại tài liệu `FAILED` (tăng `processingVersion`, dọn vector cũ) | `202`, `401`, `404`, `409`, `503` |

### 1.2. Ba API hiện có đã hoàn thiện

| Method | Endpoint | Cập nhật trong Giai đoạn 4 |
|---|---|---|
| `POST` | `/api/v1/documents` | Giữ nguyên `201 Created`; tự động kích hoạt xử lý qua `@TransactionalEventListener(AFTER_COMMIT)` sau khi transaction upload commit thành công. |
| `GET` | `/api/v1/documents/{id}/status` | Trả trạng thái, `totalPages`, `totalChunks`, `processingVersion`, `errorMessage`, `processedAt`, `updatedAt` chỉ-đọc từ PostgreSQL (không gọi Ollama/Qdrant). |
| `DELETE` | `/api/v1/documents/{id}` | Cho phép xóa `READY` và `FAILED`; khóa ghi dòng DB chống race condition, xóa vector Qdrant đúng `(document_id, user_id)`, trả `503` nếu Qdrant lỗi, và compensation sang `FAILED` nếu DB rollback sau khi xóa vector. |

---

## 2. Chi tiết Endpoint mới

### 2.1. `POST /api/v1/documents/{id}/process`
- **Điều kiện:** Tài liệu thuộc người dùng hiện tại, ở trạng thái `UPLOADED`, file vật lý (PDF/PPTX/DOCX) còn tồn tại trên ổ đĩa.
- **Cơ chế nguyên tử:** Thực hiện `UPDATE documents SET status = 'PROCESSING' ... WHERE id = :id AND user_id = :userId AND status = 'UPLOADED'`. Hai request đồng thời chỉ có duy nhất 1 request nhận `202 Accepted`, request còn lại nhận `409 Conflict` (`DOC_409_PROCESS`).
- **Response (`202 Accepted`):**
  ```json
  {
    "success": true,
    "message": "Document processing accepted",
    "data": {
      "documentId": "8d4c73b0-1b2c-4f25-9a21-5f4c8c9e0b11",
      "status": "PROCESSING",
      "processingVersion": 1
    },
    "timestamp": "2026-12-01T04:30:00Z"
  }
  ```
- **Mã lỗi:**
  - `401 AUTH_401`: Chưa xác thực.
  - `404 DOC_404` / `STORAGE_404`: Không tìm thấy tài liệu thuộc sở hữu hoặc file vật lý bị mất.
  - `409 DOC_409_PROCESS`: Tài liệu không ở trạng thái `UPLOADED` (đang `PROCESSING`, đã `READY`, hoặc `FAILED`).
  - `503 DOC_503_PROCESSING`: Hàng đợi worker đầy; trạng thái tự động hoàn tác về `UPLOADED`.

### 2.2. `POST /api/v1/documents/{id}/retry`
- **Điều kiện:** Tài liệu thuộc người dùng hiện tại, ở trạng thái `FAILED`, file vật lý (PDF/PPTX/DOCX) còn tồn tại trên ổ đĩa.
- **Cơ chế nguyên tử:** Thực hiện `UPDATE documents SET status = 'PROCESSING', processing_version = processing_version + 1, error_message = NULL, total_chunks = 0, processed_at = NULL WHERE id = :id AND user_id = :userId AND status = 'FAILED'`.
- **Dọn dẹp trước khi chạy lại:** Dưới quyền sở hữu của worker mới, xóa toàn bộ vector cũ thuộc `(document_id, user_id)` trong Qdrant trước khi tạo embedding và upsert phiên bản mới — đảm bảo **không trùng lặp vector**.
- **Response (`202 Accepted`):**
  ```json
  {
    "success": true,
    "message": "Document retry accepted",
    "data": {
      "documentId": "8d4c73b0-1b2c-4f25-9a21-5f4c8c9e0b11",
      "status": "PROCESSING",
      "processingVersion": 2
    },
    "timestamp": "2026-12-01T04:35:00Z"
  }
  ```
- **Mã lỗi:** `401`, `404`, `409 DOC_409_RETRY`, `503 DOC_503_PROCESSING` (tự hoàn tác về `FAILED` cùng `processingVersion` và `errorMessage` cũ nếu hàng đợi đầy).

---

## 3. Sơ đồ Document Processing Pipeline

```mermaid
flowchart TD
    A["POST /api/v1/documents (201 Created)"] -->|"AFTER_COMMIT Event"| B["Claim UPLOADED -> PROCESSING"]
    P["POST /{id}/process (202)"] --> B
    R["POST /{id}/retry (202)"] -->|"Claim FAILED -> PROCESSING (version + 1)"| C["Delete old Qdrant vectors (document_id + user_id)"]
    B --> D["PDFBox (PDF) / Apache POI (PPTX, DOCX) Page Extraction (1-based)"]
    C --> D
    D --> E["Text Preprocessing (Unicode NFC) & Save document_extracted_pages"]
    E --> F["Per-Page Chunking (500 est. tokens / 100 overlap)"]
    F --> G["Batch Embedding via Ollama bge-m3 (batch=16, 1024-dim)"]
    G --> H["Qdrant Upsert (wait=true, deterministic UUID pointId)"]
    H --> I["Verify Qdrant Exact Vector Count"]
    I --> J["Short TX: Mark READY (totalPages, totalChunks, processedAt)"]
    D -. "Error" .-> K["Compensate: Delete failed version vectors -> Mark FAILED"]
    G -. "Error" .-> K
    H -. "Error" .-> K
    I -. "Error" .-> K
```

Không giữ database transaction mở xuyên suốt quá trình đọc PDF, gọi Ollama và ghi Qdrant. Mọi cập nhật PostgreSQL đều sử dụng transaction ngắn trong `DocumentProcessingStateService`.

---

## 4. Quy tắc chuyển đổi trạng thái (`DocumentStatus`)

| Chuyển đổi hợp lệ | Điều kiện & Ràng buộc |
|---|---|
| `UPLOADED → PROCESSING` | Cập nhật nguyên tử; giữ `processingVersion = 1`, `totalChunks = 0`, `errorMessage = null`. |
| `PROCESSING → READY` | Chỉ thực hiện khi `status == PROCESSING AND processingVersion == expectedVersion`; cập nhật `totalPages > 0`, `totalChunks > 0`, `processedAt != null` (thỏa `ck_documents_ready`). |
| `PROCESSING → FAILED` | Chỉ thực hiện khi `status == PROCESSING AND processingVersion == expectedVersion`; lưu `errorMessage` ngắn gọn an toàn (không chứa stack trace), `totalChunks = 0`, `processedAt = null`. |
| `FAILED → PROCESSING` | Cập nhật nguyên tử; tăng `processingVersion = processingVersion + 1`, xóa `errorMessage` cũ. |

Worker cũ (`processingVersion` thấp hơn) bị chặn ở mọi bước xác nhận sở hữu và cập nhật DB; nếu hoàn tất trễ sau khi bị thay thế, worker cũ tự dọn vector của riêng phiên bản cũ mà không chạm vào phiên bản mới.

---

## 5. Chiến lược Trích xuất (PDF / PPTX / DOCX), Tiền xử lý & Chunking

- **Document Extraction (`DocumentExtractionService`):**
  - **PDF**: Apache PDFBox `3.0.8` với `RandomAccessReadBufferedFile`, trích xuất từng trang 1-based, từ chối file mã hóa hoặc chỉ gồm ảnh/scan (`DOC_422_EMPTY_CONTENT`).
  - **PPTX / DOCX**: Apache POI `5.4.1` (`poi-ooxml`), trích xuất theo từng slide (PPTX) hoặc từng trang/mục (DOCX) kèm tiêu đề trang nếu có.
  - Nội dung đã trích xuất được lưu vào bảng `document_extracted_pages` để phục vụ trình đọc có cấu trúc (`GET /api/v1/documents/{id}/pages`) và kiểm soát giới hạn trang (`500`) / ký tự (`2,000,000`).
- **Text Preprocessing (`TextPreprocessingService`):** Chuẩn hóa Unicode NFC, loại bỏ ký tự điều khiển và khoảng trắng dư, giữ nguyên dấu tiếng Việt, chữ hoa/thường, dấu câu và ranh giới đoạn văn (`\n\n`).
- **Chunking (`ChunkingService`):**
  - Chia **riêng theo từng trang** (không trộn văn bản giữa hai trang khác nhau để đảm bảo trích dẫn chính xác `page_number`).
  - **Đơn vị đo:** Sử dụng hàm ước lượng token theo từ/subword (`estimateTokens`, **không phải số ký tự**), kết hợp trần cứng `maxChunkCharacters = 4000` để không bao giờ vượt ngữ cảnh `num-ctx: 4096` của BGE-M3.
  - Mặc định: `chunkSizeTokens = 500`, `chunkOverlapTokens = 100` (`0 <= overlap < chunkSize`).
  - Ưu tiên ranh giới đoạn văn → câu → nhóm từ; luôn bảo đảm bước tiến (`nextStartIndex > startIdx`) chống vòng lặp vô hạn.
  - Giới hạn tối đa `maxChunksPerDocument = 4000`.

---

## 6. Embedding & Qdrant Vector Storage

- **Embedding (`OllamaEmbeddingService`):**
  - Tái sử dụng Spring AI `EmbeddingModel` (Ollama `bge-m3:latest`, **1024 chiều**, `num-ctx: 4096`, `truncate: false`). Không dùng OpenRouter.
  - Gọi theo batch `16` chunk/lần, **không gọi embedding hai lần**.
  - Timeout hữu hạn (`60s`/batch) và retry có giới hạn (`2` lần) cho lỗi tạm thời.
  - Kiểm tra chặt từng vector: đủ `1024` chiều, không chứa `NaN`/`Infinity`, không phải vector toàn `0`.
- **Qdrant (`QdrantVectorStoreService`):**
  - Collection: `document_chunks` (1024-dim, `Cosine`, giữ nguyên schema hiện có, không tự xóa/tạo lại).
  - Payload tương thích hoàn toàn với Spring AI `QdrantVectorStore` (phục vụ RAG Giai đoạn 5):
    - `doc_content` (string — khớp `spring.ai.vectorstore.qdrant.content-field-name`)
    - `document_id` (keyword — đã có payload index)
    - `user_id` (keyword — đã có payload index)
    - `chunk_id` (string — định dạng `<documentId>:v<version>:p<page>:c<index>`)
    - `page_number` (integer — 1-based)
    - `chunk_index` (integer — 0-based toàn tài liệu)
    - `processing_version` (integer — đã có payload index)
  - **Point ID:** UUID xác định (`UUID.nameUUIDFromBytes("studymind:chunk:$documentId:v$version:p$page:c$index")`), đảm bảo retry upsert cùng batch là idempotent và không tạo bản sao.
  - Xác minh `countAsync(exact = true)` khớp `chunks.size` trước khi chuyển trạng thái `READY`.

---

## 7. Xử lý bất đồng bộ, Phục hồi & Đồng bộ đa hệ thống

### 7.1. Async Executor & Phục hồi (Single-Instance Modular Monolith)
- Executor `documentProcessingExecutor` cấu hình trong `AsyncConfig` (mặc định `core=1`, `max=1`, `queue=50`, `AbortPolicy`, không dùng `ForkJoinPool.commonPool()` và không phụ thuộc `SecurityContext`).
- **Startup Recovery (`DocumentProcessingRecoveryService`):**
  1. Phát hiện tài liệu `PROCESSING` bị ngắt do server restart (không có trong `activeJobs`), dọn vector của phiên bản bị gián đoạn và chuyển sang `FAILED` để người dùng chủ động retry (không tạo vòng lặp retry vô hạn).
  2. Tự động tiếp nhận các tài liệu `UPLOADED` đã commit trước khi crash nhưng chưa kịp dispatch.
- *Giới hạn hiện tại:* Thiết kế cho triển khai **1 Backend instance**. Nếu mở rộng nhiều instance về sau cần bổ sung cơ chế lease/heartbeat phân tán.

### 7.2. Tính nhất quán & Compensation giữa PostgreSQL – Qdrant – Filesystem
> **Lưu ý kiến trúc:** PostgreSQL, Qdrant và Local File System **không** chia sẻ một distributed ACID transaction chung (`@Transactional` chỉ áp dụng cho PostgreSQL).

- **Lỗi trong Pipeline:** Tự động xóa vector của đúng `processingVersion` đang chạy (không ảnh hưởng phiên bản khác) rồi ghi `FAILED` bằng transaction `REQUIRES_NEW`. Nếu Qdrant tạm lỗi lúc cleanup, hệ thống ghi log `ERROR` và ghi chú vào `errorMessage`; lần `retry` hoặc `delete` kế tiếp sẽ dọn sạch toàn bộ `(document_id, user_id)`.
- **Xóa tài liệu (`DELETE /api/v1/documents/{id}`):**
  1. Khóa dòng PostgreSQL (`SELECT ... FOR UPDATE`) chống race condition với `/process` và `/retry`.
  2. Chặn `409` nếu đang `PROCESSING`.
  3. Xóa vector Qdrant cho mọi tài liệu `READY`, `FAILED`, `totalChunks > 0` hoặc `processingVersion > 1`. Nếu Qdrant không khả dụng → trả **`503 VECTOR_503`**, giữ nguyên DB và PDF.
  4. Di chuyển tạm PDF vào `.trash/`, xóa dòng DB (`message_sources.document_id` tự động `SET NULL`).
  5. Sau khi DB **commit** → xóa vĩnh viễn file PDF. Nếu DB **rollback** → tự khôi phục file PDF **và** chạy compensation `REQUIRES_NEW` đánh dấu tài liệu sang `FAILED` (`totalChunks = 0`, `processedAt = null`) để không bao giờ để tài liệu ở trạng thái `READY` giả khi vector đã bị xóa.

---

## 8. Configuration Properties (`app.document.processing.*`)

| Property | Env Var | Mặc định | Mô tả |
|---|---|---|---|
| `auto-process-on-upload` | `DOC_AUTO_PROCESS_ON_UPLOAD` | `true` | Tự động xử lý sau upload commit |
| `recovery-enabled` | `DOC_RECOVERY_ENABLED` | `true` | Bật phục hồi nhiệm vụ khi khởi động |
| `worker-core-pool-size` | `DOC_WORKER_CORE_POOL_SIZE` | `1` | Số worker cơ bản |
| `worker-max-pool-size` | `DOC_WORKER_MAX_POOL_SIZE` | `1` | Số worker tối đa |
| `worker-queue-capacity` | `DOC_WORKER_QUEUE_CAPACITY` | `50` | Sức chứa hàng đợi |
| `max-pages` | `DOC_MAX_PAGES` | `500` | Giới hạn số trang PDF |
| `max-extracted-characters` | `DOC_MAX_EXTRACTED_CHARS` | `2000000` | Giới hạn tổng ký tự trích xuất |
| `max-chunks-per-document` | `DOC_MAX_CHUNKS` | `4000` | Giới hạn số chunk mỗi tài liệu |
| `chunk-size-tokens` | `DOC_CHUNK_SIZE_TOKENS` | `500` | Kích thước chunk mục tiêu (estimated tokens) |
| `chunk-overlap-tokens` | `DOC_CHUNK_OVERLAP_TOKENS` | `100` | Độ chồng lấn giữa các chunk cùng trang |
| `max-chunk-characters` | `DOC_MAX_CHUNK_CHARS` | `4000` | Trần ký tự cứng bảo vệ ngữ cảnh BGE-M3 |
| `embedding-batch-size` | `DOC_EMBEDDING_BATCH_SIZE` | `16` | Số chunk mỗi batch gửi Ollama |
| `embedding-expected-dimensions` | *(cố định)* | `1024` | Số chiều vector BGE-M3 |
| `embedding-timeout` | `DOC_EMBEDDING_TIMEOUT` | `60s` | Timeout mỗi batch embedding |
| `embedding-max-retries` | `DOC_EMBEDDING_MAX_RETRIES` | `2` | Số lần retry lỗi tạm thời |
| `embedding-retry-delay-ms` | `DOC_EMBEDDING_RETRY_DELAY_MS` | `500` | Độ trễ (ms) trước khi retry batch embedding |
| `qdrant-timeout` | `DOC_QDRANT_TIMEOUT` | `30s` | Timeout gRPC Qdrant |
| `qdrant-upsert-batch-size` | `DOC_QDRANT_UPSERT_BATCH_SIZE` | `64` | Số point mỗi batch upsert Qdrant |

---

## 9. Hướng dẫn Android Frontend theo dõi trạng thái xử lý

1. Sau khi `POST /api/v1/documents` trả `201 Created`, lưu `id` và hiển thị trạng thái ban đầu (`UPLOADED` → đang chờ xử lý).
2. Thực hiện polling nhẹ `GET /api/v1/documents/{id}/status` (ví dụ chu kỳ 2–3 giây với backoff dần khi ở màn hình chi tiết/danh sách, dừng ngay khi rời màn hình hoặc khi trạng thái đạt `READY` / `FAILED`).
3. Không tự tính phần trăm tiến độ giả; hiển thị theo trạng thái thực tế (`UPLOADED`, `PROCESSING`, `READY` kèm `totalPages`/`totalChunks`, hoặc `FAILED` kèm `errorMessage` và nút gọi `POST /api/v1/documents/{id}/retry`).
4. Nếu tài liệu vẫn ở `UPLOADED` sau thời gian chờ (ví dụ hàng đợi từng đầy lúc upload), hiển thị nút **"Xử lý ngay"** gọi `POST /api/v1/documents/{id}/process`.

---

## 10. Giới hạn hiện tại & PDF chưa hỗ trợ

- **Chưa hỗ trợ OCR:** Tài liệu PDF scan hoặc chỉ chứa hình ảnh sẽ không trích xuất được văn bản và chuyển sang `FAILED` (`DOC_422_EMPTY_CONTENT`).
- **Chưa hỗ trợ PDF mã hóa/có mật khẩu:** Trả lỗi `DOC_422_EXTRACTION`.
- **Không có WebSocket/SSE:** Frontend theo dõi trạng thái qua `GET /api/v1/documents/{id}/status`.
- **Single-instance recovery:** Phục hồi nhiệm vụ khi khởi động áp dụng cho mô hình Modular Monolith 1 instance.
