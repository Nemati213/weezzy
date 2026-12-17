package ru.itmo.nemat.weezzy.auth

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException
import ru.itmo.nemat.weezzy.FakePushTokenProvider
import ru.itmo.nemat.weezzy.InMemoryTokenStorage
import ru.itmo.nemat.weezzy.network.ApiConfig
import ru.itmo.nemat.weezzy.network.AppError
import ru.itmo.nemat.weezzy.network.createHttpClient
import ru.itmo.nemat.weezzy.notification.push.PushDeviceApi
import ru.itmo.nemat.weezzy.notification.push.PushDeviceRepository
import ru.itmo.nemat.weezzy.notification.push.PushRegistrar
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AuthSessionTest {

    private class Backend {
        var validAccessToken = "a1"
        var refreshResult: (String) -> Pair<String, String>? = { null }
        var refreshFailsWithIo = false
        val refreshCalls = mutableListOf<String>()
        val requests = mutableListOf<HttpRequestData>()

        suspend fun MockRequestHandleScope.handle(request: HttpRequestData): HttpResponseData {
            requests += request
            val path = request.url.encodedPath
            val body = request.body.toByteArray().decodeToString()
            return when {
                path.endsWith("/api/auth/refresh") -> {
                    if (refreshFailsWithIo) throw IOException("offline")
                    val used = body.substringAfter("\"refreshToken\":\"").substringBefore('"')
                    refreshCalls += used
                    val next = refreshResult(used)
                        ?: return error(HttpStatusCode.Unauthorized, "Refresh token is invalid")
                    validAccessToken = next.first
                    json(tokens(next.first, next.second))
                }
                path.endsWith("/api/auth/login") -> json(tokens("a3", "r3"))
                path.endsWith("/api/auth/logout") -> respond("", HttpStatusCode.NoContent)
                path.endsWith("/api/auth/me") -> {
                    if (request.headers[HttpHeaders.Authorization] == "Bearer $validAccessToken") {
                        json(USER_JSON)
                    } else {
                        error(HttpStatusCode.Unauthorized, "Unauthorized")
                    }
                }
                else -> error(HttpStatusCode.NotFound, "Not found")
            }
        }

        private fun MockRequestHandleScope.json(content: String) = respond(
            content,
            HttpStatusCode.OK,
            headersOf(HttpHeaders.ContentType, "application/json"),
        )

        private fun MockRequestHandleScope.error(status: HttpStatusCode, message: String) =
            respond(
                """{"status":${status.value},"error":"${status.description}","message":"$message"}""",
                status,
                headersOf(HttpHeaders.ContentType, "application/json"),
            )
    }

    private class Fixture(initial: StoredSession?) {
        val backend = Backend()
        val storage = InMemoryTokenStorage(initial)
        val sessionManager = SessionManager(storage)
        val client = createHttpClient(
            MockEngine { request -> with(backend) { handle(request) } },
            ApiConfig("http://test"),
            sessionManager,
        )
        val repository = AuthRepository(
            AuthApi(client),
            sessionManager,
            client,
            PushRegistrar(
                sessionManager,
                PushDeviceRepository(PushDeviceApi(client)),
                FakePushTokenProvider(null),
            ),
        )
    }

    @Test
    fun expiredAccessTokenIsRefreshedAndRotated() = runTest {
        val fixture = Fixture(session("a1-old", "r1"))
        fixture.backend.refreshResult = { if (it == "r1") "a2" to "r2" else null }

        val me = fixture.repository.me().getOrThrow()

        assertEquals(USER_EMAIL, me.email)
        assertEquals(listOf("r1"), fixture.backend.refreshCalls)
        assertEquals("a2", fixture.storage.stored?.accessToken)
        assertEquals("r2", fixture.storage.stored?.refreshToken)
    }

    @Test
    fun concurrentUnauthorizedRequestsShareOneRefresh() = runTest {
        val fixture = Fixture(session("a1-old", "r1"))
        fixture.backend.refreshResult = { if (it == "r1") "a2" to "r2" else null }

        val results = List(5) { async { fixture.repository.me() } }.awaitAll()

        assertTrue(results.all { it.isSuccess })
        assertEquals(listOf("r1"), fixture.backend.refreshCalls)
        assertEquals("r2", fixture.storage.stored?.refreshToken)
    }

    @Test
    fun rejectedRefreshTokenEndsSessionAsExpired() = runTest {
        val fixture = Fixture(session("a1-old", "r1"))

        val result = fixture.repository.me()

        assertEquals(401, (result.exceptionOrNull() as AppError.Http).status)
        assertNull(fixture.storage.stored)
        assertEquals(
            SessionState.LoggedOut(LogoutReason.EXPIRED),
            fixture.sessionManager.state.value,
        )
    }

    @Test
    fun networkFailureDuringRefreshKeepsSession() = runTest {
        val fixture = Fixture(session("a1-old", "r1"))
        fixture.backend.refreshFailsWithIo = true

        val result = fixture.repository.me()

        assertIs<AppError.Network>(result.exceptionOrNull())
        assertEquals("r1", fixture.storage.stored?.refreshToken)
        assertIs<SessionState.LoggedIn>(fixture.sessionManager.state.value)
    }

    @Test
    fun publicEndpointsAreSentWithoutAccessToken() = runTest {
        val fixture = Fixture(session("a1", "r1"))

        fixture.repository.login("student@itmo.ru", "password1").getOrThrow()

        val login = fixture.backend.requests.single { it.url.encodedPath.endsWith("/login") }
        assertNull(login.headers[HttpHeaders.Authorization])
    }

    @Test
    fun logoutThenLoginUsesNewTokens() = runTest {
        val fixture = Fixture(session("a1", "r1"))
        fixture.repository.me().getOrThrow()

        fixture.repository.logout()
        assertEquals(SessionState.LoggedOut(LogoutReason.USER), fixture.sessionManager.state.value)
        assertNull(fixture.storage.stored)

        fixture.backend.validAccessToken = "a3"
        fixture.repository.login("student@itmo.ru", "password1").getOrThrow()
        fixture.repository.me().getOrThrow()

        val lastMe = fixture.backend.requests.last { it.url.encodedPath.endsWith("/me") }
        assertEquals("Bearer a3", lastMe.headers[HttpHeaders.Authorization])
        assertEquals(emptyList(), fixture.backend.refreshCalls)
        val logout = fixture.backend.requests.single { it.url.encodedPath.endsWith("/logout") }
        assertEquals("Bearer a1", logout.headers[HttpHeaders.Authorization])
    }

    private companion object {
        const val USER_EMAIL = "student@itmo.ru"
        const val USER_JSON =
            """{"id":"7f1c2f8e-1111-2222-3333-444455556666","email":"$USER_EMAIL","role":"USER","createdAt":"2026-12-01T10:00:00"}"""
        val USER = AuthUserResponse(
            id = "7f1c2f8e-1111-2222-3333-444455556666",
            email = USER_EMAIL,
            role = "USER",
        )

        fun session(access: String, refresh: String) = StoredSession(access, refresh, USER)

        fun tokens(access: String, refresh: String) =
            """{"accessToken":"$access","refreshToken":"$refresh","tokenType":"Bearer",""" +
                """"expiresIn":900,"refreshTokenExpiresAt":"2027-01-01T00:00:00","user":$USER_JSON}"""
    }
}
