package ru.itmo.nemat.weezzy.profile.ui

import io.ktor.http.HttpMethod
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.io.IOException
import ru.itmo.nemat.weezzy.TestApp
import ru.itmo.nemat.weezzy.connection.ConnectionErrors
import ru.itmo.nemat.weezzy.fail
import ru.itmo.nemat.weezzy.noContent
import ru.itmo.nemat.weezzy.ok
import ru.itmo.nemat.weezzy.recommendation.profileJson
import ru.itmo.nemat.weezzy.runViewModelTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class UserProfileViewModelTest {

    private val profilePath = "/api/profiles/p1"
    private val matchPath = "/api/matches/p1"
    private val blockPath = "/api/blocks/p1"

    private fun TestApp.viewModel(matched: Boolean = false) =
        UserProfileViewModel("p1", matched, profileRepository, connectionRepository)

    @Test
    fun matchedProfileShowsContact() = runViewModelTest {
        val app = TestApp()
        app.backend.on(HttpMethod.Get, profilePath, ok(profileJson("p1", telegram = "tg_p1")))
        val viewModel = app.viewModel()
        advanceUntilIdle()

        val state = viewModel.state.value
        assertFalse(state.loading)
        assertEquals("tg_p1", state.profile?.telegram)
        assertTrue(state.matched)
    }

    @Test
    fun profileWithoutContactIsNotMatchedUnlessKnown() = runViewModelTest {
        val app = TestApp()
        app.backend.on(HttpMethod.Get, profilePath, ok(profileJson("p1")))
        val unknown = app.viewModel()
        val known = app.viewModel(matched = true)
        advanceUntilIdle()

        assertFalse(unknown.state.value.matched)
        unknown.requestUnmatch()
        assertNull(unknown.state.value.confirming)
        assertTrue(known.state.value.matched)
    }

    @Test
    fun deletedProfileIsNeverMatched() = runViewModelTest {
        val app = TestApp()
        app.backend.on(HttpMethod.Get, profilePath, ok(profileJson("p1", deleted = true)))
        val viewModel = app.viewModel(matched = true)
        advanceUntilIdle()

        assertTrue(viewModel.state.value.profile?.deleted == true)
        assertFalse(viewModel.state.value.matched)
    }

    @Test
    fun unavailableProfileShowsMessageAndRetries() = runViewModelTest {
        val app = TestApp()
        var available = false
        app.backend.on(HttpMethod.Get, profilePath) {
            if (available) ok(profileJson("p1")) else fail(404)
        }
        val viewModel = app.viewModel()
        advanceUntilIdle()
        assertEquals(ConnectionErrors.PROFILE_UNAVAILABLE, viewModel.state.value.error)

        available = true
        viewModel.load()
        advanceUntilIdle()
        assertNull(viewModel.state.value.error)
        assertEquals("p1", viewModel.state.value.profile?.id)
    }

    @Test
    fun unmatchNeedsConfirmationAndClosesScreen() = runViewModelTest {
        val app = TestApp()
        app.backend.on(HttpMethod.Get, profilePath, ok(profileJson("p1", telegram = "tg_p1")))
        app.backend.on(HttpMethod.Delete, matchPath, noContent())
        val viewModel = app.viewModel()
        advanceUntilIdle()

        viewModel.requestUnmatch()
        assertEquals(UserProfileAction.UNMATCH, viewModel.state.value.confirming)
        viewModel.dismissConfirmation()
        viewModel.confirm()
        advanceUntilIdle()
        assertTrue(app.backend.calls(HttpMethod.Delete, matchPath).isEmpty())

        viewModel.requestUnmatch()
        viewModel.confirm()
        viewModel.confirm()
        assertEquals(UserProfileAction.UNMATCH, viewModel.state.value.running)
        advanceUntilIdle()

        assertEquals(1, app.backend.calls(HttpMethod.Delete, matchPath).size)
        assertTrue(viewModel.state.value.closed)
        assertNull(viewModel.state.value.running)
        viewModel.onClosedHandled()
        assertFalse(viewModel.state.value.closed)
    }

    @Test
    fun blockClosesScreen() = runViewModelTest {
        val app = TestApp()
        app.backend.on(HttpMethod.Get, profilePath, ok(profileJson("p1")))
        app.backend.on(HttpMethod.Post, blockPath, ok("""{"blockedProfile":${profileJson("p1")}}"""))
        val viewModel = app.viewModel()
        advanceUntilIdle()

        viewModel.requestBlock()
        assertEquals(UserProfileAction.BLOCK, viewModel.state.value.confirming)
        viewModel.confirm()
        advanceUntilIdle()

        assertEquals(1, app.backend.calls(HttpMethod.Post, blockPath).size)
        assertTrue(viewModel.state.value.closed)
    }

    @Test
    fun failedActionKeepsScreenWithMessage() = runViewModelTest {
        val app = TestApp()
        app.backend.on(HttpMethod.Get, profilePath, ok(profileJson("p1", telegram = "tg_p1")))
        app.backend.on(HttpMethod.Post, blockPath) { throw IOException("offline") }
        app.backend.on(HttpMethod.Delete, matchPath, fail(409, "Cannot interact with deleted profile"))
        val viewModel = app.viewModel()
        advanceUntilIdle()

        viewModel.requestBlock()
        viewModel.confirm()
        advanceUntilIdle()
        assertFalse(viewModel.state.value.closed)
        assertEquals(
            "Нет соединения с сервером. Проверьте интернет и попробуйте ещё раз",
            viewModel.state.value.actionError,
        )

        viewModel.requestUnmatch()
        assertNull(viewModel.state.value.actionError)
        viewModel.confirm()
        advanceUntilIdle()
        assertFalse(viewModel.state.value.closed)
        assertEquals(ConnectionErrors.PROFILE_DELETED, viewModel.state.value.actionError)
    }
}
