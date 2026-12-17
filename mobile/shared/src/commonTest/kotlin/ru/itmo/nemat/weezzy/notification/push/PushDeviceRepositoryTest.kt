package ru.itmo.nemat.weezzy.notification.push

import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import kotlinx.io.IOException
import ru.itmo.nemat.weezzy.TestApp
import ru.itmo.nemat.weezzy.auth.LogoutReason
import ru.itmo.nemat.weezzy.auth.SessionState
import ru.itmo.nemat.weezzy.fail
import ru.itmo.nemat.weezzy.network.AppError
import ru.itmo.nemat.weezzy.noContent
import ru.itmo.nemat.weezzy.runViewModelTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class PushDeviceRepositoryTest {

    private val path = "/api/devices/me"

    @Test
    fun registerPostsTokenAndPlatformWithAccessToken() = runViewModelTest {
        val app = TestApp()
        app.backend.on(HttpMethod.Post, path, noContent())

        assertTrue(app.pushDeviceRepository.register("fcm-1", PushPlatform.ANDROID).isSuccess)

        val request = app.backend.calls(HttpMethod.Post, path).single()
        assertEquals("""{"token":"fcm-1","platform":"ANDROID"}""", request.body)
        assertEquals("Bearer a1", request.data.headers[HttpHeaders.Authorization])
    }

    @Test
    fun unregisterDeletesTokenWithAccessToken() = runViewModelTest {
        val app = TestApp()
        app.backend.on(HttpMethod.Delete, path, noContent())

        assertTrue(app.pushDeviceRepository.unregister("fcm-1").isSuccess)

        val request = app.backend.calls(HttpMethod.Delete, path).single()
        assertEquals("""{"token":"fcm-1"}""", request.body)
        assertEquals("Bearer a1", request.data.headers[HttpHeaders.Authorization])
    }

    @Test
    fun backendErrorsAreMappedToAppError() = runViewModelTest {
        listOf(400, 403, 404, 409, 500).forEach { status ->
            val app = TestApp()
            app.backend.on(HttpMethod.Post, path, fail(status))
            app.backend.on(HttpMethod.Delete, path, fail(status))
            val repository = app.pushDeviceRepository

            listOf(
                repository.register("fcm-1", PushPlatform.ANDROID).exceptionOrNull(),
                repository.unregister("fcm-1").exceptionOrNull(),
            ).forEach { error -> assertEquals(status, assertIs<AppError.Http>(error).status) }
        }
    }

    @Test
    fun rejectedRefreshAfterUnauthorizedEndsSession() = runViewModelTest {
        val app = TestApp()
        app.backend.on(HttpMethod.Post, path, fail(401))
        app.backend.on(HttpMethod.Post, "/api/auth/refresh", fail(401))

        val error = app.pushDeviceRepository.register("fcm-1", PushPlatform.ANDROID).exceptionOrNull()

        assertEquals(401, assertIs<AppError.Http>(error).status)
        assertEquals(SessionState.LoggedOut(LogoutReason.EXPIRED), app.sessionManager.state.value)
    }

    @Test
    fun networkFailureIsReported() = runViewModelTest {
        val app = TestApp()
        app.backend.on(HttpMethod.Post, path) { throw IOException("offline") }
        app.backend.on(HttpMethod.Delete, path) { throw IOException("offline") }
        val repository = app.pushDeviceRepository

        assertIs<AppError.Network>(repository.register("fcm-1", PushPlatform.ANDROID).exceptionOrNull())
        assertIs<AppError.Network>(repository.unregister("fcm-1").exceptionOrNull())
    }
}
