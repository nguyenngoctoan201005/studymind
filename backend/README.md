# StudyMind Backend

Backend service cho nền tảng học tập thông minh **StudyMind** — quản lý tài liệu PDF theo môn học, xử lý & lập chỉ mục vector ngữ nghĩa, hỏi đáp RAG đơn/đa tài liệu kèm trích dẫn nguồn chính xác, và tóm tắt tài liệu bằng AI.

Dự án được xây dựng theo kiến trúc **Modular Monolith** kết hợp **Package by Feature**.

---

## Trạng thái & Tiến độ dự án

> **Backend đã hoàn thiện 100% (38/38 REST API)**, vượt qua **118/118 bài kiểm thử tự động**, đã xác minh end-to-end thực tế với **PostgreSQL + Qdrant + Ollama (`bge-m3`) + OpenRouter**, và **sẵn sàng tích hợp Frontend Android (Kotlin + Jetpack Compose)**.

| # | Nhóm chức năng | Số API | Trạng thái | Tài liệu chi tiết |
| --- | --- | :---: | :---: | --- |
| 1 | **Authentication & User Profile** (JWT HS256, Refresh Token Rotation, đổi mật khẩu) | 7 | ✅ Hoàn thành | [docs/authentication-api.md](docs/authentication-api.md) |
| 2 | **Document Management** (Upload PDF, tìm kiếm/lọc, preview/download, Range, xóa đồng bộ) | 8 | ✅ Hoàn thành | [docs/document-management-api.md](docs/document-management-api.md) |
| 3 | **Document Processing Pipeline** (PDFBox → Preprocess → Chunk → Ollama `bge-m3` → Qdrant) | 2 | ✅ Hoàn thành | [docs/document-processing-api.md](docs/document-processing-api.md) |
| 4 | **Conversation Management** (Tạo, liệt kê, xem chi tiết, đổi tên, xóa hội thoại) | 5 | ✅ Hoàn thành | [docs/conversation-management-api.md](docs/conversation-management-api.md) |
| 5 | **Chat & RAG + Citations** (Hỏi đáp RAG, lịch sử phân trang, nguồn trích dẫn, tạo lại câu trả lời) | 5 | ✅ Hoàn thành | [docs/chat-rag-api.md](docs/chat-rag-api.md) |
| 6 | **Document Summary** (Tóm tắt `SHORT`/`DETAILED`, Map-Reduce cho tài liệu dài, cache) | 3 | ✅ Hoàn thành | [docs/document-summary-api.md](docs/document-summary-api.md) |
| 7 | **Subject Management** (CRUD môn học, gán/gỡ môn học cho tài liệu, lọc theo môn) | 6 | ✅ Hoàn thành | [docs/subject-management-api.md](docs/subject-management-api.md) |
| 8 | **Multi-Document RAG** (Quản lý danh sách tài liệu trong hội thoại, hỏi đáp đa tài liệu) | 2 | ✅ Hoàn thành | [docs/multi-document-rag-api.md](docs/multi-document-rag-api.md) |

- **Tài liệu tổng hợp 38 API dành cho Frontend Android:** [docs/api-reference-android.md](docs/api-reference-android.md)
- **Database Schema:** 9 bảng (`users`, `refresh_tokens`, `subjects`, `documents`, `document_summaries`, `chat_sessions`, `chat_session_documents`, `chat_messages`, `message_sources`) với đầy đủ khóa ngoại, ràng buộc toàn vẹn và chỉ mục ([studymind_schema.sql](studymind_schema.sql)).
- **Kiểm thử tự động:** `118/118` tests PASS (Unit, Persistence, Security, Storage, Integration & Real E2E).
- **Xác minh LLM thực tế:** Đã chạy thành công luồng E2E thật qua REST API (Register → Login → Upload PDF → `READY` → RAG Chat + Citations → Document Summary → kiểm chứng PostgreSQL & Qdrant) với model miễn phí trên OpenRouter.
- **Bước tiếp theo:** Phát triển ứng dụng **Frontend Android (Kotlin + Jetpack Compose)** kết nối vào Backend này.

---

## Công nghệ sử dụng

- **Ngôn ngữ & Runtime:** Kotlin `2.4.21`, JDK `21`, Gradle Kotlin DSL
- **Framework:** Spring Boot `4.2.0`, Spring WebMVC, Spring Data JPA, Spring Security `7.2.0` (OAuth2 Resource Server + HS256 JWT + BCrypt strength 12)
- **Database & Vector Store:** PostgreSQL `17` (Hibernate `7.4.15.Final`), Qdrant `1.18.3` (collection `document_chunks`, 1024 dimensions, Cosine)
- **AI & Xử lý tài liệu:** Spring AI `2.1.0`, Ollama (`bge-m3`, 1024-dim dense embedding), OpenRouter (OpenAI-compatible Chat Completions), Apache PDFBox `3.0.8`
- **Lưu trữ file:** Local File Storage (kiểm tra PDF thực, giới hạn dung lượng, chống Path Traversal)
- **API Docs:** `springdoc-openapi-starter-webmvc-ui:3.2.1` (OpenAPI 3 / Swagger UI)

---

## Kiến trúc mã nguồn

```text
com.studymind.backend
├── ai/          # chunking, config, embedding (Ollama bge-m3), llm (OpenRouter), model, rag, vectorstore (Qdrant)
├── auth/        # controller, dto, entity (RefreshToken), repository, service (Register/Login/Refresh/Logout)
├── chat/        # controller, dto, entity (ChatSession, ChatSessionDocument, ChatMessage, MessageSource), enums, mapper, repository, service
├── common/      # ApiResponse, ErrorResponse, PageResponse, ErrorCode, BusinessException, GlobalExceptionHandler
├── config/      # AiConfig (OpenRouterProperties + ProductionConfigValidator), AsyncConfig, OpenApiConfig, QdrantConfig
├── document/    # config, controller, dto, entity (Document, DocumentSummary), enums, mapper, repository, service (CRUD, Processing, Summary)
├── health/      # QdrantHealthIndicator
├── security/    # SecurityConfig (OAuth2 Resource Server HS256), jwt, handler (401/403), model, service
├── storage/     # StorageProperties, FileStorageService, LocalFileStorageService
├── subject/     # controller, dto, entity (Subject), mapper, repository, service
└── user/        # controller, dto, entity (User), enums, mapper, repository, service
```

---

## Yêu cầu môi trường

- **JDK 21** (đã cài `JAVA_HOME` hoặc sử dụng Gradle Toolchain)
- **Docker Desktop** (để chạy PostgreSQL 17 và Qdrant 1.18.3)
- **Ollama** (cài cục bộ và tải model embedding `bge-m3`)
- **OpenRouter API Key** (có thể dùng các model miễn phí `:free` cho môi trường dev)

---

## Hướng dẫn cài đặt và chạy dự án (Local Dev)

Thực hiện các lệnh sau tại thư mục `backend/`.

### Bước 1: Khởi động PostgreSQL và Qdrant

```powershell
docker compose -f infrastructure/docker-compose.yml up -d
```

Kiểm tra container đang chạy:

```powershell
docker ps
```

Mặc định `infrastructure/docker-compose.yml` mở các cổng trên `127.0.0.1`:
- PostgreSQL: `5432` (database `studymind_db`, user `studymind`)
- Qdrant HTTP: `6333`, Qdrant gRPC: `6334`

### Bước 2: Khởi tạo Qdrant collection `document_chunks` (chỉ cần làm lần đầu)

Backend cấu hình `spring.ai.vectorstore.qdrant.initialize-schema: false` để tránh tự ghi đè schema. Nếu Qdrant chưa có collection `document_chunks`, chạy lệnh sau để tạo collection 1024 chiều (Cosine) cùng các payload index bắt buộc:

```powershell
Invoke-RestMethod -Method Put -Uri "http://127.0.0.1:6333/collections/document_chunks" -ContentType "application/json" -Body '{"vectors":{"size":1024,"distance":"Cosine"}}'

Invoke-RestMethod -Method Put -Uri "http://127.0.0.1:6333/collections/document_chunks/index" -ContentType "application/json" -Body '{"field_name":"user_id","field_schema":"keyword"}'
Invoke-RestMethod -Method Put -Uri "http://127.0.0.1:6333/collections/document_chunks/index" -ContentType "application/json" -Body '{"field_name":"document_id","field_schema":"keyword"}'
Invoke-RestMethod -Method Put -Uri "http://127.0.0.1:6333/collections/document_chunks/index" -ContentType "application/json" -Body '{"field_name":"processing_version","field_schema":"integer"}'
```

### Bước 3: Khởi động Ollama và tải model `bge-m3`

```powershell
ollama serve
ollama pull bge-m3
```

Kiểm tra Ollama đã sẵn sàng:

```powershell
Invoke-RestMethod -Uri "http://127.0.0.1:11434/api/tags"
```

### Bước 4: Cấu hình biến môi trường bằng file `.env`

Sao chép file mẫu [`.env.example`](.env.example) thành `.env` ngay trong thư mục `backend/`:

```powershell
Copy-Item .env.example .env
```

Mở `backend/.env` và điền các giá trị thực tế:
- `DB_PASSWORD`: mật khẩu PostgreSQL (`studymind123` nếu dùng cấu hình mặc định trong `infrastructure/docker-compose.yml`)
- `JWT_SECRET`: chuỗi Base64 có độ dài tối thiểu 32 byte sau giải mã. Có thể tạo nhanh bằng PowerShell:
  ```powershell
  [Convert]::ToBase64String((1..48 | ForEach-Object { Get-Random -Maximum 256 }))
  ```
- `AI_CHAT_MODEL_PROVIDER`: đặt `openai` để bật Spring AI OpenAI-compatible ChatModel trỏ tới OpenRouter (hoặc để `none` để dùng OpenRouter REST client trực tiếp khi có key + model)
- `OPENROUTER_API_KEY`: API Key OpenRouter của bạn
- `OPENROUTER_MODEL`: mã model OpenRouter muốn dùng (ví dụ một model miễn phí kết thúc bằng `:free`)

> **Lưu ý quan trọng khi cấu hình `.env`:**
> - Ở profile `dev` (mặc định), Spring Boot tự động nạp `backend/.env` qua `spring.config.import` trong `application-dev.yml`.
> - **Không bọc giá trị trong dấu ngoặc kép** (dùng cú pháp `KEY=value`, ví dụ `OPENROUTER_MODEL=provider/model:free`).
> - **Không bao giờ commit file `.env`** lên Git (đã được loại trừ trong `.gitignore`).
> - Khi triển khai **Production** (`SPRING_PROFILES_ACTIVE=prod`), cấu hình bằng biến môi trường hệ thống (OS environment variables luôn có độ ưu tiên cao hơn `.env`, và `ProductionConfigValidator` sẽ chặn khởi động nếu thiếu cấu hình an toàn).

#### Bảng biến môi trường chính

| Biến môi trường | Bắt buộc | Mô tả |
| --- | :---: | --- |
| `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | Có (`DB_PASSWORD`) | Kết nối PostgreSQL chính (`studymind_db`) |
| `TEST_DB_URL`, `TEST_DB_USERNAME`, `TEST_DB_PASSWORD` | Khi chạy test | Kết nối PostgreSQL kiểm thử cô lập (`studymind_test_db`) |
| `JWT_SECRET` | Có | Khóa ký JWT HS256 dạng Base64 (>= 32 byte sau giải mã) |
| `AI_CHAT_MODEL_PROVIDER` | Khi dùng RAG/Summary | `openai` (qua Spring AI) hoặc `none` (fallback sang REST nếu có key + model) |
| `OPENROUTER_API_KEY`, `OPENROUTER_MODEL` | Khi dùng RAG/Summary | Khóa API và tên model OpenRouter |
| `OLLAMA_BASE_URL`, `OLLAMA_EMBEDDING_MODEL` | Mặc định sẵn | Địa chỉ Ollama (`http://127.0.0.1:11434`) & model `bge-m3` |
| `QDRANT_HOST`, `QDRANT_GRPC_PORT`, `QDRANT_HTTP_URL` | Mặc định sẵn | Kết nối Qdrant gRPC (`6334`) & HTTP (`6333`) |
| `UPLOAD_DIR` | Mặc định `./uploads` | Thư mục lưu file PDF nội bộ |
| `CORS_ALLOWED_ORIGINS` | Mặc định localhost | Danh sách origin được phép (phân tách bằng dấu phẩy, cấm `*`) |

### Bước 5: Khởi động Backend

Trên Windows (PowerShell):

```powershell
.\gradlew.bat bootRun
```

Trên macOS / Linux:

```bash
./gradlew bootRun
```

Khi khởi động thành công, ứng dụng lắng nghe tại `http://localhost:8080`.

Kiểm tra nhanh:

```powershell
Invoke-RestMethod -Uri "http://127.0.0.1:8080/actuator/health"
```

---

## Đường dẫn quan trọng (môi trường `dev`)

- **Base URL:** `http://localhost:8080`
- **Swagger UI:** `http://localhost:8080/swagger-ui.html` *(tự động tắt ở profile `prod`)*
- **OpenAPI JSON:** `http://localhost:8080/v3/api-docs` *(tự động tắt ở profile `prod`)*
- **Health Check:** `http://localhost:8080/actuator/health` *(công khai chỉ trả trạng thái tổng thể; xem chi tiết yêu cầu `ROLE_ADMIN`)*

---

## Kết nối từ Frontend Android (Local Dev)

- **Android Emulator:** dùng Base URL `http://10.0.2.2:8080` (trỏ về `127.0.0.1:8080` trên máy host).
- **Thiết bị Android thật (qua USB):** chạy `adb reverse tcp:8080 tcp:8080` rồi dùng `http://127.0.0.1:8080`, hoặc dùng địa chỉ IP LAN của máy chạy Backend (`http://<LAN_IP>:8080`).
- Xem chi tiết toàn bộ hợp đồng Request/Response, JWT refresh flow, upload PDF, polling trạng thái, RAG & trích dẫn nguồn tại [docs/api-reference-android.md](docs/api-reference-android.md).

---

## Chạy kiểm thử tự động

> Lưu ý: Bộ test persistence và integration sử dụng database cô lập `studymind_test_db` (`TEST_DB_URL`, `TEST_DB_USERNAME`, `TEST_DB_PASSWORD`) để bảo vệ dữ liệu của `studymind_db`.

```powershell
# Chạy toàn bộ build và 118 bài kiểm thử
.\gradlew.bat clean build --no-daemon

# Chỉ biên dịch kiểm tra cú pháp (nhanh)
.\gradlew.bat compileKotlin compileTestKotlin --no-daemon

# Chạy riêng nhóm Persistence Tests (chỉ cần PostgreSQL)
.\gradlew.bat test --tests "com.studymind.backend.persistence.*" --no-daemon
```
