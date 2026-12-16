# StudyMind

**StudyMind** là nền tảng hỗ trợ học tập thông minh trên Android kết hợp AI, giúp sinh viên và người học quản lý tài liệu **PDF, PPTX, DOCX** theo môn học, đọc tài liệu kèm ghi chú/bookmark, tạo tóm tắt AI 5 chế độ, hỏi đáp **RAG thời gian thực (SSE Streaming)** kèm trích dẫn đúng số trang nguồn, đồng thời ôn tập chủ động với **Flashcards SM-2**, **AI Quiz**, **Ngân hàng câu sai** và **Bảng điều khiển tiến độ học tập**.

---

## Trạng thái hoàn thiện dự án

| Phân hệ | Công nghệ cốt lõi | Phạm vi triển khai | Kiểm thử tự động | Tài liệu chi tiết |
| :--- | :--- | :--- | :--- | :--- |
| **Backend** (`backend/`) | Spring Boot `4.2.0`, Kotlin `2.4.21`, PostgreSQL `17`, Qdrant `1.18.3`, Ollama `bge-m3`, OpenRouter, Apache PDFBox `3.0.8` & POI `5.4.1` | **75 REST API** (12 controller, 20 bảng nghiệp vụ, 15 module) | `153` test methods (`34` test files: Unit, Persistence, Security, RAG, Active Learning, SSE, E2E) | [backend/README.md](backend/README.md) |
| **Frontend** (`frontend/`) | Android, Kotlin `2.2.10`, Jetpack Compose, Material 3, Hilt, Paging 3, Retrofit/OkHttp (SSE), WorkManager | **16 màn hình** (4 tab điều hướng, 10 feature module, 18 shared components) | `80` Offline Unit/Mock Tests + `8` Live Backend Integration Tests (`25` test files) | [frontend/README.md](frontend/README.md) |

---

## Tính năng nổi bật

- **Xác thực & Quản lý phiên bảo mật**: Đăng ký, đăng nhập, kiểm tra độ mạnh mật khẩu 5 tiêu chí, JWT HS256 kết hợp Refresh Token Rotation, đổi mật khẩu thu hồi phiên toàn thiết bị, đăng xuất thu hồi phiên hiện tại và lưu token mã hóa AES-256-GCM bằng Android Keystore.
- **Quản lý Môn học & Thư viện đa định dạng (PDF / PPTX / DOCX)**: Phân loại tài liệu theo môn học (hỗ trợ đặt **ngày thi** và **mục tiêu phút học/tuần**), tìm kiếm có debounce, lọc theo môn/trạng thái, sắp xếp, phân trang Paging 3, upload qua Android SAF và theo dõi trạng thái xử lý (`UPLOADED` → `PROCESSING` → `READY` / `FAILED`).
- **Đọc tài liệu sâu, Bookmark & Sổ tay Ghi chú**: Trình đọc PDF nội bộ (`PdfRenderer` hỗ trợ zoom, nhảy trang, tải xuống có xác thực JWT) kết hợp trình đọc có cấu trúc cho **PPTX/DOCX**; tự động lưu tiến độ đọc (`reading-progress`), đánh dấu trang (**Bookmarks**), tạo ghi chú **Markdown + công thức LaTeX** gắn 6 nhãn màu, đồng bộ giữa từng tài liệu và **Sổ tay toàn cục (`Notes`)**, cũng như lưu thẳng câu trả lời AI thành ghi chú.
- **Tóm tắt AI 5 chế độ**: Hỗ trợ **Ngắn gọn (`SHORT`)**, **Chi tiết (`DETAILED`)**, **Ý chính (`KEY_POINTS`)**, **Thuật ngữ (`GLOSSARY`)** và **Đề cương ôn tập (`STUDY_GUIDE`)** với chiến lược Map-Reduce cho tài liệu dài, hiển thị Markdown (bảng biểu, danh sách) + công thức toán **LaTeX**, hỗ trợ tạo lại và xóa từng loại hoặc toàn bộ.
- **Hỏi đáp RAG đơn/đa tài liệu, SSE Streaming & 4 chế độ gia sư**: Chọn từ **1 đến 10 tài liệu `READY`** làm ngữ cảnh; hỗ trợ 4 chế độ học (**`QA`**, **`SOCRATIC`**, **`FEYNMAN`**, **`EXAM_DRILL`**); truyền phát câu trả lời thời gian thực qua **SSE (`text/event-stream`)**; tối ưu chất lượng truy xuất với **Query Rewriting**, **Hybrid Vector + Lexical Scoring**, **Lexical Rescue**, **Neighbor Chunk Expansion**, **Refusal Citation Filter** và **Query-centered Excerpts**; bấm chip trích dẫn (`[1] Tên tài liệu • Tr. X`) để xem trước và **nhảy thẳng đúng trang tài liệu**.
- **Học tập chủ động (Active Learning — Flashcards SM-2 & AI Quiz)**:
  - **Flashcards SM-2**: Tự tạo hoặc sinh bộ thẻ từ tài liệu/tin nhắn chat bằng AI; thuật toán lặp lại ngắt quãng **SM-2** (4 mức đánh giá `AGAIN`, `HARD`, `GOOD`, `EASY`), hàng đợi thẻ đến hạn và **nhắc lịch ôn tập hàng ngày** qua Android **WorkManager**.
  - **AI Quiz & Ngân hàng câu sai**: Sinh bài trắc nghiệm (`MCQ` / `TRUE_FALSE`) theo 3 độ khó (`EASY`, `MEDIUM`, `HARD`), kiểm tra đáp án tức thì từng câu, làm bài chấm điểm kèm giải thích chi tiết và tự động gom **câu làm sai** để tạo bài luyện tập lại.
- **Study Analytics Dashboard & Trải nghiệm học thuật tinh gọn**: Thống kê chuỗi ngày học (**streak**), số phút học hôm nay/tuần, biểu đồ 7 ngày, mục *Tiếp tục đọc*, đếm ngược ngày thi và tiến độ từng môn; giao diện *Calm Academic Workspace* (`Be Vietnam Pro` + `JetBrains Mono`) hỗ trợ mượt mà **Theo hệ thống / Sáng / Tối**.

---

## Kiến trúc tổng thể

```mermaid
flowchart LR
    App["StudyMind Android\n(Kotlin + Jetpack Compose + Material 3\n16 màn hình • WorkManager • LaTeX/Markdown)"]
    API["StudyMind Backend\n(Spring Boot 4.2 Modular Monolith\n75 REST API • SSE Streaming • JWT HS256)"]
    PG[("PostgreSQL 17\n20 bảng nghiệp vụ")]
    QD[("Qdrant 1.18.3\ndocument_chunks\n1024-dim Cosine")]
    OL["Ollama (Local)\nEmbedding bge-m3"]
    OR["OpenRouter API\nLLM Chat, Stream, Summary,\nFlashcards & Quiz"]
    FS[("Local File Storage\nPDF / PPTX / DOCX")]

    App <-->|"HTTP/HTTPS JSON, SSE Stream\n& Binary File (Bearer JWT + Refresh)"| API
    API <--> PG
    API <--> QD
    API <--> OL
    API <--> OR
    API <--> FS
```

---

## Cấu trúc thư mục

```text
StudyMind/
├── backend/                        # Spring Boot Backend (Modular Monolith, 75 REST API)
│   ├── docs/                       # Đặc tả API chi tiết & hướng dẫn tích hợp Android
│   ├── infrastructure/             # docker-compose.yml (PostgreSQL 17 & Qdrant 1.18.3)
│   ├── src/                        # Mã nguồn Kotlin (15 module), Flyway V1 (20 bảng) & 153 bài kiểm thử (34 files)
│   ├── .env.example                # Mẫu biến môi trường cho Local Dev (DB, JWT, OpenRouter, RAG)
│   ├── studymind_schema.sql        # Schema đầy đủ 20 bảng PostgreSQL (đồng bộ với Flyway V1__init_schema.sql)
│   └── README.md                   # Hướng dẫn cài đặt, cấu hình và vận hành Backend
├── frontend/                       # Ứng dụng Android (Kotlin + Jetpack Compose)
│   ├── app/src/main/               # 16 màn hình, 4 tab chính, 10 feature module, 18 shared components
│   ├── app/src/test/               # 80 Offline Unit/Mock Tests + 8 Live Backend Integration Tests (25 files)
│   ├── gradle/libs.versions.toml   # Quản lý dependency tập trung
│   └── README.md                   # Hướng dẫn build, chạy và kiểm thử Android
└── README.md                       # Tài liệu tổng quan toàn dự án
```

---

## Hướng dẫn khởi chạy nhanh (Local Development)

### Yêu cầu tiên quyết

- **JDK 21**
- **Docker Desktop** (chạy PostgreSQL `17` và Qdrant `1.18.3`)
- **Ollama** đã cài đặt cục bộ (cho model embedding `bge-m3`)
- **OpenRouter API Key** (cho Tóm tắt AI, Hỏi đáp RAG/SSE, sinh Flashcards & AI Quiz)
- **Android Studio** (hỗ trợ AGP `9.3.3` và SDK `36.1`) cùng Android Emulator hoặc thiết bị Android thật (`API 24+`)

### Bước 1: Khởi chạy hạ tầng dữ liệu & AI cục bộ

Tại thư mục `backend/`:

```powershell
# 1. Khởi động PostgreSQL (5432) và Qdrant (6333 / 6334)
docker compose -f infrastructure/docker-compose.yml up -d

# 2. Tạo Qdrant collection document_chunks (chỉ cần chạy lần đầu)
Invoke-RestMethod -Method Put -Uri "http://127.0.0.1:6333/collections/document_chunks" -ContentType "application/json" -Body '{"vectors":{"size":1024,"distance":"Cosine"}}'
Invoke-RestMethod -Method Put -Uri "http://127.0.0.1:6333/collections/document_chunks/index" -ContentType "application/json" -Body '{"field_name":"user_id","field_schema":"keyword"}'
Invoke-RestMethod -Method Put -Uri "http://127.0.0.1:6333/collections/document_chunks/index" -ContentType "application/json" -Body '{"field_name":"document_id","field_schema":"keyword"}'
Invoke-RestMethod -Method Put -Uri "http://127.0.0.1:6333/collections/document_chunks/index" -ContentType "application/json" -Body '{"field_name":"processing_version","field_schema":"integer"}'

# 3. Khởi động Ollama và tải model embedding bge-m3
ollama serve
ollama pull bge-m3
```

### Bước 2: Cấu hình và chạy Backend

Tại thư mục `backend/`:

```powershell
Copy-Item .env.example .env
# Mở backend/.env điền DB_PASSWORD, JWT_SECRET, OPENROUTER_API_KEY, OPENROUTER_MODEL (vd: google/gemini-2.5-flash)

.\gradlew.bat bootRun
```

Backend lắng nghe mặc định tại `http://localhost:8080` (Swagger UI cho toàn bộ **75 API** tại `http://localhost:8080/swagger-ui.html`).

### Bước 3: Chạy ứng dụng Android Frontend

1. Mở thư mục `frontend/` trong **Android Studio** và đồng bộ Gradle.
2. Trên **Android Emulator**: bản Debug đã mặc định trỏ tới `http://10.0.2.2:8080/api/v1/`, chỉ cần bấm **Run**.
3. Trên **điện thoại thật qua USB**: chạy `adb reverse tcp:8080 tcp:8080` và thêm `STUDYMIND_DEBUG_BASE_URL=http://127.0.0.1:8080/api/v1/` vào `frontend/local.properties`.

Hoặc build APK Debug trực tiếp tại `frontend/`:

```powershell
.\gradlew.bat assembleDebug --no-daemon
```

APK Debug đầu ra: `frontend/app/build/outputs/apk/debug/app-debug.apk`.

---

## Tài liệu tham khảo nội bộ

- **Backend & Hạ tầng:** [backend/README.md](backend/README.md)
- **Tài liệu API tích hợp cho Android (75 API):** [backend/docs/api-reference-android.md](backend/docs/api-reference-android.md) *(xem schema OpenAPI tương tác đầy đủ tại Swagger UI `/swagger-ui.html` ở profile `dev`)*
- **Frontend Android & Kiểm thử:** [frontend/README.md](frontend/README.md)
- **Schema PostgreSQL (20 bảng):** [backend/studymind_schema.sql](backend/studymind_schema.sql) & [V1__init_schema.sql](backend/src/main/resources/db/migration/V1__init_schema.sql)

---

## Kiểm thử nhanh toàn dự án

```powershell
# Backend (153 test methods / 34 test files)
cd backend
.\gradlew.bat test --no-daemon

# Frontend offline unit tests (80 offline tests; 8 LiveBackend tests tự bỏ qua nếu không truyền liveBackendUrl)
cd ..\frontend
.\gradlew.bat testDebugUnitTest --no-daemon
```

> Lưu ý triển khai Production: Trước khi phát hành thực tế, cần cấu hình biến môi trường Production cho Backend (`SPRING_PROFILES_ACTIVE=prod` — Flyway `V1__init_schema.sql` tự động bật cùng `ddl-auto: validate`), chọn model ổn định cho `OPENROUTER_MODEL`, chốt `applicationId`, cung cấp HTTPS `STUDYMIND_RELEASE_BASE_URL`, cấu hình Release Keystore và bật R8 (`optimization { enable = true }`) cho Android.
