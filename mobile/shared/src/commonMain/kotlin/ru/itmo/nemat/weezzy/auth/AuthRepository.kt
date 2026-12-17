package ru.itmo.nemat.weezzy.auth

import io.ktor.client.HttpClient
import kotlinx.coroutines.CancellationException
import ru.itmo.nemat.weezzy.network.apiCall
import ru.itmo.nemat.weezzy.notification.push.PushRegistrar
import ru.itmo.nemat.weezzy.network.clearAuthTokens

class AuthRepository(
    private val api: AuthApi,
    private val sessionManager: SessionManager,
    private val client: HttpClient,
    private val pushRegistrar: PushRegistrar,
) {

    suspend fun login(email: String, password: String): Result<Unit> = apiCall {
        val response = api.login(LoginRequest(normalizeEmail(email), password))
        sessionManager.start(response)
        client.clearAuthTokens()
    }

    suspend fun register(email: String, password: String): Result<RegistrationResponse> =
        apiCall { api.register(RegisterRequest(normalizeEmail(email), password)) }

    suspend fun verifyEmail(token: String): Result<Unit> = apiCall { api.verifyEmail(token) }

    suspend fun resendVerification(email: String): Result<Unit> =
        apiCall { api.resendVerification(normalizeEmail(email)) }

    suspend fun forgotPassword(email: String): Result<Unit> =
        apiCall { api.forgotPassword(normalizeEmail(email)) }

    suspend fun resetPassword(token: String, newPassword: String): Result<Unit> =
        apiCall { api.resetPassword(token, newPassword) }

    suspend fun me(): Result<AuthUserResponse> = apiCall { api.me() }

    suspend fun logout() {
        val session = sessionManager.session()
        if (session != null) {
            pushRegistrar.unregister()
            try {
                api.logout(session.refreshToken)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
        sessionManager.end()
        client.clearAuthTokens()
    }

    private fun normalizeEmail(email: String) = email.trim()
}
