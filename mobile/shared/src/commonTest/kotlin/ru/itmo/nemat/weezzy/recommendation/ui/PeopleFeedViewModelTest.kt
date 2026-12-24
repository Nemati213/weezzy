package ru.itmo.nemat.weezzy.recommendation.ui

import io.ktor.http.HttpMethod
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.io.IOException
import ru.itmo.nemat.weezzy.MockResponse
import ru.itmo.nemat.weezzy.RecordedRequest
import ru.itmo.nemat.weezzy.TestApp
import ru.itmo.nemat.weezzy.connection.ConnectionErrors
import ru.itmo.nemat.weezzy.connection.ProfileVoteAction
import ru.itmo.nemat.weezzy.created
import ru.itmo.nemat.weezzy.fail
import ru.itmo.nemat.weezzy.feed.FeedImpressions
import ru.itmo.nemat.weezzy.feed.FeedLoader
import ru.itmo.nemat.weezzy.feed.FeedNotice
import ru.itmo.nemat.weezzy.noContent
import ru.itmo.nemat.weezzy.ok
import ru.itmo.nemat.weezzy.recommendation.sessionItemJson
import ru.itmo.nemat.weezzy.recommendation.sessionPageJson
import ru.itmo.nemat.weezzy.recommendation.voteJson
import ru.itmo.nemat.weezzy.runViewModelTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class PeopleFeedViewModelTest {

    private val sessionsPath = "/api/recommendations/me/sessions"

    private fun votePath(id: String) = "/api/votes/$id"

    private inner class Feed(vararg pages: List<String>) {
        val app = TestApp()
        var pages: List<List<String>> = pages.toList()
        var snapshotLimited = false
        val votes = mutableMapOf<String, String>()
        val matches = mutableSetOf<String>()
        var create: (() -> MockResponse)? = null
        var page: ((String) -> MockResponse?) = { null }
        var impressions: () -> MockResponse = { noContent() }
        private var sessions = 0

        init {
            app.backend.on(HttpMethod.Post, sessionsPath) {
                create?.invoke() ?: run {
                    sessions++
                    route("s$sessions")
                    created(render("s$sessions", 0))
                }
            }
        }

        private fun route(sessionId: String) {
            app.backend.on(HttpMethod.Get, "$sessionsPath/$sessionId") { request ->
                val cursor = assertNotNull(request.data.url.parameters["cursor"])
                page(cursor) ?: ok(render(sessionId, cursor.removePrefix("c").toInt()))
            }
            app.backend.on(HttpMethod.Post, "$sessionsPath/$sessionId/impressions") { impressions() }
        }

        private fun render(sessionId: String, index: Int) = sessionPageJson(
            items = pages[index].map { sessionItemJson(it, votes[it], it in matches) },
            sessionId = sessionId,
            pageCursor = "c$index",
            nextCursor = "c${index + 1}".takeIf { index < pages.lastIndex },
            previousCursor = "c${index - 1}".takeIf { index > 0 },
            snapshotLimited = snapshotLimited,
        )

        fun onVote(id: String, response: (RecordedRequest) -> MockResponse) =
            app.backend.on(HttpMethod.Post, votePath(id), response)

        fun onUndo(id: String, response: (RecordedRequest) -> MockResponse) =
            app.backend.on(HttpMethod.Delete, votePath(id), response)

        fun viewModel() =
            PeopleFeedViewModel(app.recommendationRepository, app.connectionRepository)

        fun creations() = app.backend.calls(HttpMethod.Post, sessionsPath)

        fun cursors(sessionId: String = "s1") =
            app.backend.calls(HttpMethod.Get, "$sessionsPath/$sessionId")
                .map { it.data.url.parameters["cursor"] }

        fun impressionBodies(sessionId: String = "s1") =
            app.backend.calls(HttpMethod.Post, "$sessionsPath/$sessionId/impressions").map { it.body }

        fun voteCalls() = app.backend.requests.filter { it.path.startsWith("/api/votes/") }
    }

    private fun entryIds(vararg ids: String) =
        """{"entryIds":[${ids.joinToString(",") { "\"e-$it\"" }}]}"""

    private fun people(range: IntRange) = range.map { "p$it" }

    private fun PeopleFeedViewModel.currentId() = state.value.current?.profile?.id

    private fun PeopleFeedViewModel.ids() = state.value.cards.map { it.profile.id }

    private fun PeopleFeedViewModel.card(id: String) =
        state.value.cards.single { it.profile.id == id }

    private fun PeopleFeedViewModel.currentEntry() = assertNotNull(state.value.currentEntryId)

    private fun PeopleFeedViewModel.likeCurrent() = like(currentEntry())

    private fun PeopleFeedViewModel.passCurrent() = pass(currentEntry())

    private fun PeopleFeedViewModel.undoCurrent() = undoVote(currentEntry())

    private fun TestScope.show(viewModel: PeopleFeedViewModel, millis: Long = 501) {
        viewModel.onCardVisible(viewModel.state.value.currentEntryId)
        advanceTimeBy(millis)
        runCurrent()
    }

    @Test
    fun sessionIsCreatedOnStart() = runViewModelTest {
        val feed = Feed(people(1..5))

        val viewModel = feed.viewModel()
        assertTrue(viewModel.state.value.loading)
        advanceUntilIdle()

        assertFalse(viewModel.state.value.loading)
        assertEquals(people(1..5), viewModel.ids())
        assertEquals("p1", viewModel.currentId())
        val body = feed.creations().single().body
        assertTrue(body.endsWith(""""pageSize":${PeopleFeedViewModel.PAGE_SIZE}}"""))
    }

    @Test
    fun movesForwardAndBackWithoutVotingOrLosingCards() = runViewModelTest {
        val feed = Feed(people(1..5))
        val viewModel = feed.viewModel()
        advanceUntilIdle()

        viewModel.previous()
        assertEquals("p1", viewModel.currentId())
        viewModel.next()
        viewModel.next()
        assertEquals("p3", viewModel.currentId())
        viewModel.previous()
        advanceUntilIdle()

        assertEquals("p2", viewModel.currentId())
        assertEquals(people(1..5), viewModel.ids())
        assertEquals(emptyList(), feed.voteCalls())
    }

    @Test
    fun settledCardBecomesCurrent() = runViewModelTest {
        val feed = Feed(people(1..5), people(6..10))
        val viewModel = feed.viewModel()
        advanceUntilIdle()

        viewModel.onCardSettled("e-p3")
        advanceUntilIdle()
        assertEquals("p3", viewModel.currentId())
        assertEquals(listOf("c1"), feed.cursors())
        viewModel.onCardSettled("e-unknown")
        assertEquals("p3", viewModel.currentId())

        viewModel.onCardSettled("e-p10")
        viewModel.onCardSettled(null)
        advanceUntilIdle()
        assertTrue(viewModel.state.value.exhausted)
        viewModel.onCardSettled("e-p10")
        assertEquals("p10", viewModel.currentId())
    }

    @Test
    fun settlingOnSameCardKeepsNotice() = runViewModelTest {
        val feed = Feed(people(1..5))
        feed.onVote("p1") { fail(500) }
        val viewModel = feed.viewModel()
        advanceUntilIdle()
        viewModel.likeCurrent()
        advanceUntilIdle()

        viewModel.onCardSettled("e-p1")

        assertNotNull(viewModel.state.value.notice)
        assertEquals("p1", viewModel.currentId())
    }

    @Test
    fun failedPreviousPageIsRetriedFromFirstLoadedCard() = runViewModelTest {
        val feed = Feed(*(0..5).map { page -> people(page * 5 + 1..page * 5 + 5) }.toTypedArray())
        val viewModel = feed.viewModel()
        advanceUntilIdle()
        repeat(25) {
            viewModel.next()
            advanceUntilIdle()
        }
        feed.page = { fail(503) }
        val first = viewModel.state.value.cards.first()
        viewModel.onCardSettled(first.entryId)
        advanceUntilIdle()
        assertNotNull(viewModel.state.value.notice)
        val failedCalls = feed.cursors().size

        feed.page = { null }
        viewModel.onCardSettled(first.entryId)
        advanceUntilIdle()

        assertEquals(failedCalls + 1, feed.cursors().size)
        assertEquals(first.entryId, viewModel.state.value.currentEntryId)
        assertTrue(viewModel.state.value.currentIndex > 0)
    }

    @Test
    fun voteBelongsToTappedCardEvenBeforeItSettles() = runViewModelTest {
        val feed = Feed(people(1..5))
        feed.onVote("p2") { ok(voteJson("p2")) }
        val viewModel = feed.viewModel()
        advanceUntilIdle()

        viewModel.like("e-p2")
        advanceUntilIdle()

        assertEquals(votePath("p2"), feed.voteCalls().single().path)
        assertNull(viewModel.card("p1").myVote)
        assertEquals("p3", viewModel.currentId())
    }

    @Test
    fun pagesAreEvictedAndReadAgainWithoutMovingCurrentCard() = runViewModelTest {
        val feed = Feed(*(0..5).map { page -> people(page * 5 + 1..page * 5 + 5) }.toTypedArray())
        val viewModel = feed.viewModel()
        advanceUntilIdle()

        (2..30).forEach { number ->
            viewModel.next()
            advanceUntilIdle()
            assertEquals("p$number", viewModel.currentId())
            assertTrue(viewModel.state.value.window.pages.size <= FeedLoader.MAX_PAGES)
        }
        assertEquals(listOf("c1", "c2", "c3", "c4", "c5"), feed.cursors())
        assertFalse("p1" in viewModel.ids())

        (29 downTo 1).forEach { number ->
            viewModel.previous()
            advanceUntilIdle()
            assertEquals("p$number", viewModel.currentId())
            assertTrue(viewModel.state.value.window.pages.size <= FeedLoader.MAX_PAGES)
        }
        assertEquals(listOf("c2", "c1", "c0"), feed.cursors().drop(5))
    }

    @Test
    fun emptyPagesAreCrossedInBothDirections() = runViewModelTest {
        val pages = listOf(people(1..5), emptyList(), emptyList()) +
            (1..4).map { page -> people(page * 5 + 1..page * 5 + 5) }
        val feed = Feed(*pages.toTypedArray())
        val viewModel = feed.viewModel()
        advanceUntilIdle()

        repeat(24) {
            viewModel.next()
            advanceUntilIdle()
        }
        assertEquals("p25", viewModel.currentId())
        assertFalse("p1" in viewModel.ids())
        repeat(24) {
            viewModel.previous()
            advanceUntilIdle()
        }

        assertEquals("p1", viewModel.currentId())
    }

    @Test
    fun emptyFirstPageIsNotTheEnd() = runViewModelTest {
        val feed = Feed(emptyList(), emptyList(), people(1..2))
        val viewModel = feed.viewModel()
        advanceUntilIdle()

        assertEquals("p1", viewModel.currentId())
        assertFalse(viewModel.state.value.exhausted)
    }

    @Test
    fun sparsePagesDoNotReloadEndlessly() = runViewModelTest {
        val feed = Feed(*(1..12).map { listOf("p$it") }.toTypedArray())
        val viewModel = feed.viewModel()
        advanceUntilIdle()

        repeat(6) {
            viewModel.next()
            advanceUntilIdle()
        }

        assertEquals("p7", viewModel.currentId())
        assertEquals((1..10).map { "c$it" }, feed.cursors())
    }

    @Test
    fun emptySessionIsExhausted() = runViewModelTest {
        val feed = Feed(emptyList())
        val viewModel = feed.viewModel()
        advanceUntilIdle()

        assertTrue(viewModel.state.value.exhausted)
        assertFalse(viewModel.state.value.loading)
    }

    @Test
    fun endOfFeedKeepsWayBackAndRefreshCreatesNewSession() = runViewModelTest {
        val feed = Feed(people(1..2))
        feed.snapshotLimited = true
        val viewModel = feed.viewModel()
        advanceUntilIdle()

        viewModel.next()
        viewModel.next()
        advanceUntilIdle()
        assertTrue(viewModel.state.value.exhausted)
        assertTrue(viewModel.state.value.snapshotLimited)
        viewModel.previous()
        assertEquals("p2", viewModel.currentId())
        viewModel.next()

        feed.pages = listOf(people(7..8))
        viewModel.refresh()
        viewModel.refresh()
        assertTrue(viewModel.state.value.loading)
        advanceUntilIdle()

        assertEquals("p7", viewModel.currentId())
        assertEquals(2, feed.creations().size)
        assertNotEquals(feed.creations()[0].body, feed.creations()[1].body)
    }

    @Test
    fun emptyRefreshKeepsLoadedCards() = runViewModelTest {
        val feed = Feed(people(1..2))
        val viewModel = feed.viewModel()
        advanceUntilIdle()
        viewModel.next()
        viewModel.next()
        advanceUntilIdle()

        feed.pages = listOf(emptyList())
        viewModel.refresh()
        advanceUntilIdle()

        val state = viewModel.state.value
        assertEquals("s1", state.sessionId)
        assertEquals(listOf("p1", "p2"), viewModel.ids())
        assertTrue(state.exhausted)
        assertEquals(FeedNotice(PeopleFeedViewModel.NO_NEW_PEOPLE, false), state.notice)
        viewModel.previous()
        assertEquals("p2", viewModel.currentId())
        assertNull(viewModel.state.value.notice)
    }

    @Test
    fun failedRefreshKeepsCardsAndRetriesWithSameKey() = runViewModelTest {
        val feed = Feed(people(1..2))
        val viewModel = feed.viewModel()
        advanceUntilIdle()
        viewModel.next()
        viewModel.next()
        advanceUntilIdle()

        feed.create = { throw IOException("offline") }
        viewModel.refresh()
        advanceUntilIdle()
        assertEquals(listOf("p1", "p2"), viewModel.ids())
        assertTrue(viewModel.state.value.exhausted)
        assertEquals(true, viewModel.state.value.notice?.error)

        feed.create = null
        feed.pages = listOf(people(7..8))
        viewModel.refresh()
        advanceUntilIdle()

        assertEquals("p7", viewModel.currentId())
        assertEquals(listOf("p7", "p8"), viewModel.ids())
        assertEquals(feed.creations()[1].body, feed.creations()[2].body)
    }

    @Test
    fun temporaryCreationFailureIsRetriedWithSameKey() = runViewModelTest {
        val feed = Feed(people(1..2))
        feed.create = { throw IOException("offline") }
        val viewModel = feed.viewModel()
        advanceUntilIdle()
        assertNotNull(viewModel.state.value.error)
        assertFalse(viewModel.state.value.exhausted)
        assertFalse(viewModel.state.value.loading)

        feed.create = null
        viewModel.retry()
        viewModel.retry()
        advanceUntilIdle()

        assertNull(viewModel.state.value.error)
        assertEquals("p1", viewModel.currentId())
        assertEquals(2, feed.creations().size)
        assertEquals(feed.creations()[0].body, feed.creations()[1].body)
    }

    @Test
    fun rejectedCreationIsRetriedWithNewKey() = runViewModelTest {
        listOf(404, 409).forEach { status ->
            val feed = Feed(people(1..2))
            feed.create = { fail(status) }
            val viewModel = feed.viewModel()
            advanceUntilIdle()
            assertNotNull(viewModel.state.value.error)

            feed.create = null
            viewModel.retry()
            advanceUntilIdle()

            assertEquals("p1", viewModel.currentId())
            assertNotEquals(feed.creations()[0].body, feed.creations()[1].body)
        }
    }

    @Test
    fun failedNextPageIsRetriedFromSameCursor() = runViewModelTest {
        val feed = Feed(people(1..1), people(2..3))
        feed.page = { fail(503) }
        val viewModel = feed.viewModel()
        advanceUntilIdle()
        assertEquals("p1", viewModel.currentId())
        assertEquals(listOf("c1"), feed.cursors())

        viewModel.next()
        advanceUntilIdle()
        assertNull(viewModel.currentId())
        assertNotNull(viewModel.state.value.error)
        assertFalse(viewModel.state.value.exhausted)

        feed.page = { null }
        viewModel.retry()
        advanceUntilIdle()

        assertEquals("p2", viewModel.currentId())
        assertNull(viewModel.state.value.error)
        assertEquals(listOf("c1", "c1", "c1"), feed.cursors())
    }

    @Test
    fun lostSessionKeepsLoadedCardsAndRestartsAtTheirEnd() = runViewModelTest {
        val feed = Feed(people(1..2), people(3..4))
        feed.page = { fail(404) }
        val viewModel = feed.viewModel()
        advanceUntilIdle()
        assertEquals("p1", viewModel.currentId())
        assertEquals(1, feed.creations().size)

        feed.pages = listOf(people(7..8))
        viewModel.next()
        advanceUntilIdle()
        assertEquals("p2", viewModel.currentId())
        assertEquals(1, feed.creations().size)
        viewModel.next()
        advanceUntilIdle()

        assertEquals("p7", viewModel.currentId())
        assertEquals(2, feed.creations().size)
        assertNotEquals(feed.creations()[0].body, feed.creations()[1].body)
    }

    @Test
    fun lostEmptySessionDoesNotRestartInLoop() = runViewModelTest {
        val feed = Feed(emptyList(), people(1..2))
        feed.page = { fail(404) }
        val viewModel = feed.viewModel()
        advanceUntilIdle()

        assertNotNull(viewModel.state.value.error)
        assertEquals(1, feed.creations().size)

        feed.page = { null }
        viewModel.retry()
        advanceUntilIdle()
        assertEquals(2, feed.creations().size)
        assertEquals("p1", viewModel.currentId())
    }

    @Test
    fun likeAdvancesImmediatelyKeepsCardAndShowsMatch() = runViewModelTest {
        val feed = Feed(people(1..5))
        feed.onVote("p1") { ok(voteJson("p1", matched = true)) }
        val viewModel = feed.viewModel()
        advanceUntilIdle()

        viewModel.likeCurrent()
        assertEquals("p2", viewModel.currentId())
        assertEquals(ProfileVoteAction.LIKE, viewModel.card("p1").myVote)
        assertTrue(viewModel.state.value.voting)
        advanceUntilIdle()

        assertFalse(viewModel.state.value.voting)
        assertEquals("p1", viewModel.state.value.match?.id)
        assertTrue(viewModel.card("p1").matched)
        assertEquals("""{"action":"LIKE"}""", feed.voteCalls().single().body)

        viewModel.onMatchHandled()
        assertNull(viewModel.state.value.match)
        assertEquals("p2", viewModel.currentId())
        viewModel.previous()
        assertEquals("p1", viewModel.currentId())
    }

    @Test
    fun passDoesNotShowMatch() = runViewModelTest {
        val feed = Feed(people(1..5))
        feed.onVote("p1") { ok(voteJson("p1", action = "PASS")) }
        val viewModel = feed.viewModel()
        advanceUntilIdle()

        viewModel.passCurrent()
        advanceUntilIdle()

        assertNull(viewModel.state.value.match)
        assertEquals(ProfileVoteAction.PASS, viewModel.card("p1").myVote)
        assertEquals("""{"action":"PASS"}""", feed.voteCalls().single().body)
    }

    @Test
    fun secondTapWhileVotingAndVoteOnVotedCardAreIgnored() = runViewModelTest {
        val feed = Feed(people(1..5))
        feed.onVote("p1") { ok(voteJson("p1")) }
        val viewModel = feed.viewModel()
        advanceUntilIdle()

        viewModel.likeCurrent()
        viewModel.likeCurrent()
        viewModel.passCurrent()
        advanceUntilIdle()
        assertEquals("p2", viewModel.currentId())
        viewModel.previous()
        viewModel.passCurrent()
        advanceUntilIdle()

        assertEquals("p1", viewModel.currentId())
        assertEquals(1, feed.voteCalls().size)
    }

    @Test
    fun failedVoteReturnsToCardWithError() = runViewModelTest {
        val feed = Feed(people(1..5))
        var offline = true
        feed.onVote("p1") { if (offline) throw IOException("offline") else ok(voteJson("p1")) }
        val viewModel = feed.viewModel()
        advanceUntilIdle()

        viewModel.likeCurrent()
        advanceUntilIdle()
        assertEquals("p1", viewModel.currentId())
        assertNull(viewModel.card("p1").myVote)
        assertTrue(assertNotNull(viewModel.state.value.notice).error)
        assertFalse(viewModel.state.value.voting)

        offline = false
        viewModel.likeCurrent()
        advanceUntilIdle()
        assertNull(viewModel.state.value.notice)
        assertEquals("p2", viewModel.currentId())
    }

    @Test
    fun failedVoteDoesNotPullBackUserWhoMovedOn() = runViewModelTest {
        val feed = Feed(people(1..5))
        feed.onVote("p1") { fail(500) }
        val viewModel = feed.viewModel()
        advanceUntilIdle()

        viewModel.likeCurrent()
        viewModel.next()
        advanceUntilIdle()

        assertEquals("p3", viewModel.currentId())
        assertNull(viewModel.card("p1").myVote)
        assertNotNull(viewModel.state.value.notice)
    }

    @Test
    fun unavailableTargetIsRemovedWithInfo() = runViewModelTest {
        val feed = Feed(people(1..5))
        feed.onVote("p1") { fail(404, "Profile not found") }
        val viewModel = feed.viewModel()
        advanceUntilIdle()

        viewModel.likeCurrent()
        viewModel.previous()
        assertEquals("p1", viewModel.currentId())
        advanceUntilIdle()

        assertEquals("p2", viewModel.currentId())
        assertEquals(people(2..5), viewModel.ids())
        val notice = assertNotNull(viewModel.state.value.notice)
        assertFalse(notice.error)
        assertEquals(ConnectionErrors.TARGET_UNAVAILABLE, notice.text)
    }

    @Test
    fun undoRemovesVoteAndStaysOnCard() = runViewModelTest {
        val feed = Feed(people(1..5))
        feed.votes["p1"] = "LIKE"
        feed.matches += "p1"
        feed.onUndo("p1") { noContent() }
        val viewModel = feed.viewModel()
        advanceUntilIdle()

        viewModel.undoCurrent()
        viewModel.undoCurrent()
        assertNull(viewModel.card("p1").myVote)
        advanceUntilIdle()

        assertEquals("p1", viewModel.currentId())
        assertFalse(viewModel.card("p1").matched)
        assertFalse(viewModel.state.value.voting)
        assertEquals(1, feed.voteCalls().size)
        viewModel.undoCurrent()
        advanceUntilIdle()
        assertEquals(1, feed.voteCalls().size)
    }

    @Test
    fun failedUndoRestoresVoteAndMatch() = runViewModelTest {
        val feed = Feed(people(1..5))
        feed.votes["p1"] = "LIKE"
        feed.matches += "p1"
        feed.onUndo("p1") { throw IOException("offline") }
        val viewModel = feed.viewModel()
        advanceUntilIdle()

        viewModel.undoCurrent()
        advanceUntilIdle()

        assertEquals(ProfileVoteAction.LIKE, viewModel.card("p1").myVote)
        assertTrue(viewModel.card("p1").matched)
        assertTrue(assertNotNull(viewModel.state.value.notice).error)
        assertEquals("p1", viewModel.currentId())
    }

    @Test
    fun returningToScreenReadsActualCards() = runViewModelTest {
        val feed = Feed(people(1..5), people(6..10))
        feed.votes["p1"] = "LIKE"
        feed.matches += "p1"
        val viewModel = feed.viewModel()
        advanceUntilIdle()
        viewModel.next()
        advanceUntilIdle()

        feed.votes["p1"] = "PASS"
        feed.matches -= "p1"
        feed.pages = listOf(listOf("p1", "p3", "p4", "p5"), people(6..10))
        viewModel.onScreenHidden()
        viewModel.onScreenShown()
        advanceUntilIdle()

        assertEquals(listOf("c1", "c0", "c1"), feed.cursors())
        assertEquals(ProfileVoteAction.PASS, viewModel.card("p1").myVote)
        assertFalse(viewModel.card("p1").matched)
        assertFalse("p2" in viewModel.ids())
        assertEquals("p3", viewModel.currentId())
    }

    @Test
    fun voteDuringReloadIsNotOverwritten() = runViewModelTest {
        val feed = Feed(people(1..5))
        feed.onVote("p1") {
            feed.votes["p1"] = "LIKE"
            ok(voteJson("p1"))
        }
        val viewModel = feed.viewModel()
        advanceUntilIdle()
        var voted = false
        feed.page = {
            if (!voted) {
                voted = true
                val stale = sessionPageJson(people(1..5).map { sessionItemJson(it) })
                viewModel.likeCurrent()
                ok(stale)
            } else {
                null
            }
        }

        viewModel.onScreenShown()
        advanceUntilIdle()

        assertTrue(voted)
        assertEquals(ProfileVoteAction.LIKE, viewModel.card("p1").myVote)
        assertEquals(listOf("c0", "c0"), feed.cursors())
    }

    @Test
    fun returningToExpiredSessionStartsNewOne() = runViewModelTest {
        val feed = Feed(people(1..5))
        val viewModel = feed.viewModel()
        advanceUntilIdle()
        feed.page = { fail(404) }
        feed.pages = listOf(people(7..8))

        viewModel.onScreenShown()
        advanceUntilIdle()

        assertEquals("p7", viewModel.currentId())
        assertEquals(2, feed.creations().size)
    }

    @Test
    fun impressionNeedsHalfSecondInARow() = runViewModelTest {
        val feed = Feed(people(1..5))
        val viewModel = feed.viewModel()
        advanceUntilIdle()

        show(viewModel, millis = 450)
        viewModel.onCardVisible(null)
        show(viewModel, millis = 450)
        viewModel.onCardVisible(null)
        viewModel.onScreenHidden()
        advanceUntilIdle()
        assertEquals(emptyList(), feed.impressionBodies())

        show(viewModel)
        viewModel.onScreenHidden()
        advanceUntilIdle()
        assertEquals(listOf(entryIds("p1")), feed.impressionBodies())
    }

    @Test
    fun impressionsAreCountedOnceAndSentInBatch() = runViewModelTest {
        val feed = Feed(people(1..12))
        val viewModel = feed.viewModel()
        advanceUntilIdle()

        show(viewModel)
        viewModel.next()
        show(viewModel)
        viewModel.previous()
        show(viewModel)
        assertEquals(emptyList(), feed.impressionBodies())
        repeat(FeedImpressions.SEND_THRESHOLD - 1) {
            viewModel.next()
            show(viewModel)
        }
        advanceUntilIdle()

        assertEquals(
            listOf(entryIds(*people(1..10).toTypedArray())),
            feed.impressionBodies(),
        )
        viewModel.onScreenHidden()
        advanceUntilIdle()
        assertEquals(1, feed.impressionBodies().size)
    }

    @Test
    fun impressionsAreRepeatedOnlyAfterTemporaryFailure() = runViewModelTest {
        val feed = Feed(people(1..5))
        val viewModel = feed.viewModel()
        advanceUntilIdle()
        show(viewModel)

        feed.impressions = { throw IOException("offline") }
        viewModel.onScreenHidden()
        advanceUntilIdle()
        feed.impressions = { fail(503) }
        viewModel.onScreenHidden()
        advanceUntilIdle()
        feed.impressions = { fail(404) }
        viewModel.onScreenHidden()
        advanceUntilIdle()
        viewModel.onScreenHidden()
        advanceUntilIdle()

        assertEquals(List(3) { entryIds("p1") }, feed.impressionBodies())
    }

    @Test
    fun impressionsAreSentBeforeNewSessionAndNeverMixed() = runViewModelTest {
        val feed = Feed(people(1..2))
        val viewModel = feed.viewModel()
        advanceUntilIdle()
        show(viewModel)

        feed.impressions = { throw IOException("offline") }
        feed.pages = listOf(people(7..8))
        viewModel.refresh()
        advanceUntilIdle()
        assertEquals("p7", viewModel.currentId())
        show(viewModel)
        feed.impressions = { noContent() }
        viewModel.onScreenHidden()
        advanceUntilIdle()

        assertEquals(List(2) { entryIds("p1") }, feed.impressionBodies("s1"))
        assertEquals(listOf(entryIds("p7")), feed.impressionBodies("s2"))
        val paths = feed.app.backend.requests.map { it.path }
        assertTrue(
            paths.indexOf("$sessionsPath/s1/impressions") < paths.lastIndexOf(sessionsPath),
        )
    }

    @Test
    fun newSessionWaitsForVoteInProgress() = runViewModelTest {
        val feed = Feed(people(1..1))
        feed.onVote("p1") { ok(voteJson("p1")) }
        val viewModel = feed.viewModel()
        advanceUntilIdle()

        viewModel.likeCurrent()
        viewModel.refresh()
        advanceUntilIdle()

        val paths = feed.app.backend.requests.map { it.path }
        assertEquals(listOf(sessionsPath, votePath("p1"), sessionsPath), paths)
        assertFalse(viewModel.state.value.voting)
    }
}
