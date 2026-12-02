package com.example.studymind_frontend.feature.auth.domain.validation

/**
 * Client-side validation mirroring StudyMind Backend constraints:
 * - RegisterRequest (fullName 2..150, email <= 255, PasswordPolicy)
 * - LoginRequest (email <= 255, password <= 72)
 */
data class PasswordCriteriaState(
    val hasValidLength: Boolean,
    val hasUppercase: Boolean,
    val hasLowercase: Boolean,
    val hasDigit: Boolean,
    val hasSpecialAndNoWhitespace: Boolean
) {
    val isAllSatisfied: Boolean
        get() = hasValidLength &&
            hasUppercase &&
            hasLowercase &&
            hasDigit &&
            hasSpecialAndNoWhitespace
}

object AuthValidation {
    const val FULL_NAME_MIN_LENGTH = 2
    const val FULL_NAME_MAX_LENGTH = 150
    const val EMAIL_MAX_LENGTH = 255
    const val PASSWORD_MIN_LENGTH = 8
    const val PASSWORD_MAX_LENGTH = 72

    // Practical RFC-compatible email pattern matching Jakarta @Email expectations without Android framework dependency
    private val EMAIL_REGEX = Regex("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")

    fun evaluatePassword(password: String): PasswordCriteriaState {
        val hasValidLength = password.length in PASSWORD_MIN_LENGTH..PASSWORD_MAX_LENGTH
        val hasUppercase = password.any { it in 'A'..'Z' }
        val hasLowercase = password.any { it in 'a'..'z' }
        val hasDigit = password.any { it in '0'..'9' }
        val hasNoWhitespace = password.none { it.isWhitespace() }
        val hasSpecial = password.any { ch ->
            ch !in 'A'..'Z' && ch !in 'a'..'z' && ch !in '0'..'9' && !ch.isWhitespace()
        }
        return PasswordCriteriaState(
            hasValidLength = hasValidLength,
            hasUppercase = hasUppercase,
            hasLowercase = hasLowercase,
            hasDigit = hasDigit,
            hasSpecialAndNoWhitespace = hasSpecial && hasNoWhitespace
        )
    }

    fun validateFullName(raw: String): String? {
        val trimmed = raw.trim()
        return when {
            trimmed.isEmpty() -> "Vui lòng nhập họ và tên."
            trimmed.length < FULL_NAME_MIN_LENGTH -> "Họ và tên phải có ít nhất $FULL_NAME_MIN_LENGTH ký tự."
            trimmed.length > FULL_NAME_MAX_LENGTH -> "Họ và tên không được vượt quá $FULL_NAME_MAX_LENGTH ký tự."
            else -> null
        }
    }

    fun validateEmail(raw: String): String? {
        val trimmed = raw.trim()
        return when {
            trimmed.isEmpty() -> "Vui lòng nhập địa chỉ email."
            trimmed.length > EMAIL_MAX_LENGTH -> "Email không được vượt quá $EMAIL_MAX_LENGTH ký tự."
            !EMAIL_REGEX.matches(trimmed) -> "Địa chỉ email không hợp lệ."
            else -> null
        }
    }

    fun validateLoginPassword(password: String): String? = when {
        password.isBlank() -> "Vui lòng nhập mật khẩu."
        password.length > PASSWORD_MAX_LENGTH -> "Mật khẩu không được vượt quá $PASSWORD_MAX_LENGTH ký tự."
        else -> null
    }

    fun validateRegisterPassword(password: String): String? {
        if (password.isBlank()) return "Vui lòng nhập mật khẩu."
        val criteria = evaluatePassword(password)
        return when {
            password.any { it.isWhitespace() } -> "Mật khẩu không được chứa khoảng trắng."
            !criteria.hasValidLength -> "Mật khẩu phải từ $PASSWORD_MIN_LENGTH đến $PASSWORD_MAX_LENGTH ký tự."
            !criteria.isAllSatisfied -> "Mật khẩu chưa đáp ứng đủ 5 tiêu chí bảo mật bên dưới."
            else -> null
        }
    }

    fun validateCurrentPassword(password: String): String? = when {
        password.isBlank() -> "Vui lòng nhập mật khẩu hiện tại."
        password.length > PASSWORD_MAX_LENGTH -> "Mật khẩu hiện tại không được vượt quá $PASSWORD_MAX_LENGTH ký tự."
        else -> null
    }

    fun validateNewPassword(newPassword: String, currentPassword: String): String? {
        val policyError = validateRegisterPassword(newPassword)
        if (policyError != null) return policyError
        if (currentPassword.isNotBlank() && newPassword == currentPassword) {
            return "Mật khẩu mới phải khác mật khẩu hiện tại."
        }
        return null
    }

    fun validateConfirmPassword(newPassword: String, confirmPassword: String): String? = when {
        confirmPassword.isBlank() -> "Vui lòng xác nhận mật khẩu mới."
        confirmPassword != newPassword -> "Mật khẩu xác nhận không khớp."
        else -> null
    }
}
