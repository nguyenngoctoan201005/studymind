# StudyMind Backend

Backend service cho nền tảng học tập thông minh **StudyMind** — quản lý tài liệu **PDF, PPTX, DOCX** theo môn học, xử lý & lập chỉ mục vector ngữ nghĩa, hỏi đáp **RAG đơn/đa tài liệu** (hỗ trợ **SSE Streaming** & 4 chế độ gia sư AI) kèm trích dẫn trang chính xác, tóm tắt tài liệu 5 chế độ, ghi chú/bookmark học sâu, học tập chủ động (**Flashcards SM-2**, **AI Quiz**, **Ngân hàng câu sai**) và **Study Analytics Dashboard**.

Dự án được xây dựng theo kiến trúc **Modular Monolith** kết hợp **Package by Feature**.

---

## Tổng quan chức năng & Danh mục REST API

> **Backend cung cấp 75 REST API** trải rộng trên **12 Controller**, **15 module mã nguồn**, **20 bảng nghiệp vụ PostgreSQL**, cùng **153 bài kiểm thử tự động** (`34` test files: Unit, Persistence, Security, Storage, Office Docs, RAG Quality Pipeline, SSE Streaming, SM-2, Active Learning, Notes/Bookmarks, Study Analytics, Integration & E2E).

| # | Nhóm chức năng | Số API | Controller / Phạm vi chính | Tài liệu chi tiết |
| --- | --- | :---: | :--- | :--- |
| 1 | **Authentication & User Profile** | 7 | `AuthController` (5), `UserController` (2) — JWT HS256, Refresh Token Rotation, đổi mật khẩu, hồ sơ | [docs/authentication-api.md](docs/authentication-api.md) |
| 2 | **Subject Management** | 6 | `SubjectController` (5) + gán/gỡ môn trên tài liệu (`PATCH /documents/{id}/subject`) — hỗ trợ `examDate` & `targetWeeklyMinutes` | [docs/subject-management-api.md](docs/subject-management-api.md) |
| 3 | **Document Management & Reader** | 10 | `DocumentController` — upload **PDF/PPTX/DOCX**, tìm kiếm/lọc, preview/download (Range), `GET /{id}/pages`, `PATCH /{id}/reading-progress`, trạng thái, xóa đồng bộ | [docs/document-management-api.md](docs/document-management-api.md) |
| 4 | **Document Processing Pipeline** | 2 | `POST /{id}/process`, `POST /{id}/retry` — PDFBox & Apache POI → Preprocess → Chunk → Ollama `bge-m3` → Qdrant | [docs/document-processing-api.md](docs/document-processing-api.md) |
| 5 | **Document Summary** | 3 | `DocumentSummaryController` — 5 chế độ `SHORT`, `DETAILED`, `KEY_POINTS`, `GLOSSARY`, `STUDY_GUIDE`, Map-Reduce & cache | [docs/document-summary-api.md](docs/document-summary-api.md) |
| 6 | **Conversation Management** | 5 | `ChatController` — CRUD hội thoại, cấu hình `studyMode` (`QA`, `SOCRATIC`, `FEYNMAN`, `EXAM_DRILL`) | [docs/conversation-management-api.md](docs/conversation-management-api.md) |
| 7 | **Multi-Document RAG** | 2 | `ChatController` — quản lý danh sách `1..10` tài liệu `READY` trong một phiên hội thoại | [docs/multi-document-rag-api.md](docs/multi-document-rag-api.md) |
| 8 | **Chat, SSE Streaming & Citations** | 6 | `ChatController` (3) + `MessageController` (3) — gửi câu hỏi, **SSE stream** (`POST /{id}/messages/stream`), lịch sử phân trang, chi tiết, nguồn trích dẫn, tạo lại | [docs/chat-rag-api.md](docs/chat-rag-api.md) |
| 9 | **Flashcards & SM-2 Spaced Repetition** | 12 | `FlashcardController` — CRUD deck/thẻ, AI sinh deck từ tài liệu, tạo thẻ từ tin nhắn chat (`POST /flashcards/from-message`), hàng đợi đến hạn (`GET /due`), ôn tập SM-2 (`AGAIN`/`HARD`/`GOOD`/`EASY`) | Swagger UI (`/swagger-ui.html`) |
| 10 | **AI Quizzes & Wrong-Questions Practice** | 11 | `QuizController` — AI sinh quiz (`EASY`/`MEDIUM`/`HARD`, `MCQ`/`TRUE_FALSE`), kiểm tra nhanh từng câu, làm bài/nộp bài/lịch sử/kết quả, ngân hàng câu sai & tạo đề ôn câu sai | Swagger UI (`/swagger-ui.html`) |
| 11 | **Bookmarks & Study Notes** | 10 | `BookmarkController` (4), `StudyNoteController` (6) — bookmark theo trang, ghi chú Markdown 6 nhãn màu (`DEFAULT`, `BLUE`, `GREEN`, `AMBER`, `PURPLE`, `ROSE`), lưu ghi chú từ tin nhắn chat | Swagger UI (`/swagger-ui.html`) |
| 12 | **Study Analytics Dashboard** | 1 | `StudyAnalyticsController` (`GET /api/v1/study/dashboard`) — streak, phút học, chuỗi 7 ngày, tiếp tục đọc, kỳ thi sắp tới, tiến độ môn học | Swagger UI (`/swagger-ui.html`) |

- **Tài liệu API tích hợp cho Android (75 API):** [docs/api-reference-android.md](docs/api-reference-android.md). Schema OpenAPI tương tác đầy đủ của toàn bộ **75 API** được sinh tự động tại **Swagger UI** (`http://localhost:8080/swagger-ui.html`) ở profile `dev`.
- **Database Schema (20 bảng JPA):**
  - *Core & Auth:* `users`, `refresh_tokens`, `subjects`
  - *Documents & Reading:* `documents`, `document_extracted_pages`, `document_summaries`, `document_bookmarks`, `study_notes`
  - *Chat & RAG:* `chat_sessions`, `chat_session_documents`, `chat_messages`, `message_sources`
  - *Active Learning:* `flashcard_decks`, `flashcards`, `flashcard_review_logs`, `quizzes`, `quiz_questions`, `quiz_attempts`, `quiz_attempt_answers`
  - *Analytics:* `daily_study_stats`
  - *(Ghi chú: [studymind_schema.sql](studymind_schema.sql) và Flyway migration [`V1__init_schema.sql`](src/main/resources/db/migration/V1__init_schema.sql) đã đồng bộ đầy đủ 20 bảng JPA. Profile `prod` tự bật Flyway trước `ddl-auto: validate`; ở profile `dev`, Hibernate `ddl-auto: update` cùng `DatabaseConstraintSyncRunner` tự động đồng bộ toàn bộ 11 ràng buộc enum CHECK.)*

---

## Cải tiến chất lượng RAG & AI Pipeline

- **Đa định dạng tài liệu**: Hỗ trợ trích xuất nội dung có đánh số trang/slide cho **PDF** (Apache PDFBox `3.0.8`), **PPTX** và **DOCX** (Apache POI `5.4.1`), lưu trang trích xuất vào `document_extracted_pages` để client hiển thị đọc có cấu trúc.
- **Pipeline truy xuất RAG nâng cao**:
  - **Query Rewriting**: Viết lại câu hỏi nối tiếp dựa theo ngữ cảnh hội thoại gần nhất.
  - **Hybrid Vector + Lexical Scoring & Lexical Rescue**: Kết hợp điểm cosine từ Qdrant (`bge-m3`) với độ khớp từ khóa nhằm giữ lại các đoạn chứa thuật ngữ/số liệu chính xác.
  - **Neighbor Chunk Expansion**: Tự động mở rộng các chunk liền kề của nguồn điểm cao nhất để tránh đứt mạch ý.
  - **Refusal Citation Filter & Query-centered Excerpts**: Lọc bỏ trích dẫn không hợp lệ khi mô hình từ chối trả lời ngoài phạm vi tài liệu, đồng thời cắt đoạn trích xoay quanh từ khóa truy vấn.
- **SSE Streaming & Reasoning Effort Control**: Truyền phát token thời gian thực qua `SseEmitter` (`POST /api/v1/conversations/{id}/messages/stream`), đồng thời hỗ trợ tham số `OPENROUTER_REASONING_EFFORT` cho các reasoning models.

---

## Công nghệ sử dụng

- **Ngôn ngữ & Runtime:** Kotlin `2.4.21`, JDK `21`, Gradle `9.9.2` (Kotlin DSL)
- **Framework:** Spring Boot `4.2.0`, Spring WebMVC (`SseEmitter`), Spring Data JPA, Spring Security (OAuth2 Resource Server + HS256 JWT + BCrypt strength 12)
- **Database & Vector Store:** PostgreSQL `17` (Flyway sẵn sàng cho migration), Qdrant `1.18.3` (collection `document_chunks`, 1024 dimensions, Cosine)
- **AI & Xử lý tài liệu:** Spring AI `2.1.0`, Ollama (`bge-m3`, 1024-dim dense embedding), OpenRouter (OpenAI-compatible Chat Completions + SSE), Apache PDFBox `3.0.8`, Apache POI `5.4.1` (`poi-ooxml`)
- **Lưu trữ file:** Local File Storage (kiểm tra chữ ký/định dạng PDF, PPTX, DOCX thực, giới hạn 20MB, chống Path Traversal)
- **API Docs:** `springdoc-openapi-starter-webmvc-ui:3.2.1` (OpenAPI 3 / Swagger UI)

---

## Kiến trúc mã nguồn

```text
com.studymind.backend
├── ai/          # chunking, config (RagProperties, SummaryProperties), embedding (Ollama bge-m3), llm (OpenRouter + SSE + StudyJsonParser), model, rag (PromptBuilder, RagService, RetrievalService), vectorstore (Qdrant)
├── analytics/   # controller, dto, entity (DailyStudyStat), repository, service (StudyAnalyticsService)
├── auth/        # controller, dto, entity (RefreshToken), repository, service (Register/Login/Refresh/Logout/ChangePassword)
├── chat/        # controller (ChatController, MessageController), dto, entity (ChatSession, ChatSessionDocument, ChatMessage, MessageSource), enums (StudyMode, MessageRole), mapper, repository, service (incl. SSE streaming)
├── common/      # ApiResponse, ErrorResponse, PageResponse, ErrorCode, BusinessException, GlobalExceptionHandler
├── config/      # AiConfig (OpenRouterProperties + ProductionConfigValidator), AsyncConfig, DatabaseConstraintSyncRunner, OpenApiConfig, QdrantConfig
├── document/    # config, controller, dto, entity (Document, DocumentExtractedPage, DocumentSummary), enums (DocumentSourceFormat, DocumentStatus, SummaryType), mapper, repository, service (CRUD, PDF/PPTX/DOCX Extraction, Processing, Summary)
├── flashcard/   # controller, dto, entity (FlashcardDeck, Flashcard, FlashcardReviewLog), enums (FlashcardReviewRating), repository, service (FlashcardService, FlashcardGenerationService, Sm2Scheduler)
├── health/      # QdrantHealthIndicator
├── note/        # controller (BookmarkController, StudyNoteController), dto, entity (DocumentBookmark, StudyNote), enums (NoteColorTag), repository, service
├── quiz/        # controller, dto, entity (Quiz, QuizQuestion, QuizAttempt, QuizAttemptAnswer), enums (QuizDifficulty, QuizQuestionType, QuizAttemptStatus), repository, service (QuizService, QuizGenerationService)
├── security/    # SecurityConfig (OAuth2 Resource Server HS256), jwt, handler (401/403), model, service
├── storage/     # StorageProperties, FileStorageService, LocalFileStorageService
├── subject/     # controller, dto, entity (Subject), mapper, repository, service
└── user/        # controller, dto, entity (User), enums, mapper, repository, service
```

---

## Yêu cầu môi trường

- **JDK 21** (đã cài `JAVA_HOME` hoặc sử dụng Gradle Toolchain)
- **Docker Desktop** (để chạy PostgreSQL `17` và Qdrant `1.18.3`)
- **Ollama** (cài cục bộ và tải model embedding `bge-m3`)
- **OpenRouter API Key** (khuyến nghị chọn model ổn định như `google/gemini-2.5-flash`, `openai/gpt-4.1-mini` hoặc `deepseek/deepseek-chat-v3-0324` khi đánh giá chất lượng RAG/Active Learning)

---

## Hướng dẫn cài đặt và chạy dự án (Local Dev)

Thực hiện các lệnh sau tại thư mục `backend/`.

### Bước 1: Khởi động PostgreSQL và Qdrant

```powershell
docker compose -f infrastructure/docker-compose.yml up -d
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
- `AI_CHAT_MODEL_PROVIDER`: giữ `none` (Backend tự động dùng OpenRouter REST + SSE client trực tiếp khi có `OPENROUTER_API_KEY` và `OPENROUTER_MODEL`) hoặc đặt `openai` để dùng Spring AI ChatModel.
- `OPENROUTER_API_KEY`, `OPENROUTER_MODEL`: API Key và mã model OpenRouter (ví dụ `google/gemini-2.5-flash`).

> **Lưu ý quan trọng khi cấu hình `.env`:**
> - Ở profile `dev` (mặc định), Spring Boot tự động nạp `backend/.env` qua `spring.config.import` trong `application-dev.yml`.
> - **Không bọc giá trị trong dấu ngoặc kép** (dùng cú pháp `KEY=value`).
> - **Không bao giờ commit file `.env`** lên Git (đã được loại trừ trong `.gitignore`).
> - Khi triển khai **Production** (`SPRING_PROFILES_ACTIVE=prod`), cấu hình bằng biến môi trường hệ thống (OS environment variables luôn có độ ưu tiên cao hơn `.env`, và `ProductionConfigValidator` sẽ chặn khởi động nếu thiếu cấu hình an toàn).

#### Bảng biến môi trường chính

| Biến môi trường | Bắt buộc | Mô tả |
| --- | :---: | --- |
| `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | Có (`DB_PASSWORD`) | Kết nối PostgreSQL chính (`studymind_db`) |
| `TEST_DB_URL`, `TEST_DB_USERNAME`, `TEST_DB_PASSWORD` | Khi chạy test | Kết nối PostgreSQL kiểm thử cô lập (`studymind_test_db`) |
| `JWT_SECRET` | Có | Khóa ký JWT HS256 dạng Base64 (>= 32 byte sau giải mã) |
| `AI_CHAT_MODEL_PROVIDER` | Khi dùng AI | `none` (OpenRouter REST + SSE trực tiếp) hoặc `openai` (Spring AI ChatModel) |
| `OPENROUTER_API_KEY`, `OPENROUTER_MODEL` | Khi dùng AI | Khóa API và tên model OpenRouter |
| `OPENROUTER_REASONING_EFFORT` | Tùy chọn | Mức suy luận cho reasoning models (`minimal` / `low` / `medium` / `high` / `none`) |
| `RAG_TOP_K`, `RAG_CANDIDATE_TOP_K`, `RAG_SIMILARITY_THRESHOLD`, `RAG_LEXICAL_WEIGHT`, `RAG_LEXICAL_RESCUE_*`, `RAG_QUERY_REWRITING_ENABLED`, `RAG_NEIGHBOR_EXPANSION_ENABLED` | Mặc định sẵn | Tham số tinh chỉnh chất lượng truy xuất RAG (xem chi tiết trong `.env.example`) |
| `SUMMARY_MAX_*` | Mặc định sẵn | Tham số giới hạn nhóm, chunk, số lượt gọi LLM và max token cho tóm tắt Map-Reduce |
| `OLLAMA_BASE_URL`, `OLLAMA_EMBEDDING_MODEL` | Mặc định sẵn | Địa chỉ Ollama (`http://127.0.0.1:11434`) & model `bge-m3` |
| `QDRANT_HOST`, `QDRANT_GRPC_PORT`, `QDRANT_HTTP_URL` | Mặc định sẵn | Kết nối Qdrant gRPC (`6334`) & HTTP (`6333`) |
| `UPLOAD_DIR` | Mặc định `./uploads` | Thư mục lưu file PDF/PPTX/DOCX nội bộ |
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

Khi khởi động thành công, ứng dụng lắng nghe tại `http://localhost:8080`. Kiểm tra nhanh:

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

---

## Chạy kiểm thử tự động

> Lưu ý: Bộ test persistence và integration sử dụng database cô lập `studymind_test_db` (`TEST_DB_URL`, `TEST_DB_USERNAME`, `TEST_DB_PASSWORD`) để bảo vệ dữ liệu của `studymind_db`.

```powershell
# Chạy toàn bộ build và bộ kiểm thử tự động (153 test methods / 34 files)
.\gradlew.bat clean build --no-daemon

# Chỉ biên dịch kiểm tra cú pháp (nhanh)
.\gradlew.bat compileKotlin compileTestKotlin --no-daemon

# Chạy riêng nhóm Persistence Tests (chỉ cần PostgreSQL)
.\gradlew.bat test --tests "com.studymind.backend.persistence.*" --no-daemon

# Chạy riêng nhóm Unit Test RAG, SM-2 & Active Learning AI (không cần hạ tầng ngoài)
.\gradlew.bat test --tests "*UnitTest" --no-daemon
```
