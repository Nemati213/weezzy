package ru.itmo.nemat.weezzy.notification.push

import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.io.IOException
import ru.itmo.nemat.weezzy.FakePushTokenProvider
import ru.itmo.nemat.weezzy.TestApp
import ru.itmo.nemat.weezzy.auth.LogoutReason
import ru.itmo.nemat.weezzy.auth.SessionState
import ru.itmo.nemat.weezzy.fail
import ru.itmo.nemat.weezzy.noContent
import ru.itmo.nemat.weezzy.ok
import ru.itmo.nemat.weezzy.runViewModelTest
import ru.itmo.nemat.weezzy.tokensJson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class PushRegistrarTest {

    private val devicesPath = "/api/devices/me"
    private val logoutPath = "/api/auth/logout"

    @Test
    fun restoredSessionRegistersCurrentTokenOnce() = runViewModelTest {
        val app = app()

        app.pushRegistrar.start()
        app.pushRegistrar.start()
        runCurrent()
        assertTrue(app.backend.requests.isEmpty())
        app.sessionManager.restore()
        runCurrent()

        val request = app.backend.calls(HttpMethod.Post, devicesPath).single()
        assertEquals("""{"token":"fcm-1","platform":"ANDROID"}""", request.body)
        assertEquals("Bearer a1", request.data.headers[HttpHeaders.Authorization])
    }

    @Test
    fun loggedOutUserIsRegisteredOnlyAfterLogin() = runViewModelTest {
        val app = app(loggedIn = false)
        app.backend.on(HttpMethod.Post, "/api/auth/login", ok(tokensJson("a2", "r2")))
        app.pushRegistrar.start()
        app.sessionManager.restore()
        runCurrent()
        assertTrue(app.backend.calls(HttpMethod.Post, devicesPath).isEmpty())

        app.authRepository.login("student@itmo.ru", "password1").getOrThrow()
        runCurrent()

        val request = app.backend.calls(HttpMethod.Post, devicesPath).single()
        assertEquals("Bearer a2", request.data.headers[HttpHeaders.Authorization])
    }

    @Test
    fun newTokenIsRegisteredOnlyWithStoredSession() = runViewModelTest {
        val loggedOut = app(loggedIn = false)
        loggedOut.pushRegistrar.onNewToken("fcm-2")
        runCurrent()
        assertTrue(loggedOut.backend.requests.isEmpty())

        val loggedIn = app()
        loggedIn.pushRegistrar.onNewToken("fcm-2")
        runCurrent()

        val request = loggedIn.backend.calls(HttpMethod.Post, devicesPath).single()
        assertEquals("""{"token":"fcm-2","platform":"ANDROID"}""", request.body)
    }

    @Test
    fun logoutUnregistersTokenBeforeEndingSessionAndDeletesLocalToken() = runViewModelTest {
        val app = startedApp()

        app.authRepository.logout()
        runCurrent()

        val paths = app.backend.requests.map { it.method to it.path }
        assertEquals(
            listOf(
                HttpMethod.Post to devicesPath,
                HttpMethod.Delete to devicesPath,
                HttpMethod.Post to logoutPath,
            ),
            paths,
        )
        val delete = app.backend.calls(HttpMethod.Delete, devicesPath).single()
        assertEquals("""{"token":"fcm-1"}""", delete.body)
        assertEquals("Bearer a1", delete.data.headers[HttpHeaders.Authorization])
        assertEquals(1, app.pushTokenProvider.deletions)
        assertEquals(SessionState.LoggedOut(LogoutReason.USER), app.sessionManager.state.value)
    }

    @Test
    fun failedUnregisterDoesNotBlockLogout() = runViewModelTest {
        listOf(false, true).forEach { offline ->
            val app = startedApp()
            app.backend.on(HttpMethod.Delete, devicesPath) {
                if (offline) throw IOException("offline") else fail(500)
            }

            app.authRepository.logout()
            runCurrent()

            assertEquals(1, app.backend.calls(HttpMethod.Post, logoutPath).size)
            assertEquals(1, app.pushTokenProvider.deletions)
            assertEquals(SessionState.LoggedOut(LogoutReason.USER), app.sessionManager.state.value)
        }
    }

    @Test
    fun unavailableTokenSkipsDeviceRequests() = runViewModelTest {
        listOf<FakePushTokenProvider.() -> Unit>(
            { token = null },
            { failure = IllegalStateException("no play services") },
        ).forEach { setup ->
            val app = app()
            app.pushTokenProvider.setup()
            app.pushRegistrar.start()
            app.sessionManager.restore()
            runCurrent()

            app.authRepository.logout()
            runCurrent()

            assertTrue(app.backend.calls(HttpMethod.Post, devicesPath).isEmpty())
            assertTrue(app.backend.calls(HttpMethod.Delete, devicesPath).isEmpty())
            assertEquals(1, app.backend.calls(HttpMethod.Post, logoutPath).size)
            assertEquals(SessionState.LoggedOut(LogoutReason.USER), app.sessionManager.state.value)
        }
    }

    @Test
    fun hangingTokenProviderDelaysLogoutOnlyUntilTimeout() = runViewModelTest {
        val app = startedApp()
        app.pushTokenProvider.hang = true
        val startedAt = currentTime

        app.authRepository.logout()

        assertEquals(PushRegistrar.UNREGISTER_TIMEOUT.inWholeMilliseconds, currentTime - startedAt)
        assertTrue(app.backend.calls(HttpMethod.Delete, devicesPath).isEmpty())
        assertEquals(SessionState.LoggedOut(LogoutReason.USER), app.sessionManager.state.value)
    }

    @Test
    fun expiredSessionDeletesLocalTokenWithoutRequest() = runViewModelTest {
        val app = startedApp()

        app.sessionManager.expire("r1")
        runCurrent()

        assertEquals(1, app.pushTokenProvider.deletions)
        assertTrue(app.backend.calls(HttpMethod.Delete, devicesPath).isEmpty())
    }

    @Test
    fun loggedOutStartDoesNotDeleteToken() = runViewModelTest {
        val app = app(loggedIn = false)

        app.pushRegistrar.start()
        app.sessionManager.restore()
        runCurrent()

        assertEquals(0, app.pushTokenProvider.deletions)
    }

    private fun TestScope.app(loggedIn: Boolean = true) =
        TestApp(loggedIn = loggedIn, pushScope = backgroundScope).also {
            it.backend.on(HttpMethod.Post, devicesPath, noContent())
            it.backend.on(HttpMethod.Delete, devicesPath, noContent())
            it.backend.on(HttpMethod.Post, logoutPath, noContent())
        }

    private suspend fun TestScope.startedApp() = app().also {
        it.pushRegistrar.start()
        it.sessionManager.restore()
        runCurrent()
        assertEquals(1, it.backend.calls(HttpMethod.Post, devicesPath).size)
    }
}
