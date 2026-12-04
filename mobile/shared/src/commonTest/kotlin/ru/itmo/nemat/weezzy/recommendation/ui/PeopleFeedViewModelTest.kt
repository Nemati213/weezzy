package ru.itmo.nemat.weezzy.recommendation.ui

import io.ktor.http.HttpMethod
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.io.IOException
import ru.itmo.nemat.weezzy.MockResponse
import ru.itmo.nemat.weezzy.TestApp
import ru.itmo.nemat.weezzy.connection.ConnectionErrors
import ru.itmo.nemat.weezzy.fail
import ru.itmo.nemat.weezzy.ok
import ru.itmo.nemat.weezzy.recommendation.recommendationPage
import ru.itmo.nemat.weezzy.recommendation.voteJson
import ru.itmo.nemat.weezzy.runViewModelTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class PeopleFeedViewModelTest {

    private val feedPath = "/api/recommendations"

    private fun votePath(id: String) = "/api/votes/$id"

    private fun TestApp.viewModel() = PeopleFeedViewModel(recommendationRepository, connectionRepository)

    private fun TestApp.feedCalls() = backend.calls(HttpMethod.Get, feedPath)

    private fun ids(state: PeopleFeedUiState) = state.cards.map { it.profile.id }

    @Test
    fun firstPageIsLoadedOnStart() = runViewModelTest {
        val app = TestApp()
        app.backend.on(HttpMethod.Get, feedPath, ok(recommendationPage(listOf("p1", "p2"))))

        val viewModel = app.viewModel()
        assertTrue(viewModel.state.value.loading)
        advanceUntilIdle()

        val state = viewModel.state.value
        assertFalse(state.loading)
        assertEquals(listOf("p1", "p2"), ids(state))
        assertEquals("p1", state.current?.profile?.id)
        assertEquals(
            PeopleFeedViewModel.PAGE_SIZE.toString(),
            app.feedCalls().single().data.url.parameters["limit"],
        )
    }

    @Test
    fun likeAdvancesImmediatelyAndShowsMatch() = runViewModelTest {
        val app = TestApp()
        app.backend.on(HttpMethod.Get, feedPath, ok(recommendationPage(listOf("p1", "p2", "p3", "p4", "p5"))))
        app.backend.on(HttpMethod.Post, votePath("p1"), ok(voteJson("p1", matched = true)))
        val viewModel = app.viewModel()
        advanceUntilIdle()

        viewModel.like()
        assertEquals("p2", viewModel.state.value.current?.profile?.id)
        assertTrue(viewModel.state.value.voting)
        advanceUntilIdle()

        val state = viewModel.state.value
        assertFalse(state.voting)
        assertEquals("p1", state.match?.id)
        assertEquals("""{"action":"LIKE"}""", app.backend.calls(HttpMethod.Post, votePath("p1")).single().body)

        viewModel.onMatchHandled()
        assertNull(viewModel.state.value.match)
        assertEquals("p2", viewModel.state.value.current?.profile?.id)
    }

    @Test
    fun passWithoutMatchDoesNotOpenMatchScreen() = runViewModelTest {
        val app = TestApp()
        app.backend.on(HttpMethod.Get, feedPath, ok(recommendationPage(listOf("p1", "p2", "p3", "p4", "p5"))))
        app.backend.on(HttpMethod.Post, votePath("p1"), ok(voteJson("p1", action = "PASS")))
        val viewModel = app.viewModel()
        advanceUntilIdle()

        viewModel.pass()
        advanceUntilIdle()

        assertNull(viewModel.state.value.match)
        assertEquals("""{"action":"PASS"}""", app.backend.calls(HttpMethod.Post, votePath("p1")).single().body)
        assertEquals(listOf("p2", "p3", "p4", "p5"), ids(viewModel.state.value))
    }

    @Test
    fun skipShowsNextWithoutVoteAndPrefetches() = runViewModelTest {
        val app = TestApp()
        app.backend.on(HttpMethod.Get, feedPath) { request ->
            if (request.data.url.parameters["cursor"] == null) {
                ok(recommendationPage(listOf("p1", "p2", "p3", "p4"), nextCursor = "c1"))
            } else {
                ok(recommendationPage(listOf("p5")))
            }
        }
        app.backend.on(HttpMethod.Post, votePath("p1"), fail(500))
        val viewModel = app.viewModel()
        advanceUntilIdle()
        viewModel.like()
        advanceUntilIdle()
        assertNotNull(viewModel.state.value.notice)

        viewModel.skip()
        assertNull(viewModel.state.value.notice)
        assertEquals("p2", viewModel.state.value.current?.profile?.id)
        advanceUntilIdle()

        assertEquals(1, app.backend.requests.count { it.method == HttpMethod.Post })
        assertEquals(2, app.feedCalls().size)
        assertEquals(listOf("p2", "p3", "p4", "p5"), ids(viewModel.state.value))

        repeat(5) { viewModel.skip() }
        advanceUntilIdle()
        assertTrue(viewModel.state.value.exhausted)
        assertEquals(1, app.backend.requests.count { it.method == HttpMethod.Post })
    }

    @Test
    fun secondTapWhileVotingIsIgnored() = runViewModelTest {
        val app = TestApp()
        app.backend.on(HttpMethod.Get, feedPath, ok(recommendationPage(listOf("p1", "p2", "p3", "p4", "p5"))))
        app.backend.on(HttpMethod.Post, votePath("p1"), ok(voteJson("p1")))
        app.backend.on(HttpMethod.Post, votePath("p2"), ok(voteJson("p2")))
        val viewModel = app.viewModel()
        advanceUntilIdle()

        viewModel.like()
        viewModel.like()
        viewModel.pass()
        advanceUntilIdle()

        assertEquals(1, app.backend.requests.count { it.method == HttpMethod.Post })
        assertEquals("p2", viewModel.state.value.current?.profile?.id)
    }

    @Test
    fun networkFailureReturnsCardWithError() = runViewModelTest {
        val app = TestApp()
        app.backend.on(HttpMethod.Get, feedPath, ok(recommendationPage(listOf("p1", "p2", "p3", "p4", "p5"))))
        var offline = true
        app.backend.on(HttpMethod.Post, votePath("p1")) {
            if (offline) throw IOException("offline") else ok(voteJson("p1"))
        }
        val viewModel = app.viewModel()
        advanceUntilIdle()

        viewModel.like()
        advanceUntilIdle()

        var state = viewModel.state.value
        assertEquals("p1", state.current?.profile?.id)
        assertEquals(listOf("p1", "p2", "p3", "p4", "p5"), ids(state))
        assertTrue(assertNotNull(state.notice).error)
        assertFalse(state.voting)

        offline = false
        viewModel.like()
        advanceUntilIdle()
        state = viewModel.state.value
        assertNull(state.notice)
        assertEquals("p2", state.current?.profile?.id)
    }

    @Test
    fun unavailableTargetIsSkippedWithInfo() = runViewModelTest {
        val app = TestApp()
        app.backend.on(HttpMethod.Get, feedPath, ok(recommendationPage(listOf("p1", "p2", "p3", "p4", "p5"))))
        app.backend.on(HttpMethod.Post, votePath("p1"), fail(404, "Profile not found"))
        val viewModel = app.viewModel()
        advanceUntilIdle()

        viewModel.like()
        advanceUntilIdle()

        val state = viewModel.state.value
        assertEquals("p2", state.current?.profile?.id)
        val notice = assertNotNull(state.notice)
        assertFalse(notice.error)
        assertEquals(ConnectionErrors.TARGET_UNAVAILABLE, notice.text)
    }

    @Test
    fun nextPageIsPrefetchedAndDuplicatesAreDropped() = runViewModelTest {
        val app = TestApp()
        app.backend.on(HttpMethod.Get, feedPath) { request ->
            when (request.data.url.parameters["cursor"]) {
                null -> ok(recommendationPage(listOf("p1", "p2", "p3", "p4"), nextCursor = "c1"))
                "c1" -> ok(recommendationPage(listOf("p4", "p5", "p6")))
                else -> fail(400)
            }
        }
        listOf("p1", "p2").forEach { app.backend.on(HttpMethod.Post, votePath(it), ok(voteJson(it))) }
        val viewModel = app.viewModel()
        advanceUntilIdle()

        viewModel.pass()
        advanceUntilIdle()
        assertEquals(2, app.feedCalls().size)
        assertEquals("c1", app.feedCalls()[1].data.url.parameters["cursor"])
        assertEquals(listOf("p2", "p3", "p4", "p5", "p6"), ids(viewModel.state.value))
        assertNull(viewModel.state.value.nextCursor)

        viewModel.pass()
        advanceUntilIdle()
        assertEquals(2, app.feedCalls().size)
    }

    @Test
    fun feedEndsWhenNoPagesLeftAndRefreshStartsOver() = runViewModelTest {
        val app = TestApp()
        var page = recommendationPage(listOf("p1"))
        app.backend.on(HttpMethod.Get, feedPath) { ok(page) }
        app.backend.on(HttpMethod.Post, votePath("p1"), ok(voteJson("p1")))
        val viewModel = app.viewModel()
        advanceUntilIdle()

        viewModel.pass()
        advanceUntilIdle()
        assertTrue(viewModel.state.value.exhausted)

        page = recommendationPage(listOf("p1", "p7"))
        viewModel.refresh()
        assertTrue(viewModel.state.value.loading)
        advanceUntilIdle()

        assertFalse(viewModel.state.value.exhausted)
        assertEquals(listOf("p1", "p7"), ids(viewModel.state.value))
        assertNull(app.feedCalls().last().data.url.parameters["cursor"])
    }

    @Test
    fun loadErrorIsShownAndRetried() = runViewModelTest {
        val app = TestApp()
        var response: MockResponse = fail(500)
        app.backend.on(HttpMethod.Get, feedPath) { response }
        val viewModel = app.viewModel()
        advanceUntilIdle()

        assertNotNull(viewModel.state.value.error)
        assertFalse(viewModel.state.value.exhausted)

        response = ok(recommendationPage(listOf("p1")))
        viewModel.retry()
        viewModel.retry()
        runCurrent()
        advanceUntilIdle()

        assertEquals(2, app.feedCalls().size)
        assertNull(viewModel.state.value.error)
        assertEquals(listOf("p1"), ids(viewModel.state.value))
    }

    @Test
    fun failedPrefetchIsRetriedFromSameCursor() = runViewModelTest {
        val app = TestApp()
        var nextPage: MockResponse = fail(503)
        app.backend.on(HttpMethod.Get, feedPath) { request ->
            if (request.data.url.parameters["cursor"] == null) {
                ok(recommendationPage(listOf("p1"), nextCursor = "c1"))
            } else {
                nextPage
            }
        }
        app.backend.on(HttpMethod.Post, votePath("p1"), ok(voteJson("p1")))
        val viewModel = app.viewModel()
        advanceUntilIdle()

        viewModel.pass()
        advanceUntilIdle()
        assertNotNull(viewModel.state.value.error)
        assertEquals("c1", viewModel.state.value.nextCursor)

        nextPage = ok(recommendationPage(listOf("p2")))
        viewModel.retry()
        advanceUntilIdle()

        assertEquals("c1", app.feedCalls().last().data.url.parameters["cursor"])
        assertEquals(listOf("p2"), ids(viewModel.state.value))
        assertNull(viewModel.state.value.error)
    }
}
