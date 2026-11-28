package ru.itmo.nemat.weezzy.auth.ui

import io.ktor.http.HttpMethod
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import ru.itmo.nemat.weezzy.TestApp
import ru.itmo.nemat.weezzy.auth.SessionState
import ru.itmo.nemat.weezzy.created
import ru.itmo.nemat.weezzy.fail
import ru.itmo.nemat.weezzy.noContent
import ru.itmo.nemat.weezzy.ok
import ru.itmo.nemat.weezzy.runViewModelTest
import ru.itmo.nemat.weezzy.tokensJson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class AuthViewModelsTest {

    private val loginPath = "/api/auth/login"
    private val registerPath = "/api/auth/register"
    private val verifyPath = "/api/auth/email/verify"
    private val resendPath = "/api/auth/email/resend"
    private val resetPath = "/api/auth/password/reset"

    @Test
    fun loginValidatesInputBeforeSending() = runViewModelTest {
        val app = TestApp(loggedIn = false)
        val viewModel = LoginViewModel(app.authRepository)

        viewModel.onEmailChange("not-an-email")
        viewModel.submit()
        advanceUntilIdle()

        assertNotNull(viewModel.state.value.emailError)
        assertNotNull(viewModel.state.value.passwordError)
        assertTrue(app.backend.requests.isEmpty())
    }

    @Test
    fun successfulLoginStartsSessionWithTrimmedEmail() = runViewModelTest {
        val app = TestApp(loggedIn = false)
        app.backend.on(HttpMethod.Post, loginPath, ok(tokensJson("a2", "r2")))
        val viewModel = LoginViewModel(app.authRepository)

        viewModel.onEmailChange("  student@itmo.ru ")
        viewModel.onPasswordChange("password1")
        viewModel.submit()
        assertTrue(viewModel.state.value.loading)
        advanceUntilIdle()

        assertFalse(viewModel.state.value.loading)
        assertNull(viewModel.state.value.error)
        assertIs<SessionState.LoggedIn>(app.sessionManager.state.value)
        assertEquals("r2", app.storage.stored?.refreshToken)
        assertEquals(
            """{"email":"student@itmo.ru","password":"password1"}""",
            app.backend.calls(HttpMethod.Post, loginPath).single().body,
        )
    }

    @Test
    fun repeatedSubmitWhileLoadingSendsOneRequest() = runViewModelTest {
        val app = TestApp(loggedIn = false)
        app.backend.on(HttpMethod.Post, loginPath, ok(tokensJson()))
        val viewModel = LoginViewModel(app.authRepository)
        viewModel.onEmailChange("student@itmo.ru")
        viewModel.onPasswordChange("password1")

        viewModel.submit()
        viewModel.submit()
        advanceUntilIdle()

        assertEquals(1, app.backend.calls(HttpMethod.Post, loginPath).size)
    }

    @Test
    fun unverifiedEmailLeadsToVerificationOnce() = runViewModelTest {
        val app = TestApp(loggedIn = false)
        app.backend.on(HttpMethod.Post, loginPath, fail(403, "Email is not verified"))
        val viewModel = LoginViewModel(app.authRepository)
        viewModel.onEmailChange("student@itmo.ru ")
        viewModel.onPasswordChange("password1")

        viewModel.submit()
        advanceUntilIdle()

        assertEquals("student@itmo.ru", viewModel.state.value.unverifiedEmail)
        assertNull(viewModel.state.value.error)
        viewModel.onUnverifiedHandled()
        assertNull(viewModel.state.value.unverifiedEmail)
    }

    @Test
    fun wrongCredentialsShowMessageAndKeepUserLoggedOut() = runViewModelTest {
        val app = TestApp(loggedIn = false)
        app.backend.on(HttpMethod.Post, loginPath, fail(400, "Invalid email or password"))
        val viewModel = LoginViewModel(app.authRepository)
        viewModel.onEmailChange("student@itmo.ru")
        viewModel.onPasswordChange("password1")

        viewModel.submit()
        advanceUntilIdle()

        assertEquals("Неверный email или пароль", viewModel.state.value.error)
        assertNull(app.storage.stored)
        viewModel.onPasswordChange("password2")
        assertNull(viewModel.state.value.error)
    }

    @Test
    fun registrationLeadsToVerificationScreen() = runViewModelTest {
        val app = TestApp(loggedIn = false)
        app.backend.on(
            HttpMethod.Post,
            registerPath,
            created("""{"email":"student@itmo.ru","verificationRequired":true}"""),
        )
        val viewModel = RegisterViewModel(app.authRepository)
        viewModel.onEmailChange("student@itmo.ru")
        viewModel.onPasswordChange("short")
        viewModel.submit()
        advanceUntilIdle()
        assertNotNull(viewModel.state.value.passwordError)
        assertTrue(app.backend.requests.isEmpty())

        viewModel.onPasswordChange("password1")
        viewModel.submit()
        advanceUntilIdle()

        assertEquals("student@itmo.ru", viewModel.state.value.registeredEmail)
        viewModel.onRegisteredHandled()
        assertNull(viewModel.state.value.registeredEmail)
    }

    @Test
    fun duplicateRegistrationSuggestsLogin() = runViewModelTest {
        val app = TestApp(loggedIn = false)
        app.backend.on(HttpMethod.Post, registerPath, fail(409, "User already exists"))
        val viewModel = RegisterViewModel(app.authRepository)
        viewModel.onEmailChange("student@itmo.ru")
        viewModel.onPasswordChange("password1")

        viewModel.submit()
        advanceUntilIdle()

        assertEquals("Аккаунт с таким email уже есть. Попробуйте войти", viewModel.state.value.error)
        assertNull(viewModel.state.value.registeredEmail)
    }

    @Test
    fun verificationSendsTokenExtractedFromPastedLink() = runViewModelTest {
        val app = TestApp(loggedIn = false)
        app.backend.on(HttpMethod.Post, verifyPath, noContent())
        val viewModel = VerifyEmailViewModel("student@itmo.ru", app.authRepository)

        viewModel.verify()
        assertNotNull(viewModel.state.value.tokenError)

        viewModel.onTokenChange("http://localhost:3000/verify-email?token=abc.def")
        viewModel.verify()
        advanceUntilIdle()

        assertTrue(viewModel.state.value.verified)
        assertEquals(
            """{"token":"abc.def"}""",
            app.backend.calls(HttpMethod.Post, verifyPath).single().body,
        )
    }

    @Test
    fun alreadyVerifiedEmailCountsAsSuccess() = runViewModelTest {
        val app = TestApp(loggedIn = false)
        app.backend.on(HttpMethod.Post, verifyPath, fail(400, "Email is already verified"))
        val viewModel = VerifyEmailViewModel("student@itmo.ru", app.authRepository)

        viewModel.onTokenChange("token")
        viewModel.verify()
        advanceUntilIdle()

        assertTrue(viewModel.state.value.verified)
        assertNull(viewModel.state.value.error)
    }

    @Test
    fun invalidVerificationTokenShowsMessage() = runViewModelTest {
        val app = TestApp(loggedIn = false)
        app.backend.on(HttpMethod.Post, verifyPath, fail(401, "Email verification token is invalid"))
        val viewModel = VerifyEmailViewModel("student@itmo.ru", app.authRepository)

        viewModel.onTokenChange("expired")
        viewModel.verify()
        advanceUntilIdle()

        assertFalse(viewModel.state.value.verified)
        assertEquals(
            "Ссылка недействительна или устарела. Запросите новую",
            viewModel.state.value.error,
        )
    }

    @Test
    fun resendIsBlockedDuringCooldown() = runViewModelTest {
        val app = TestApp(loggedIn = false)
        app.backend.on(HttpMethod.Post, resendPath, ok())
        val viewModel = VerifyEmailViewModel("student@itmo.ru", app.authRepository)

        viewModel.resend()
        runCurrent()
        assertEquals(60, viewModel.state.value.resendSecondsLeft)
        assertNotNull(viewModel.state.value.resendInfo)

        viewModel.resend()
        advanceTimeBy(30_000)
        runCurrent()
        assertEquals(30, viewModel.state.value.resendSecondsLeft)
        assertEquals(1, app.backend.calls(HttpMethod.Post, resendPath).size)

        advanceTimeBy(30_001)
        runCurrent()
        assertEquals(0, viewModel.state.value.resendSecondsLeft)
        viewModel.resend()
        runCurrent()
        assertEquals(2, app.backend.calls(HttpMethod.Post, resendPath).size)
    }

    @Test
    fun passwordResetRequiresTokenAndValidPassword() = runViewModelTest {
        val app = TestApp(loggedIn = false)
        app.backend.on(HttpMethod.Post, resetPath, noContent())
        val viewModel = ResetPasswordViewModel("student@itmo.ru", app.authRepository)

        viewModel.onPasswordChange("short")
        viewModel.submit()
        advanceUntilIdle()
        assertNotNull(viewModel.state.value.tokenError)
        assertNotNull(viewModel.state.value.passwordError)
        assertTrue(app.backend.requests.isEmpty())

        viewModel.onTokenChange("https://weezzy.app/reset-password?token=t1")
        viewModel.onPasswordChange("newpassword")
        viewModel.submit()
        advanceUntilIdle()

        assertTrue(viewModel.state.value.done)
        assertEquals(
            """{"token":"t1","newPassword":"newpassword"}""",
            app.backend.calls(HttpMethod.Post, resetPath).single().body,
        )
    }
}
