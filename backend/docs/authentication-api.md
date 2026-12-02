# Authentication & User API Specification

Base URL: `/api/v1`  
Content-Type: `application/json`  
Cơ chế xác thực: **Stateless JWT Access Token (HS256, 15 phút)** + **Opaque Refresh Token Rotation (32 byte `SecureRandom`, SHA-256 hash lưu PostgreSQL, 7 ngày)**.

---

## 1. Tổng quan 7 Endpoint

| Method | Endpoint | Xác thực | Status thành công | Chức năng |
| --- | --- | --- | :---: | --- |
| `POST` | `/api/v1/auth/register` | Public | `201 Created` | Đăng ký tài khoản mới (`ROLE_USER`) |
| `POST` | `/api/v1/auth/login` | Public | `200 OK` | Đăng nhập và cấp Access + Refresh Token |
| `POST` | `/api/v1/auth/refresh` | Public *(Refresh Token)* | `200 OK` | Xoay vòng Refresh Token & cấp Access Token mới |
| `POST` | `/api/v1/auth/logout` | Public *(Refresh Token)* | `204 No Content` | Thu hồi phiên đăng nhập hiện tại (idempotent) |
| `GET` | `/api/v1/users/me` | Bearer JWT | `200 OK` | Lấy thông tin cá nhân của người dùng hiện tại |
| `PATCH` | `/api/v1/users/me` | Bearer JWT | `200 OK` | Cập nhật từng phần thông tin hồ sơ |
| `POST` | `/api/v1/auth/change-password` | Bearer JWT | `204 No Content` | Đổi mật khẩu và thu hồi toàn bộ Refresh Token |

---

## 2. Định dạng phản hồi chuẩn

### Thành công (`200 OK`, `201 Created`)
```json
{
  "success": true,
  "message": "...",
  "data": {},
  "timestamp": "2026-12-01T03:00:00Z"
}
```

### Lỗi (`400`, `401`, `403`, `404`, `409`, `500`)
```json
{
  "success": false,
  "code": "COMMON_400_VALIDATION",
  "message": "Validation failed",
  "status": 400,
  "path": "/api/v1/auth/register",
  "timestamp": "2026-12-01T03:00:00Z",
  "fieldErrors": {
    "password": "Password must be 8-72 characters with at least one uppercase letter, lowercase letter, digit, special character, and no whitespace"
  }
}
```

---

## 3. Chi tiết từng Endpoint

### 3.1. Đăng ký tài khoản — `POST /api/v1/auth/register`
- **Xác thực:** Không yêu cầu.
- **Headers:** `Content-Type: application/json`
- **Quy tắc:**
  - `fullName`: bắt buộc, 2–150 ký tự (tự `trim()`).
  - `email`: bắt buộc, định dạng email hợp lệ, <= 255 ký tự, chuẩn hóa `trim().lowercase()`.
  - `password`: 8–72 ký tự, chứa ít nhất 1 chữ hoa, 1 chữ thường, 1 chữ số, 1 ký tự đặc biệt, không khoảng trắng.
  - Quyền mặc định luôn là `USER`, không nhận `role` hay `isActive` từ client, không tự động đăng nhập.
- **Request Body:**
```json
{
  "fullName": "Nguyen Van A",
  "email": "alice@studymind.dev",
  "password": "StrongPass@123"
}
```
- **Response `201 Created`:**
```json
{
  "success": true,
  "message": "User registered successfully",
  "data": {
    "id": "550e8400-e29b-41d4-a716-446655440000",
    "fullName": "Nguyen Van A",
    "email": "alice@studymind.dev",
    "role": "USER",
    "isActive": true,
    "createdAt": "2026-12-01T03:00:00Z",
    "updatedAt": "2026-12-01T03:00:00Z"
  },
  "timestamp": "2026-12-01T03:00:00Z"
}
```
- **Mã lỗi:** `400 Bad Request` (`COMMON_400_VALIDATION`), `409 Conflict` (`USER_409`).

---

### 3.2. Đăng nhập — `POST /api/v1/auth/login`
- **Xác thực:** Không yêu cầu.
- **Headers:** `Content-Type: application/json`
- **Request Body:**
```json
{
  "email": "alice@studymind.dev",
  "password": "StrongPass@123"
}
```
- **Response `200 OK`:**
```json
{
  "success": true,
  "message": "Login successful",
  "data": {
    "accessToken": "<jwt-access-token>",
    "refreshToken": "<opaque-url-safe-refresh-token>",
    "tokenType": "Bearer",
    "expiresIn": 900
  },
  "timestamp": "2026-12-01T03:00:00Z"
}
```
- **Mã lỗi:** `400 Bad Request` (`COMMON_400_VALIDATION`), `401 Unauthorized` (`AUTH_401_CREDENTIALS` thông báo chung `"Invalid email or password"` hoặc `AUTH_401_ACCOUNT_INACTIVE`).

---

### 3.3. Làm mới token (Rotation) — `POST /api/v1/auth/refresh`
- **Xác thực:** Không yêu cầu Access Token; xác thực bằng `refreshToken`.
- **Headers:** `Content-Type: application/json`
- **Cơ chế an toàn đồng thời:** Thu hồi token cũ bằng câu lệnh `UPDATE ... WHERE token_hash = :hash AND revoked_at IS NULL AND expires_at > :now` nguyên tử kết hợp tạo token mới trong cùng transaction. Nếu 2 request đồng thời gửi cùng 1 Refresh Token, chỉ duy nhất 1 request thành công (`200`), request còn lại nhận `401`.
- **Request Body:**
```json
{
  "refreshToken": "<opaque-url-safe-refresh-token>"
}
```
- **Response `200 OK`:** Cùng cấu trúc `AuthResponse` như Login API (cả `accessToken` và `refreshToken` đều mới; token cũ bị thu hồi vĩnh viễn).
- **Mã lỗi:** `400 Bad Request`, `401 Unauthorized` (`AUTH_401_TOKEN_INVALID`, `AUTH_401_ACCOUNT_INACTIVE`).

---

### 3.4. Đăng xuất — `POST /api/v1/auth/logout`
- **Xác thực:** Không bắt buộc Access Token; xác định phiên bằng `refreshToken`.
- **Headers:** `Content-Type: application/json`
- **Hành vi:** Chỉ thu hồi Refresh Token của phiên hiện tại, không ảnh hưởng các thiết bị/phiên khác, idempotent (không tiết lộ token có tồn tại hay không).
- **Request Body:**
```json
{
  "refreshToken": "<opaque-url-safe-refresh-token>"
}
```
- **Response:** `204 No Content` (body rỗng).
- **Mã lỗi:** `400 Bad Request` (nếu `refreshToken` rỗng/thiếu).

---

### 3.5. Lấy thông tin cá nhân — `GET /api/v1/users/me`
- **Xác thực:** Bắt buộc `Authorization: Bearer <accessToken>`.
- **Hành vi:** Lấy danh tính trực tiếp từ JWT `sub` (`SecurityUser` đã xác minh trạng thái `isActive` từ PostgreSQL), không nhận `userId` từ client.
- **Response `200 OK`:** Trả về `ApiResponse<UserResponse>` (không có `password` / `passwordHash`).
- **Mã lỗi:** `401 Unauthorized`, `404 Not Found` (`USER_404`).

---

### 3.6. Cập nhật thông tin cá nhân — `PATCH /api/v1/users/me`
- **Xác thực:** Bắt buộc `Authorization: Bearer <accessToken>`.
- **Headers:** `Content-Type: application/json`
- **Ngữ nghĩa PATCH:** Chỉ cập nhật trường được gửi lên (`fullName`); nếu `fullName` là `null` hoặc không gửi, giữ nguyên giá trị hiện tại. Không cho phép cập nhật `id`, `email`, `password`, `role`, `isActive`, `createdAt`.
- **Request Body:**
```json
{
  "fullName": "Nguyen Van B"
}
```
- **Response `200 OK`:** Trả về `ApiResponse<UserResponse>` sau khi cập nhật.
- **Mã lỗi:** `400 Bad Request`, `401 Unauthorized`, `404 Not Found`.

---

### 3.7. Đổi mật khẩu — `POST /api/v1/auth/change-password`
- **Xác thực:** Bắt buộc `Authorization: Bearer <accessToken>`.
- **Headers:** `Content-Type: application/json`
- **Hành vi:** Kiểm tra `currentPassword` bằng BCrypt, kiểm tra `newPassword` theo chính sách mật khẩu và khác mật khẩu cũ, cập nhật mật khẩu và **thu hồi toàn bộ Refresh Token của người dùng trên mọi thiết bị** trong cùng một transaction.
- **Request Body:**
```json
{
  "currentPassword": "StrongPass@123",
  "newPassword": "NewStrongPass@456"
}
```
- **Response:** `204 No Content` (body rỗng).
- **Mã lỗi:** `400 Bad Request` (`AUTH_400_CURRENT_PASSWORD`, `AUTH_400_PASSWORD_SAME`, `COMMON_400_VALIDATION`), `401 Unauthorized`, `404 Not Found`.

---

## 4. Luồng hoạt động & Hướng dẫn tích hợp Android (Jetpack Compose / MVVM)

1. **Lưu trữ token an toàn:** Lưu `accessToken` và `refreshToken` bằng `EncryptedSharedPreferences` / Android Keystore (không lưu plain SharedPreferences hay in ra Logcat).
2. **Gửi request được bảo vệ:** Gắn header `Authorization: Bearer <accessToken>` bằng OkHttp `Interceptor`.
3. **Tự động làm mới khi nhận `401`:** Dùng OkHttp `Authenticator` (đồng bộ hóa bằng mutex/lock để tránh nhiều API call song song cùng gọi `/api/v1/auth/refresh` với một token):
   - Gọi `POST /api/v1/auth/refresh` với `refreshToken` hiện tại.
   - Nếu `200 OK`: lưu cặp `accessToken` + `refreshToken` mới rồi retry request ban đầu.
   - Nếu `401 Unauthorized`: xóa sạch token cục bộ và điều hướng về màn hình Login.
4. **Đăng xuất (`Logout`):** Gọi `POST /api/v1/auth/logout` với `refreshToken` hiện tại, sau đó luôn xóa sạch `accessToken` và `refreshToken` trên thiết bị.
5. **Đổi mật khẩu (`Change Password`):** Sau khi nhận `204 No Content`, client xóa sạch token cục bộ và yêu cầu người dùng đăng nhập lại bằng mật khẩu mới.

---

## 5. Giới hạn của mô hình JWT Stateless

- Dự án không sử dụng Redis hay Access Token blacklist.
- Sau khi `logout` hoặc `change-password`, **Refresh Token bị thu hồi ngay lập tức** trong PostgreSQL nên phiên không thể gia hạn tiếp; tuy nhiên **Access Token đã phát hành vẫn có thể hợp lệ cho đến khi hết hạn** (tối đa **15 phút**, cộng tối đa 30 giây clock skew).
- Nếu tài khoản bị vô hiệu hóa (`is_active = false`) trong PostgreSQL, `JwtAuthenticationConverter` sẽ từ chối ngay cả Access Token còn hạn với HTTP `401` vì mỗi request đều kiểm tra trạng thái tài khoản hiện hành trong DB.
