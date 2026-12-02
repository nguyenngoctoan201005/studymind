# StudyMind

**StudyMind** là nền tảng hỗ trợ học tập thông minh trên Android kết hợp AI, giúp sinh viên và người học quản lý giáo trình PDF theo môn học, đọc tài liệu trực tiếp, tạo tóm tắt AI nhiều cấp độ và hỏi đáp **RAG (Retrieval-Augmented Generation)** trên một hoặc nhiều tài liệu kèm **trích dẫn đúng số trang nguồn**.

---

## Trạng thái hoàn thiện dự án

| Phân hệ | Công nghệ cốt lõi | Tiến độ | Kiểm thử xác minh | Tài liệu chi tiết |
| :--- | :--- | :---: | :--- | :--- |
| **Backend** (`backend/`) | Spring Boot `4.2`, Kotlin `2.4`, PostgreSQL `17`, Qdrant `1.18.3`, Ollama `bge-m3`, OpenRouter | ✅ **100%** (38/38 REST API) | `118/118` automated tests PASS + E2E thật | [backend/README.md](backend/README.md) |
| **Frontend** (`frontend/`) | Android, Kotlin `2.2`, Jetpack Compose, Material 3, Hilt, Paging 3, Retrofit/OkHttp | ✅ **100%** (7/7 giai đoạn, 10/10 màn hình) | `48/48` Unit Tests + Live Backend Tests + Android Runtime (`Pixel_10_Pro_XL`, API 37) PASS | [frontend/README.md](frontend/README.md) |

---

## Tính năng nổi bật

- **Xác thực & Quản lý phiên bảo mật**: Đăng ký, đăng nhập, kiểm tra độ mạnh mật khẩu 5 tiêu chí, JWT HS256 kết hợp Refresh Token Rotation, đổi mật khẩu thu hồi phiên toàn thiết bị, đăng xuất thu hồi phiên thiết bị hiện tại và lưu token mã hóa AES-256-GCM bằng Android Keystore.
- **Quản lý Môn học & Thư viện PDF**: Phân loại tài liệu theo môn học (hỗ trợ lọc *Tất cả*, *Chưa phân loại*, theo môn, theo trạng thái), tìm kiếm có debounce, sắp xếp, phân trang Paging 3, upload PDF qua Android SAF và theo dõi trạng thái xử lý (`UPLOADED` → `PROCESSING` → `READY` / `FAILED`).
- **Đọc PDF & Tóm tắt AI**: Trình đọc PDF nội bộ (`PdfRenderer`) hỗ trợ cuộn trang, phóng to/thu nhỏ, nhảy trang nhanh, tải xuống có xác thực JWT; tạo tóm tắt AI theo 3 chế độ **Ngắn gọn (`SHORT`)**, **Chi tiết (`DETAILED`)**, **Ý chính (`KEY_POINTS`)** với chiến lược Map-Reduce cho giáo trình dài, hiển thị Markdown chuẩn, hỗ trợ tạo lại và xóa từng loại hoặc toàn bộ.
- **Hỏi đáp RAG đơn/đa tài liệu & Kiểm chứng trích dẫn**: Chọn từ **1 đến 10 tài liệu `READY`** làm ngữ cảnh hỏi đáp; truy xuất ngữ nghĩa bằng Ollama `bge-m3` + Qdrant; hiển thị nguồn trích dẫn (`[1] Tên tài liệu • Tr. X`), xem trước đoạn trích (`BS07`) và **mở thẳng đúng trang PDF** trên màn hình đọc tài liệu, bấm Back quay lại nguyên trạng phòng Chat; tự động fallback an toàn khi câu hỏi ngoài phạm vi tài liệu.
- **Trải nghiệm học thuật tinh gọn**: Phong cách *Calm Academic Workspace* với bộ chữ tiếng Việt `Be Vietnam Pro` + `JetBrains Mono`, chuyển đổi mượt mà **Theo hệ thống / Sáng / Tối** và lưu bền vững qua DataStore.

---

## Kiến trúc tổng thể

```mermaid
flowchart LR
    App["StudyMind Android\n(Kotlin + Jetpack Compose + Material 3)"]
    API["StudyMind Backend\n(Spring Boot 4.2 Modular Monolith\n38 REST API + JWT HS256)"]
    PG[("PostgreSQL 17\n9 bảng nghiệp vụ")]
    QD[("Qdrant 1.18.3\ndocument_chunks\n1024-dim Cosine")]
    OL["Ollama (Local)\nEmbedding bge-m3"]
    OR["OpenRouter API\nLLM Chat & Summary"]
    FS[("Local File Storage\nPDF uploads")]

    App <-->|"HTTPS/HTTP JSON & PDF Stream\n(Bearer JWT + Refresh Rotation)"| API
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
├── backend/                        # Spring Boot Backend (Modular Monolith, 38 REST API)
│   ├── docs/                       # Đặc tả API chi tiết & api-reference-android.md
│   ├── infrastructure/             # docker-compose.yml (PostgreSQL 17 & Qdrant 1.18.3)
│   ├── src/                        # Mã nguồn Kotlin & 118 bài kiểm thử
│   ├── .env.example                # Mẫu biến môi trường cho Local Dev
│   └── README.md                   # Hướng dẫn cài đặt và vận hành Backend
├── frontend/                       # Ứng dụng Android (Kotlin + Jetpack Compose)
│   ├── app/src/main/               # 10 màn hình, 8 Bottom Sheet, 8 Dialog, 14 Shared Components
│   ├── app/src/test/               # 48 Unit/Mock Tests + Live Backend Integration Tests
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
- **OpenRouter API Key** (cho tính năng Tóm tắt AI và Hỏi đáp RAG)
- **Android Studio** (SDK `36.1`) cùng Android Emulator hoặc thiết bị Android thật (`API 24+`)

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
# Mở backend/.env điền DB_PASSWORD, JWT_SECRET, AI_CHAT_MODEL_PROVIDER=openai, OPENROUTER_API_KEY, OPENROUTER_MODEL

.\gradlew.bat bootRun
```

Backend lắng nghe mặc định tại `http://localhost:8080` (Swagger UI tại `http://localhost:8080/swagger-ui.html`).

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
- **Tài liệu 38 REST API cho Android:** [backend/docs/api-reference-android.md](backend/docs/api-reference-android.md)
- **Frontend Android & Kiểm thử:** [frontend/README.md](frontend/README.md)
- **Database Schema:** [backend/studymind_schema.sql](backend/studymind_schema.sql)

---

## Kiểm thử nhanh toàn dự án

```powershell
# Backend (118 tests)
cd backend
.\gradlew.bat test --no-daemon

# Frontend offline unit tests (48 tests)
cd ..\frontend
.\gradlew.bat testDebugUnitTest --no-daemon
```

> Lưu ý triển khai Production: Trước khi phát hành thực tế, cần cấu hình biến môi trường Production cho Backend (`SPRING_PROFILES_ACTIVE=prod`), thay `OPENROUTER_MODEL` sang model ổn định thay cho router `openrouter/free`, chốt `applicationId`, cung cấp HTTPS `STUDYMIND_RELEASE_BASE_URL`, cấu hình Release Keystore và bật R8 cho Android.
