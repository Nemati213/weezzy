package ru.itmo.nemat.weezzy.notification

import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import kotlinx.io.IOException
import ru.itmo.nemat.weezzy.TestApp
import ru.itmo.nemat.weezzy.fail
import ru.itmo.nemat.weezzy.network.AppError
import ru.itmo.nemat.weezzy.ok
import ru.itmo.nemat.weezzy.runViewModelTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class NotificationRepositoryTest {

    private val path = "/api/notifications/me/unread-count"

    @Test
    fun unreadCountIsRequestedWithAccessToken() = runViewModelTest {
        val app = TestApp()
        app.backend.on(HttpMethod.Get, path, ok("""{"count":12}"""))

        assertEquals(12L, app.notificationRepository.unreadCount().getOrThrow())

        val request = app.backend.calls(HttpMethod.Get, path).single()
        assertEquals("Bearer a1", request.data.headers[HttpHeaders.Authorization])
    }

    @Test
    fun backendErrorsAreMappedToAppError() = runViewModelTest {
        listOf(400, 403, 404, 409, 500).forEach { status ->
            val app = TestApp()
            app.backend.on(HttpMethod.Get, path, fail(status))

            val error = app.notificationRepository.unreadCount().exceptionOrNull()

            assertEquals(status, assertIs<AppError.Http>(error).status)
        }
    }

    @Test
    fun rejectedRefreshAfterUnauthorizedIsReported() = runViewModelTest {
        val app = TestApp()
        app.backend.on(HttpMethod.Get, path, fail(401))
        app.backend.on(HttpMethod.Post, "/api/auth/refresh", fail(401))

        val error = app.notificationRepository.unreadCount().exceptionOrNull()

        assertEquals(401, assertIs<AppError.Http>(error).status)
    }

    @Test
    fun networkFailureIsReported() = runViewModelTest {
        val app = TestApp()
        app.backend.on(HttpMethod.Get, path) { throw IOException("offline") }

        assertIs<AppError.Network>(app.notificationRepository.unreadCount().exceptionOrNull())
    }
}
