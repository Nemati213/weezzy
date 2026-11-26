package ru.itmo.nemat.weezzy.auth

import ru.itmo.nemat.weezzy.network.AppError
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AuthInputTest {

    @Test
    fun emailValidation() {
        assertNull(AuthInput.emailError("  student@itmo.ru "))
        assertNotNull(AuthInput.emailError(""))
        assertNotNull(AuthInput.emailError("student"))
        assertNotNull(AuthInput.emailError("student@itmo"))
        assertNotNull(AuthInput.emailError("a b@itmo.ru"))
    }

    @Test
    fun newPasswordLengthMatchesBackend() {
        assertNotNull(AuthInput.newPasswordError("1234567"))
        assertNull(AuthInput.newPasswordError("12345678"))
        assertNull(AuthInput.newPasswordError("x".repeat(72)))
        assertNotNull(AuthInput.newPasswordError("x".repeat(73)))
    }

    @Test
    fun extractsTokenFromLinkOrRawValue() {
        assertEquals(
            "abc-123_X",
            AuthInput.extractToken("http://localhost:3000/verify-email?token=abc-123_X"),
        )
        assertEquals(
            "a+b/c=",
            AuthInput.extractToken("https://weezzy.app/reset-password?token=a%2Bb%2Fc%3D&x=1"),
        )
        assertEquals("rawtoken", AuthInput.extractToken("  rawtoken \n"))
        assertNull(AuthInput.extractToken("   "))
        assertNull(AuthInput.extractToken("http://localhost:3000/verify-email?token="))
        assertNull(AuthInput.extractToken("x".repeat(513)))
    }

    @Test
    fun publicAuthPathsMatchRelativeAndAbsoluteForms() {
        assertTrue(AuthPaths.isPublic("api/auth/login"))
        assertTrue(AuthPaths.isPublic("/api/auth/login"))
        assertTrue(AuthPaths.isPublic("/prefix/api/auth/refresh"))
        assertFalse(AuthPaths.isPublic("api/auth/me"))
        assertFalse(AuthPaths.isPublic("/api/auth/logout"))
        assertFalse(AuthPaths.isPublic("/api/profiles/me"))
    }

    @Test
    fun recognisesBackendErrors() {
        assertTrue(AuthErrors.isEmailNotVerified(AppError.Http(403, "Email is not verified")))
        assertFalse(AuthErrors.isEmailNotVerified(AppError.Http(403, "Account is banned")))
        assertTrue(AuthErrors.isEmailAlreadyVerified(AppError.Http(400, "Email is already verified")))
        assertEquals("Неверный email или пароль", AuthErrors.login(AppError.Http(400, null)))
    }
}
