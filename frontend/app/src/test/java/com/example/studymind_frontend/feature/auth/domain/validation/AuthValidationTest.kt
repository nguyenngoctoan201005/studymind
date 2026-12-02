package com.example.studymind_frontend.feature.auth.domain.validation

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AuthValidationTest {

    @Test
    fun `password criteria matches backend PasswordPolicy rules`() {
        val valid = AuthValidation.evaluatePassword("StrongPass@123")
        assertTrue(valid.isAllSatisfied)
        assertNull(AuthValidation.validateRegisterPassword("StrongPass@123"))

        val withSpace = AuthValidation.evaluatePassword("Strong Pass@123")
        assertFalse(withSpace.hasSpecialAndNoWhitespace)
        assertFalse(withSpace.isAllSatisfied)
        assertNotNull(AuthValidation.validateRegisterPassword("Strong Pass@123"))

        val missingSpecial = AuthValidation.evaluatePassword("StrongPass123")
        assertFalse(missingSpecial.hasSpecialAndNoWhitespace)
        assertTrue(missingSpecial.hasUppercase)
        assertTrue(missingSpecial.hasLowercase)
        assertTrue(missingSpecial.hasDigit)
        assertTrue(missingSpecial.hasValidLength)

        val tooShort = AuthValidation.evaluatePassword("Aa1@567")
        assertFalse(tooShort.hasValidLength)
        assertFalse(tooShort.isAllSatisfied)

        val tooLong = AuthValidation.evaluatePassword("Aa1@" + "x".repeat(69))
        assertFalse(tooLong.hasValidLength)
        assertFalse(tooLong.isAllSatisfied)
    }

    @Test
    fun `fullName validation enforces trimmed 2 to 150 length`() {
        assertNotNull(AuthValidation.validateFullName("   "))
        assertNotNull(AuthValidation.validateFullName(" A "))
        assertNull(AuthValidation.validateFullName(" An "))
        assertNull(AuthValidation.validateFullName("A".repeat(150)))
        assertNotNull(AuthValidation.validateFullName("A".repeat(151)))
    }

    @Test
    fun `email validation enforces format and max 255 length`() {
        assertNotNull(AuthValidation.validateEmail(""))
        assertNotNull(AuthValidation.validateEmail("not-an-email"))
        assertNull(AuthValidation.validateEmail("  alice@studymind.dev  "))
        assertNotNull(AuthValidation.validateEmail("a".repeat(245) + "@example.com"))
    }
}
