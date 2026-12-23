package ru.itmo.nemat.weezzy.main

import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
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

@OptIn(ExperimentalCoroutinesApi::class)
class MainGateViewModelTest {

    private val path = "/api/onboarding/me"

    @Test
    fun loginAfterExpiredSessionLoadsGateAgain() = runViewModelTest {
        val app = TestApp()
        app.backend.on(HttpMethod.Get, path) { request ->
            if (request.data.headers[HttpHeaders.Authorization] == "Bearer a2") {
                ok(onboardingJson("ACTIVE"))
            } else {
                fail(401)
            }
        }
        app.backend.on(HttpMethod.Post, "/api/auth/refresh", fail(401))
        app.backend.on(HttpMethod.Post, "/api/auth/login", ok(tokensJson("a2", "r2")))
        app.sessionManager.restore()
        val viewModel = app.gate()
        advanceUntilIdle()
        assertEquals(SessionState.LoggedOut(LogoutReason.EXPIRED), app.sessionManager.state.value)

        app.authRepository.login("student@itmo.ru", "password1").getOrThrow()
        advanceUntilIdle()

        assertEquals(MainGateState.Ready(onboardingRequired = false), viewModel.state.value)
    }

    @Test
    fun loginAfterLogoutUsesCurrentProfileStatus() = runViewModelTest {
        val app = TestApp()
        var status = "DRAFT"
        app.backend.on(HttpMethod.Get, path) { ok(onboardingJson(status)) }
        app.backend.on(HttpMethod.Delete, "/api/devices/me", noContent())
        app.backend.on(HttpMethod.Post, "/api/auth/logout", noContent())
        app.backend.on(HttpMethod.Post, "/api/auth/login", ok(tokensJson("a2", "r2")))
        app.sessionManager.restore()
        val viewModel = app.gate()
        advanceUntilIdle()
        assertEquals(MainGateState.Ready(onboardingRequired = true), viewModel.state.value)

        status = "ACTIVE"
        viewModel.logout()
        advanceUntilIdle()
        assertEquals(MainGateState.Loading, viewModel.state.value)
        app.authRepository.login("student@itmo.ru", "password1").getOrThrow()
        advanceUntilIdle()

        assertEquals(MainGateState.Ready(onboardingRequired = false), viewModel.state.value)
    }

    @Test
    fun tokenRefreshDoesNotReloadGate() = runViewModelTest {
        val app = TestApp()
        app.backend.on(HttpMethod.Get, path) { request ->
            if (request.data.headers[HttpHeaders.Authorization] == "Bearer a2") {
                ok(onboardingJson("ACTIVE"))
            } else {
                fail(401)
            }
        }
        app.backend.on(HttpMethod.Post, "/api/auth/refresh", ok(tokensJson("a2", "r2")))
        app.sessionManager.restore()
        val viewModel = app.gate()
        advanceUntilIdle()

        assertEquals(MainGateState.Ready(onboardingRequired = false), viewModel.state.value)
        assertEquals(2, app.backend.calls(HttpMethod.Get, path).size)
    }

    private fun TestApp.gate() =
        MainGateViewModel(profileRepository, authRepository, sessionManager)

    private fun onboardingJson(status: String) = """{"profileStatus":"$status"}"""
}
