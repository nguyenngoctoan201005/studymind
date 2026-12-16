# StudyMind Frontend (Android)

Ứng dụng di động Android cho nền tảng học tập thông minh **StudyMind**, xây dựng bằng **Kotlin** và **Jetpack Compose (Material 3)** theo định hướng thiết kế **Calm Academic Workspace** (hỗ trợ đầy đủ **Light / Dark / System Mode**).

Ứng dụng tích hợp trực tiếp với **StudyMind Backend** (75 REST API) để quản lý tài liệu **PDF, PPTX, DOCX** theo môn học, đọc tài liệu sâu kèm **Bookmarks & Ghi chú Markdown/LaTeX**, tạo **Tóm tắt AI 5 chế độ**, hỏi đáp **RAG đơn/đa tài liệu thời gian thực (SSE Streaming)** với **4 chế độ gia sư AI**, ôn tập chủ động bằng **Flashcards SM-2**, **AI Quiz**, **Ngân hàng câu sai** và theo dõi tiến độ trên **Study Dashboard**.

---

## Tổng quan triển khai

- **16 màn hình** được tổ chức theo **4 tab điều hướng chính** (*Thư viện*, *Ôn tập*, *Hội thoại*, *Tài khoản*) cùng các luồng chi tiết chuyên sâu (Đọc tài liệu, Chat RAG, Sổ tay ghi chú, Quản lý môn học, Ôn Flashcards SM-2, Làm & xem kết quả AI Quiz, Đổi mật khẩu).
- **10 feature module**: `auth`, `subject`, `document`, `study`, `practice`, `flashcard`, `quiz`, `note`, `chat`, `account`.
- **18 Shared UI Components** trong `ui/components/` (bao gồm `MarkdownParser`, `MarkdownReader`, `LatexMathFormatter`, `ChatMessageBubble`, `CitationChipStrip`, `AsyncThinkingBubble`, `DocumentCard`, `PasswordStrengthChecklist`, ...).
- **Kiểm thử tự động**: **77 Offline Unit & MockWebServer Tests** + **8 Live Backend Integration Tests** (`85` test methods trên `25` test files).

---

## Công nghệ sử dụng

| Thành phần | Công nghệ / Phiên bản |
| :--- | :--- |
| **Ngôn ngữ & Build** | Kotlin `2.2.10`, Android Gradle Plugin `9.3.3`, Gradle `9.5.0`, KSP `2.3.6` |
| **SDK** | `minSdk 24` (Android 7.0), `targetSdk 36`, `compileSdk 36.1` |
| **UI & Design System** | Jetpack Compose (`compose-bom:2026.02.01`), Material 3, Font `Be Vietnam Pro` & `JetBrains Mono` |
| **Kiến trúc** | MVVM + Repository Pattern + Package by Feature |
| **DI & Điều hướng** | Hilt `2.60.1`, Navigation Compose `2.9.0` (Type-safe Routes) |
| **Mạng & Streaming** | Retrofit `2.11.0`, OkHttp `4.12.0` (REST + SSE Streaming), Kotlinx Serialization `1.9.0` |
| **Bất đồng bộ, Phân trang & Nhắc lịch** | Kotlin Coroutines `1.10.2`, StateFlow, Paging 3 (`3.3.6`), WorkManager (`2.10.0`) |
| **Lưu trữ, Đọc tài liệu & Bảo mật** | Preferences DataStore `1.1.7`, Android Keystore (`AES-256-GCM`), Android `PdfRenderer`, Structured Reader (`PPTX`/`DOCX`), `MarkdownReader` & `LatexMathFormatter` |
| **Kiểm thử** | JUnit 4, `kotlinx-coroutines-test`, OkHttp `MockWebServer` |

---

## Kiến trúc mã nguồn

```text
app/src/main/java/com/example/studymind_frontend
├── MainActivity.kt                    # Edge-to-edge + đồng bộ màu thanh hệ thống theo ThemeMode
├── AppViewModel.kt                    # Theo dõi ThemeMode (DataStore) & SessionEvent toàn cục
├── StudyMindApplication.kt            # @HiltAndroidApp
├── core/
│   ├── common/                        # ApiErrorCode, AppResult, SafeApiCall, UiErrorMapper, DispatcherProvider
│   ├── config/                        # AppConfig (Base URL, timeout AI/default, giới hạn 20MB / 10 docs / 2000 ký tự)
│   ├── di/                            # CoroutineModule, NetworkModule (@DefaultRetrofit / @AiRetrofit / @RefreshRetrofit), StorageModule
│   ├── network/                       # ApiResponseDto, AuthInterceptor, AuthRefreshApi, NetworkQualifiers, PublicEndpoints, TokenAuthenticator
│   ├── security/                      # KeystoreCryptoManager (AES-256-GCM), TokenStorage, SessionManager
│   └── storage/                       # PdfCacheManager (account-scoped + LRU), ThemePreferences, ReminderPreferences (DataStore)
├── feature/
│   ├── auth/                          # Splash, Login, Register, AuthApi, UserApi, AuthRepository, AuthValidation
│   ├── subject/                       # Subjects (ngày thi & mục tiêu phút/tuần), SubjectDialogs, SubjectPagingSource
│   ├── document/                      # Library, DocumentDetail (4 tab: PDF/Structured PPTX-DOCX, Summary 5 chế độ, Notes, Chats), PdfPageRenderer, PdfDeviceSaver
│   ├── study/                         # StudyDashboardSection (streak, phút học, 7-day chart, continue reading, upcoming exams)
│   ├── practice/                      # PracticeHub (Tab 2: Flashcards SM-2, AI Quizzes, Wrong Questions) & DocumentStudyActionsViewModel
│   ├── flashcard/                     # FlashcardDeckDetail, FlashcardReview (SM-2), GenerateFlashcardsBottomSheet, WorkManager FlashcardReminderScheduler/Worker
│   ├── quiz/                          # GenerateQuizBottomSheet, QuizPlayer (MCQ/True-False + instant check), QuizResult
│   ├── note/                          # Notes (Sổ tay học tập toàn cục), NoteComponents (Markdown + 6 nhãn màu + Bookmarks)
│   ├── chat/                          # Conversations, ChatRoom (SSE Streaming, 4 Study Modes, Save-to-Note/Flashcard, Citations), ChatBottomSheets/Dialogs
│   └── account/                       # Account (Hồ sơ, ThemeMode, nhắc lịch ôn Flashcards, Logout), ChangePassword
└── ui/
    ├── components/                    # 18 Shared Components (MarkdownParser, MarkdownReader, LatexMathFormatter, ChatMessageBubble, CitationChipStrip, DocumentCard, ...)
    ├── navigation/                    # StudyMindRoute (Type-safe), StudyMindNavHost, MainBottomNavItem & MainShellBottomBar (4 tab)
    └── theme/                         # Color, Type, Shape, Spacing, Theme (Calm Academic Workspace Light/Dark/System)
```

---

## Danh mục màn hình và chức năng chính (16 màn hình)

| Nhóm | Màn hình (`StudyMindRoute`) | Chức năng chính |
| :--- | :--- | :--- |
| **Xác thực** | `Splash` (`S01`) | Tự động kiểm tra token cục bộ và khôi phục phiên qua `GET /users/me` (tự động refresh nếu Access Token hết hạn). |
| **Xác thực** | `Login` (`S02`) | Xác thực `POST /auth/login`, hỗ trợ điền sẵn email từ `Register`, xóa backstack sau đăng nhập. |
| **Xác thực** | `Register` (`S03`) | Đăng ký tài khoản `POST /auth/register`, `PasswordStrengthChecklist` 5 tiêu chí theo thời gian thực. |
| **Tab 1** | `Library` (`S04`) | **Study Dashboard** (streak, phút học, biểu đồ 7 ngày, tiếp tục đọc, kỳ thi sắp tới) + thư viện **PDF/PPTX/DOCX** phân trang Paging 3, tìm kiếm (debounce 350ms), lọc môn/trạng thái, upload SAF, polling trạng thái theo Lifecycle, lối tắt tới Môn học & Sổ tay. |
| **Tab 2** | `PracticeHub` | Trung tâm ôn tập chủ động: thẻ Flashcards đến hạn ôn, danh sách bộ thẻ, danh sách bài AI Quiz và mục ôn tập **Ngân hàng câu sai**. |
| **Tab 3** | `Conversations` (`S07`) | Danh sách phiên hỏi đáp RAG phân trang (hiển thị badge Study Mode), tìm kiếm, sắp xếp, đổi tên, xóa, tạo mới. |
| **Tab 4** | `Account` (`S09`) | Avatar chữ cái đầu, chỉnh sửa họ tên, chuyển nhanh giao diện **Hệ thống / Sáng / Tối**, bật/tắt **nhắc lịch ôn Flashcards hàng ngày** (WorkManager + quyền `POST_NOTIFICATIONS` trên Android 13+), đổi mật khẩu, đăng xuất. |
| **Quản lý** | `Subjects` (`S05`) | CRUD môn học kèm **ngày thi (`examDate`)** và **mục tiêu phút học/tuần (`targetWeeklyMinutes`)**, chạm thẻ để lọc nhanh tài liệu tại `Library`. |
| **Tài liệu** | `DocumentDetail` (`S06`) | **4 tab**: **Đọc tài liệu** (`PdfRenderer` cho PDF + `StructuredDocumentViewerTab` cho PPTX/DOCX, bookmark trang, tự động lưu tiến độ đọc), **Tóm tắt AI** (5 chế độ `SHORT`/`DETAILED`/`KEY_POINTS`/`GLOSSARY`/`STUDY_GUIDE` với `MarkdownReader` & `LatexMathFormatter`), **Ghi chú** của tài liệu, **Hội thoại** liên quan; hỗ trợ sinh nhanh **Flashcards** và **AI Quiz** trực tiếp từ tài liệu. |
| **Ghi chú** | `Notes` | Sổ tay học tập toàn cục: xem/lọc/tìm kiếm toàn bộ **Study Notes** (Markdown + LaTeX, 6 nhãn màu) và **Bookmarks**, mở thẳng đúng trang tài liệu nguồn. |
| **RAG Chat** | `ChatRoom` (`S08`) | Context Bar quản lý `1..10` tài liệu `READY`, chọn **4 Study Modes** (`QA`, `SOCRATIC`, `FEYNMAN`, `EXAM_DRILL`), trả lời thời gian thực bằng **SSE Streaming**, hiển thị Markdown bảng biểu & **LaTeX**, chip trích dẫn nhảy thẳng đúng trang trên `DocumentDetail`, tạo lại câu trả lời và **lưu tin nhắn AI thành Ghi chú hoặc Flashcard**. |
| **Flashcards** | `FlashcardDeckDetail` | Quản lý chi tiết bộ thẻ: xem danh sách thẻ, thêm/sửa/xóa thẻ thủ công, đổi tên/xóa bộ thẻ và bắt đầu phiên ôn. |
| **Flashcards** | `FlashcardReview` | Giao diện lật thẻ tương tác áp dụng thuật toán **SM-2** (4 mức `AGAIN`, `HARD`, `GOOD`, `EASY`), hỗ trợ hiển thị Markdown/LaTeX và ôn theo bộ thẻ, môn học hoặc toàn bộ thẻ đến hạn. |
| **Quiz** | `QuizPlayer` | Làm bài trắc nghiệm (`MCQ` / `TRUE_FALSE`) do AI tạo hoặc từ ngân hàng câu sai, hỗ trợ kiểm tra đáp án nhanh từng câu (`check`) và nộp bài chấm điểm. |
| **Quiz** | `QuizResult` | Xem điểm tổng kết, tỷ lệ đúng/sai, đối chiếu từng câu kèm giải thích chi tiết (Markdown/LaTeX) và làm lại. |
| **Bảo mật** | `ChangePassword` (`S10`) | Đổi mật khẩu `POST /auth/change-password`, tái sử dụng `PasswordStrengthChecklist`, thu hồi phiên và xóa toàn bộ backstack về `Login`. |

---

## Bảo mật và cơ chế ổn định

- **Lưu trữ token an toàn**: Access Token và Refresh Token được mã hóa **AES-256-GCM** qua Android Keystore trước khi lưu vào Preferences DataStore; đã loại trừ khỏi Android Auto Backup (`allowBackup="false"`, `backup_rules.xml`, `data_extraction_rules.xml`).
- **Refresh Token Rotation chống race condition**: `TokenAuthenticator` tuần tự hóa các lỗi `401` đồng thời qua `Mutex` (chỉ gửi 1 request `POST /auth/refresh`), giới hạn số lần thử lại và không xóa phiên khi chỉ mất mạng tạm thời.
- **Dọn phiên triệt để**: Khi đăng xuất, đổi mật khẩu hoặc đổi tài khoản, `SessionManager` đồng thời xóa token, xóa toàn bộ `PdfCacheManager`, hủy các HTTP call đang chạy (`OkHttpClient.dispatcher.cancelAll()`) và xóa sạch saved backstack của các tab trong `StudyMindNavHost`.
- **Bảo vệ tác vụ AI dài & SSE Streaming**: `@AiRetrofit` dùng client riêng (`readTimeout = 240s`, `callTimeout = 300s`, `retryOnConnectionFailure = false`), tuyệt đối không auto-retry các thao tác sinh nội dung AI (`POST /messages`, `POST /summary`, sinh Quiz/Flashcards) để tránh trùng lặp.
- **Chính sách mạng (`network_security_config.xml`)**: Bản chính (`src/main/`) chặn hoàn toàn HTTP cleartext; chỉ bản Debug (`src/debug/`) cho phép HTTP cục bộ tới `10.0.2.2`, `127.0.0.1` và `localhost`.

---

## Yêu cầu môi trường

- **Android Studio** (hỗ trợ AGP `9.3.3` và Android SDK `36.1`)
- **JDK 21** (hoặc JDK 17+ tương thích Gradle `9.5.0`)
- **StudyMind Backend** đang chạy (xem [../backend/README.md](../backend/README.md))

---

## Hướng dẫn cấu hình & chạy ứng dụng

### 1. Cấu hình `API_BASE_URL` cho môi trường Debug

Mặc định bản Debug trỏ tới **`http://10.0.2.2:8080/api/v1/`** (phù hợp chạy ngay trên **Android Emulator** khi Backend chạy tại `localhost:8080` trên máy host).

Nếu chạy trên **điện thoại Android thật**:
- **Cách 1 (USB + `adb reverse` — khuyến nghị):**
  ```powershell
  adb reverse tcp:8080 tcp:8080
  ```
  Thêm dòng sau vào `frontend/local.properties`:
  ```properties
  STUDYMIND_DEBUG_BASE_URL=http://127.0.0.1:8080/api/v1/
  ```
- **Cách 2 (Wi-Fi LAN):**
  Thêm IP LAN máy chạy Backend vào `frontend/local.properties` (lưu ý mở domain/IP trong `app/src/debug/res/xml/network_security_config.xml` nếu dùng HTTP nội bộ).

> Không commit `local.properties` lên Git.

### 2. Chạy trên Android Studio

1. Khởi chạy Backend (`d:\StudyMind\backend`) cùng PostgreSQL, Qdrant và Ollama `bge-m3`.
2. Mở thư mục `frontend/` bằng **Android Studio** và chờ Gradle Sync hoàn tất.
3. Chọn thiết bị (Emulator hoặc điện thoại thật) → chọn Build Variant **`debug`** → bấm **Run (`Shift + F10`)**.

### 3. Build APK Debug bằng dòng lệnh

Thực hiện tại thư mục `frontend/`:

```powershell
# Windows (PowerShell)
.\gradlew.bat assembleDebug --no-daemon
```

```bash
# macOS / Linux
./gradlew assembleDebug --no-daemon
```

File APK đầu ra: `app/build/outputs/apk/debug/app-debug.apk`.

Cài đặt trực tiếp lên Emulator / thiết bị đang kết nối:

```powershell
adb install -r app\build\outputs\apk\debug\app-debug.apk
```

---

## Chạy kiểm thử

### 1. Toàn bộ Unit Test & MockWebServer (chạy offline)

```powershell
.\gradlew.bat testDebugUnitTest --no-daemon
```

- Gồm **77 bài kiểm thử offline** (Auth, Validation, Subjects, Documents PDF/PPTX/DOCX, PDF/Summary/Markdown/LaTeX, Chat/SSE, Active Learning Flashcards/Quiz, Notes/Bookmarks, Study Dashboard, Account) — 8 test `LiveBackend*` opt-in tự động bỏ qua khi không truyền `studymind.liveBackendUrl`.

### 2. Live Backend Integration Test (chạy với Backend thật)

Khi Backend đang chạy tại `http://127.0.0.1:8080`:

```powershell
# Kiểm thử Auth & Refresh Token Rotation
.\gradlew.bat testDebugUnitTest --tests "*LiveBackendAuthIntegrationTest" "-Dstudymind.liveBackendUrl=http://127.0.0.1:8080/api/v1/" --no-daemon

# Kiểm thử Môn học & Tài liệu
.\gradlew.bat testDebugUnitTest --tests "*LiveBackendStage3IntegrationTest" "-Dstudymind.liveBackendUrl=http://127.0.0.1:8080/api/v1/" --no-daemon

# Kiểm thử Đọc PDF & Tóm tắt AI
.\gradlew.bat testDebugUnitTest --tests "*LiveBackendStage4IntegrationTest" "-Dstudymind.liveBackendUrl=http://127.0.0.1:8080/api/v1/" --no-daemon

# Kiểm thử Hội thoại, RAG & Trích dẫn
.\gradlew.bat testDebugUnitTest --tests "*LiveBackendStage5IntegrationTest" "-Dstudymind.liveBackendUrl=http://127.0.0.1:8080/api/v1/" --no-daemon

# Kiểm thử Hồ sơ, Đổi mật khẩu & Đăng xuất
.\gradlew.bat testDebugUnitTest --tests "*LiveBackendStage6IntegrationTest" "-Dstudymind.liveBackendUrl=http://127.0.0.1:8080/api/v1/" --no-daemon
```

---

## Lưu ý trước khi đóng gói Release (Production)

Bản Debug đã sẵn sàng nghiệm thu và kiểm thử. Trước khi phát hành bản **Release** thực tế, cần cấu hình thêm trong `app/build.gradle.kts`:
1. Chốt `applicationId` chính thức (hiện đang là `com.example.studymind_frontend`).
2. Cung cấp HTTPS Production Base URL qua `STUDYMIND_RELEASE_BASE_URL`.
3. Cấu hình `signingConfig` với Release Keystore lưu ngoài Git.
4. Bật tối ưu R8 (`optimization { enable = true }`) — luật keep tại `app/src/main/keepRules/rules.keep` đã được nối sẵn trong `buildTypes.release` — đồng thời đồng bộ icon legacy `mipmap-*/ic_launcher*.webp` cho Android API 24–25.
