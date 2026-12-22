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
import ru.itmo.nemat.weezzy.recommendation.voteJson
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
    private val votePath = "/api/votes/p1"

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
    fun likeIsSentOnceAndCanBeUndone() = runViewModelTest {
        val app = TestApp()
        app.backend.on(HttpMethod.Get, profilePath, ok(profileJson("p1", myVote = "PASS")))
        app.backend.on(HttpMethod.Post, votePath, ok(voteJson("p1")))
        app.backend.on(HttpMethod.Delete, votePath, noContent())
        val viewModel = app.viewModel()
        advanceUntilIdle()
        assertFalse(viewModel.state.value.liked)
        viewModel.undoLike()
        assertFalse(viewModel.state.value.voting)

        viewModel.like()
        viewModel.like()
        viewModel.requestBlock()
        assertTrue(viewModel.state.value.voting)
        assertNull(viewModel.state.value.confirming)
        advanceUntilIdle()
        viewModel.like()
        advanceUntilIdle()

        assertTrue(viewModel.state.value.liked)
        assertFalse(viewModel.state.value.matched)
        assertFalse(viewModel.state.value.voting)
        assertEquals(
            """{"action":"LIKE"}""",
            app.backend.calls(HttpMethod.Post, votePath).single().body,
        )
        assertEquals(1, app.backend.calls(HttpMethod.Get, profilePath).size)

        viewModel.undoLike()
        viewModel.undoLike()
        advanceUntilIdle()
        assertFalse(viewModel.state.value.liked)
        assertEquals(1, app.backend.calls(HttpMethod.Delete, votePath).size)
    }

    @Test
    fun earlierLikeIsShownAfterLoading() = runViewModelTest {
        val app = TestApp()
        app.backend.on(HttpMethod.Get, profilePath, ok(profileJson("p1", myVote = "LIKE")))
        val viewModel = app.viewModel()
        advanceUntilIdle()

        assertTrue(viewModel.state.value.liked)
        viewModel.like()
        advanceUntilIdle()
        assertTrue(app.backend.calls(HttpMethod.Post, votePath).isEmpty())
    }

    @Test
    fun mutualLikeOpensContact() = runViewModelTest {
        val app = TestApp()
        var telegram: String? = null
        app.backend.on(HttpMethod.Get, profilePath) { ok(profileJson("p1", telegram = telegram)) }
        app.backend.on(HttpMethod.Post, votePath) {
            telegram = "tg_p1"
            ok(voteJson("p1", matched = true))
        }
        val viewModel = app.viewModel()
        advanceUntilIdle()

        viewModel.like()
        advanceUntilIdle()

        val state = viewModel.state.value
        assertTrue(state.matched)
        assertTrue(state.justMatched)
        assertEquals("tg_p1", state.profile?.telegram)
        viewModel.undoLike()
        advanceUntilIdle()
        assertTrue(app.backend.calls(HttpMethod.Delete, votePath).isEmpty())
    }

    @Test
    fun mutualLikeSurvivesFailedReload() = runViewModelTest {
        val app = TestApp()
        app.backend.on(HttpMethod.Get, profilePath, ok(profileJson("p1")))
        app.backend.on(HttpMethod.Post, votePath, ok(voteJson("p1", matched = true)))
        val viewModel = app.viewModel()
        advanceUntilIdle()
        app.backend.on(HttpMethod.Get, profilePath, fail(500))

        viewModel.like()
        advanceUntilIdle()

        assertTrue(viewModel.state.value.matched)
        assertEquals("p1", viewModel.state.value.profile?.id)
        assertNull(viewModel.state.value.actionError)
    }

    @Test
    fun failedLikeKeepsPreviousVoteWithMessage() = runViewModelTest {
        val app = TestApp()
        app.backend.on(HttpMethod.Get, profilePath, ok(profileJson("p1")))
        app.backend.on(HttpMethod.Post, votePath) { throw IOException("offline") }
        val viewModel = app.viewModel()
        advanceUntilIdle()

        viewModel.like()
        advanceUntilIdle()
        assertFalse(viewModel.state.value.liked)
        assertFalse(viewModel.state.value.voting)
        assertEquals(
            "Нет соединения — ответ не сохранился. Попробуйте ещё раз",
            viewModel.state.value.actionError,
        )

        listOf(
            403 to ConnectionErrors.PROFILE_UNAVAILABLE,
            404 to ConnectionErrors.PROFILE_UNAVAILABLE,
            409 to ConnectionErrors.PROFILE_DELETED,
        ).forEach { (status, message) ->
            app.backend.on(HttpMethod.Post, votePath, fail(status))
            viewModel.like()
            assertNull(viewModel.state.value.actionError)
            advanceUntilIdle()
            assertEquals(message, viewModel.state.value.actionError)
        }
    }

    @Test
    fun failedUndoKeepsLike() = runViewModelTest {
        val app = TestApp()
        app.backend.on(HttpMethod.Get, profilePath, ok(profileJson("p1", myVote = "LIKE")))
        app.backend.on(HttpMethod.Delete, votePath, fail(500))
        val viewModel = app.viewModel()
        advanceUntilIdle()

        viewModel.undoLike()
        advanceUntilIdle()

        assertTrue(viewModel.state.value.liked)
        assertEquals(
            "Сервер временно недоступен. Попробуйте позже",
            viewModel.state.value.actionError,
        )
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
