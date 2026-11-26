package ru.itmo.nemat.weezzy.network

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.ClientRequestException
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.auth.Auth
import io.ktor.client.plugins.auth.authProviders
import io.ktor.client.plugins.auth.providers.BearerAuthProvider
import io.ktor.client.plugins.auth.providers.BearerTokens
import io.ktor.client.plugins.auth.providers.RefreshTokensParams
import io.ktor.client.plugins.auth.providers.bearer
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.encodedPath
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json
import ru.itmo.nemat.weezzy.auth.AuthPaths
import ru.itmo.nemat.weezzy.auth.AuthTokenResponse
import ru.itmo.nemat.weezzy.auth.RefreshTokenRequest
import ru.itmo.nemat.weezzy.auth.SessionManager

val WeezzyJson = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
}

fun createHttpClient(
    engine: HttpClientEngine,
    config: ApiConfig,
    sessionManager: SessionManager,
): HttpClient = HttpClient(engine) {
    expectSuccess = true
    install(ContentNegotiation) {
        json(WeezzyJson)
    }
    install(HttpTimeout) {
        requestTimeoutMillis = 15_000
        connectTimeoutMillis = 10_000
    }
    install(Auth) {
        bearer {
            loadTokens {
                sessionManager.session()?.let { BearerTokens(it.accessToken, it.refreshToken) }
            }
            refreshTokens { refreshSession(sessionManager) }
            sendWithoutRequest { request -> !AuthPaths.isPublic(request.url.encodedPath) }
        }
    }
    defaultRequest {
        url(config.baseUrl.trimEnd('/') + "/")
        contentType(ContentType.Application.Json)
    }
}

suspend fun HttpClient.clearAuthTokens() {
    authProviders.filterIsInstance<BearerAuthProvider>().forEach { it.clearToken() }
}

private suspend fun RefreshTokensParams.refreshSession(
    sessionManager: SessionManager,
): BearerTokens? {
    val usedRefreshToken = oldTokens?.refreshToken ?: return null
    val response = try {
        client.post(AuthPaths.REFRESH) {
            markAsRefreshTokenRequest()
            setBody(RefreshTokenRequest(usedRefreshToken))
        }.body<AuthTokenResponse>()
    } catch (e: ClientRequestException) {
        if (e.response.status == HttpStatusCode.Unauthorized) {
            sessionManager.expire(usedRefreshToken)
            return null
        }
        throw e
    }
    if (!sessionManager.replaceTokens(usedRefreshToken, response)) return null
    return BearerTokens(response.accessToken, response.refreshToken)
}
