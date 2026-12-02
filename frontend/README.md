# StudyMind Frontend (Android)

Ứng dụng di động Android cho nền tảng học tập thông minh **StudyMind**, xây dựng bằng **Kotlin** và **Jetpack Compose (Material 3)** theo định hướng thiết kế **Calm Academic Workspace** (hỗ trợ đầy đủ **Light / Dark / System Mode**).

Ứng dụng tích hợp trực tiếp với **StudyMind Backend** (38 REST API) để quản lý giáo trình PDF theo môn học, đọc PDF nội bộ, tạo tóm tắt AI (`SHORT` / `DETAILED` / `KEY_POINTS`) và hỏi đáp RAG đơn/đa tài liệu kèm trích dẫn trang chính xác.

---

## Trạng thái dự án

> **Frontend đã hoàn thành 7/7 giai đoạn triển khai**: **10/10 màn hình (`S01`–`S10`)**, **8/8 Modal Bottom Sheet (`BS01`–`BS08`)**, **8/8 Dialog (`DG01`–`DG08`)**, **14/14 Shared Components**, ánh xạ đủ **38/38 REST API** của Backend, vượt qua **48/48 Unit Test offline**, **8/8 Live Backend Integration Test** và đã kiểm chứng trực tiếp trên **Android Emulator (`Pixel_10_Pro_XL`, API 37)**.

---

## Công nghệ sử dụng

| Thành phần | Công nghệ / Phiên bản |
| :--- | :--- |
| **Ngôn ngữ & Build** | Kotlin `2.2.10`, Android Gradle Plugin `9.3.3`, Gradle `9.5.0`, KSP `2.3.6` |
| **SDK** | `minSdk 24` (Android 7.0), `targetSdk 36`, `compileSdk 36.1` |
| **UI & Design System** | Jetpack Compose (`compose-bom:2026.02.01`), Material 3, Font `Be Vietnam Pro` & `JetBrains Mono` |
| **Kiến trúc** | MVVM + Repository Pattern + Package by Feature |
| **DI & Điều hướng** | Hilt `2.60.1`, Navigation Compose `2.9.0` (Type-safe Routes) |
| **Mạng & JSON** | Retrofit `2.11.0`, OkHttp `4.12.0`, Kotlinx Serialization `1.9.0` |
| **Bất đồng bộ & Phân trang** | Kotlin Coroutines `1.10.2`, StateFlow, Paging 3 (`3.3.6`) |
| **Lưu trữ & Bảo mật** | Preferences DataStore `1.1.7`, Android Keystore (`AES-256-GCM`), Android `PdfRenderer` |
| **Kiểm thử** | JUnit 4, `kotlinx-coroutines-test`, OkHttp `MockWebServer` |

---

## Kiến trúc mã nguồn

```text
app/src/main/java/com/example/studymind_frontend
├── MainActivity.kt                    # Edge-to-edge + đồng bộ màu thanh hệ thống theo ThemeMode
├── AppViewModel.kt                    # Theo dõi ThemeMode (DataStore) & SessionEvent toàn cục
├── StudyMindApplication.kt            # @HiltAndroidApp
├── core/
│   ├── common/                        # ApiErrorCode, AppError, AppResult, SafeApiCall, UiErrorMapper, DispatcherProvider
│   ├── config/                        # AppConfig (Base URL, timeout AI/default, giới hạn 20MB / 10 docs / 2000 ký tự)
│   ├── di/                            # CoroutineModule, NetworkModule (@DefaultRetrofit / @AiRetrofit / @RefreshRetrofit), StorageModule
│   ├── network/                       # ApiResponseDto, AuthInterceptor, AuthRefreshApi, PublicEndpoints, TokenAuthenticator
│   ├── security/                      # KeystoreCryptoManager (AES-256-GCM), TokenStorage, SessionManager
│   └── storage/                       # PdfCacheManager (account-scoped + LRU), ThemePreferences (DataStore)
├── feature/
│   ├── auth/                          # S01 Splash, S02 Login, S03 Register, AuthApi, UserApi, AuthRepository, AuthValidation
│   ├── subject/                       # S05 Subjects, DG03/DG04, SubjectApi, SubjectPagingSource, SubjectRepository
│   ├── document/                      # S04 Library, S06 DocumentDetail (PDF/Summary/Chats), BS01–BS04, DG01/DG02/DG05, PdfPageRenderer, PdfDeviceSaver
│   ├── chat/                          # S07 Conversations, S08 ChatRoom, BS05–BS07, DG06/DG07, ChatApi/ChatAiApi, ChatRepository
│   └── account/                       # S09 Account, S10 ChangePassword, BS08 EditProfile, DG08 Logout
└── ui/
    ├── components/                    # 14 Shared Components (StudyMindTopBar, MarkdownReader, DocumentCard, ChatMessageBubble, PasswordStrengthChecklist, ...)
    ├── navigation/                    # StudyMindRoute (Type-safe), StudyMindNavHost, MainShellBottomBar (3 tab)
    └── theme/                         # Color, Type, Shape, Spacing, Theme (Calm Academic Workspace Light/Dark/System)
```

---

## Danh mục màn hình và chức năng chính

### 10 Màn hình chính (`S01`–`S10`)

| Mã | Màn hình | Chức năng chính |
| :-: | :--- | :--- |
| `S01` | **Splash** | Tự động kiểm tra token cục bộ và khôi phục phiên qua `GET /users/me` (tự động refresh nếu Access Token hết hạn). |
| `S02` | **Đăng nhập** | Xác thực `POST /auth/login`, hỗ trợ điền sẵn email từ `S03`, xóa backstack sau đăng nhập. |
| `S03` | **Đăng ký** | Đăng ký tài khoản `POST /auth/register`, `PasswordStrengthChecklist` 5 tiêu chí theo thời gian thực. |
| `S04` | **Thư viện** *(Tab 1)* | Tìm kiếm (debounce 350ms), lọc theo môn học & trạng thái, sắp xếp, Paging 3, upload PDF qua Android SAF (`BS01`), polling trạng thái an toàn theo Lifecycle. |
| `S05` | **Quản lý Môn học** | Tạo/sửa/xóa môn học (`DG03`/`DG04`), chạm thẻ để lọc nhanh tài liệu tại `S04`. |
| `S06` | **Chi tiết Tài liệu** | 3 tab: **Đọc PDF** (`PdfRenderer`, zoom, nhảy trang, tải xuống), **Tóm tắt AI** (`SHORT`/`DETAILED`/`KEY_POINTS`, `MarkdownReader`, tạo lại, `DG05`), **Hội thoại** liên quan. |
| `S07` | **Hội thoại** *(Tab 2)* | Danh sách phiên hỏi đáp RAG phân trang, tìm kiếm, sắp xếp, đổi tên (`DG06`), xóa (`DG07`), tạo mới (`BS05`). |
| `S08` | **Phòng Chat RAG** | Context Bar quản lý `1..10` tài liệu `READY` (`BS06`), lịch sử phân trang mới nhất trước (`sort=messageOrder,desc`), Optimistic UI, `AsyncThinkingBubble`, `CitationChipStrip` → `BS07` nhảy đúng trang PDF trên `S06` và bấm Back giữ nguyên vị trí cuộn, `Regenerate` tin nhắn AI cuối cùng. |
| `S09` | **Tài khoản** *(Tab 3)* | Avatar chữ cái đầu, chỉnh sửa họ tên (`BS08`), chuyển nhanh giao diện **Hệ thống / Sáng / Tối**, điều hướng `S10`, đăng xuất (`DG08`). |
| `S10` | **Đổi mật khẩu** | Đổi mật khẩu `POST /auth/change-password`, tái sử dụng `PasswordStrengthChecklist`, thu hồi phiên và xóa toàn bộ backstack về `S02`. |

---

## Bảo mật và cơ chế ổn định

- **Lưu trữ token an toàn**: Access Token và Refresh Token được mã hóa **AES-256-GCM** qua Android Keystore trước khi lưu vào Preferences DataStore; đã loại trừ khỏi Android Auto Backup (`allowBackup="false"`, `backup_rules.xml`, `data_extraction_rules.xml`).
- **Refresh Token Rotation chống race condition**: `TokenAuthenticator` tuần tự hóa các lỗi `401` đồng thời qua `Mutex` (chỉ gửi 1 request `POST /auth/refresh`), giới hạn số lần thử lại và không xóa phiên khi chỉ mất mạng tạm thời.
- **Dọn phiên triệt để**: Khi đăng xuất (`DG08`), đổi mật khẩu (`S10`) hoặc đổi tài khoản, `SessionManager` đồng thời xóa token, xóa toàn bộ `PdfCacheManager`, hủy các HTTP call đang chạy (`OkHttpClient.dispatcher.cancelAll()`) và xóa sạch saved backstack của các tab trong `StudyMindNavHost`. Đăng xuất cục bộ luôn hoàn tất kể cả khi máy chủ không phản hồi.
- **Bảo vệ tác vụ AI dài**: `@AiRetrofit` dùng client riêng (`readTimeout = 240s`, `callTimeout = 300s`, `retryOnConnectionFailure = false`), tuyệt đối không auto-retry `POST /messages` hay `POST /summary` khi timeout mà tự đối chiếu trạng thái đã lưu trên server trước.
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

File APK đầu ra: `app/build/outputs/apk/debug/app-debug.apk`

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

- Kết quả chuẩn: **48 PASS, 0 FAIL** (8 test `LiveBackend*` opt-in tự động bỏ qua khi không truyền `studymind.liveBackendUrl`).

### 2. Live Backend Integration Test (chạy với Backend thật)

Khi Backend đang chạy tại `http://127.0.0.1:8080`:

```powershell
# Kiểm thử Auth & Refresh Token Rotation (Giai đoạn 2)
.\gradlew.bat testDebugUnitTest --tests "*LiveBackendAuthIntegrationTest" "-Dstudymind.liveBackendUrl=http://127.0.0.1:8080/api/v1/" --no-daemon

# Kiểm thử Môn học & Tài liệu (Giai đoạn 3)
.\gradlew.bat testDebugUnitTest --tests "*LiveBackendStage3IntegrationTest" "-Dstudymind.liveBackendUrl=http://127.0.0.1:8080/api/v1/" --no-daemon

# Kiểm thử Đọc PDF & Tóm tắt AI (Giai đoạn 4)
.\gradlew.bat testDebugUnitTest --tests "*LiveBackendStage4IntegrationTest" "-Dstudymind.liveBackendUrl=http://127.0.0.1:8080/api/v1/" --no-daemon

# Kiểm thử Hội thoại, RAG & Trích dẫn (Giai đoạn 5)
.\gradlew.bat testDebugUnitTest --tests "*LiveBackendStage5IntegrationTest" "-Dstudymind.liveBackendUrl=http://127.0.0.1:8080/api/v1/" --no-daemon

# Kiểm thử Hồ sơ, Đổi mật khẩu & Đăng xuất (Giai đoạn 6)
.\gradlew.bat testDebugUnitTest --tests "*LiveBackendStage6IntegrationTest" "-Dstudymind.liveBackendUrl=http://127.0.0.1:8080/api/v1/" --no-daemon
```

---

## Lưu ý trước khi đóng gói Release (Production)

Bản Debug đã sẵn sàng nghiệm thu và kiểm thử. Trước khi phát hành bản **Release** thực tế, cần cấu hình thêm trong `app/build.gradle.kts`:
1. Chốt `applicationId` chính thức (hiện đang là `com.example.studymind_frontend`).
2. Cung cấp HTTPS Production Base URL qua `STUDYMIND_RELEASE_BASE_URL`.
3. Cấu hình `signingConfig` với Release Keystore lưu ngoài Git.
4. Bật tối ưu R8 (`optimization { enable = true }`) sử dụng luật keep đã chuẩn bị tại `app/src/main/keepRules/rules.keep`, đồng thời đồng bộ icon legacy `mipmap-*/ic_launcher*.webp` cho Android API 24–25.
