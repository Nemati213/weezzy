package ru.itmo.nemat.weezzy.auth

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody

object AuthPaths {
    const val REGISTER = "api/auth/register"
    const val LOGIN = "api/auth/login"
    const val REFRESH = "api/auth/refresh"
    const val VERIFY_EMAIL = "api/auth/email/verify"
    const val RESEND_VERIFICATION = "api/auth/email/resend"
    const val FORGOT_PASSWORD = "api/auth/password/forgot"
    const val RESET_PASSWORD = "api/auth/password/reset"
    const val LOGOUT = "api/auth/logout"
    const val ME = "api/auth/me"

    private val public = listOf(
        REGISTER, LOGIN, REFRESH, VERIFY_EMAIL,
        RESEND_VERIFICATION, FORGOT_PASSWORD, RESET_PASSWORD,
    )

    fun isPublic(encodedPath: String): Boolean {
        val path = "/" + encodedPath.trimStart('/')
        return public.any { path.endsWith("/$it") }
    }
}

class AuthApi(private val client: HttpClient) {

    suspend fun register(request: RegisterRequest): RegistrationResponse =
        client.post(AuthPaths.REGISTER) { setBody(request) }.body()

    suspend fun login(request: LoginRequest): AuthTokenResponse =
        client.post(AuthPaths.LOGIN) { setBody(request) }.body()

    suspend fun verifyEmail(token: String) {
        client.post(AuthPaths.VERIFY_EMAIL) { setBody(VerifyEmailRequest(token)) }
    }

    suspend fun resendVerification(email: String) {
        client.post(AuthPaths.RESEND_VERIFICATION) {
            setBody(ResendEmailVerificationRequest(email))
        }
    }

    suspend fun forgotPassword(email: String) {
        client.post(AuthPaths.FORGOT_PASSWORD) { setBody(ForgotPasswordRequest(email)) }
    }

    suspend fun resetPassword(token: String, newPassword: String) {
        client.post(AuthPaths.RESET_PASSWORD) {
            setBody(ResetPasswordRequest(token, newPassword))
        }
    }

    suspend fun logout(refreshToken: String) {
        client.post(AuthPaths.LOGOUT) { setBody(RefreshTokenRequest(refreshToken)) }
    }

    suspend fun me(): AuthUserResponse = client.get(AuthPaths.ME).body()
}
