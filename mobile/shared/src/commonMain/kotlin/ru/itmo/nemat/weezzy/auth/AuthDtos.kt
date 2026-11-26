package ru.itmo.nemat.weezzy.auth

import kotlinx.serialization.Serializable

@Serializable
data class LoginRequest(val email: String, val password: String)

@Serializable
data class RegisterRequest(val email: String, val password: String)

@Serializable
data class RefreshTokenRequest(val refreshToken: String)

@Serializable
data class VerifyEmailRequest(val token: String)

@Serializable
data class ResendEmailVerificationRequest(val email: String)

@Serializable
data class ForgotPasswordRequest(val email: String)

@Serializable
data class ResetPasswordRequest(val token: String, val newPassword: String)

@Serializable
data class RegistrationResponse(val email: String, val verificationRequired: Boolean)

@Serializable
data class AuthUserResponse(
    val id: String,
    val email: String,
    val role: String,
    val createdAt: String? = null,
)

@Serializable
data class AuthTokenResponse(
    val accessToken: String,
    val refreshToken: String,
    val tokenType: String = "Bearer",
    val expiresIn: Long,
    val refreshTokenExpiresAt: String? = null,
    val user: AuthUserResponse,
)
