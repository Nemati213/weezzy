package ru.itmo.nemat.weezzy.team.ui

import io.ktor.http.HttpMethod
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.io.IOException
import ru.itmo.nemat.weezzy.MockResponse
import ru.itmo.nemat.weezzy.TestApp
import ru.itmo.nemat.weezzy.created
import ru.itmo.nemat.weezzy.fail
import ru.itmo.nemat.weezzy.feed.FeedImpressions
import ru.itmo.nemat.weezzy.feed.FeedNotice
import ru.itmo.nemat.weezzy.noContent
import ru.itmo.nemat.weezzy.ok
import ru.itmo.nemat.weezzy.recommendation.profileJson
import ru.itmo.nemat.weezzy.runViewModelTest
import ru.itmo.nemat.weezzy.team.TeamErrors
import ru.itmo.nemat.weezzy.team.TeamInput
import ru.itmo.nemat.weezzy.team.application.TeamApplicationStatus
import ru.itmo.nemat.weezzy.team.teamApplicationJson
import ru.itmo.nemat.weezzy.team.teamApplicationPageJson
import ru.itmo.nemat.weezzy.team.teamCardJson
import ru.itmo.nemat.weezzy.team.teamOptionJson
import ru.itmo.nemat.weezzy.team.teamPageJson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class TeamFeedViewModelTest {

    private val sessionsPath = "/api/team-recommendations/me/sessions"
    private val ownPath = "/api/team-applications/me"
    private val profilePath = "/api/profiles/me"

    private fun sendPath(id: String) = "/api/team-request-positions/rp-$id/applications"

    private fun applicationPath(id: String) = "/api/team-applications/a-$id"

    private inner class Feed(vararg pages: List<String>) {
        val app = TestApp()
        var pages: List<List<String>> = pages.toList()
        val positions = mutableMapOf<String, List<String>>()
        val unavailable = mutableSetOf<String>()
        val pending = mutableSetOf<String>()
        var profileStatus = "ACTIVE"
        var page: ((String) -> MockResponse?) = { null }
        private var sessions = 0

        init {
            app.backend.on(HttpMethod.Post, sessionsPath) {
                sessions++
                route("s$sessions")
                created(render("s$sessions", 0))
            }
            app.backend.on(HttpMethod.Get, ownPath) {
                ok(teamApplicationPageJson(pending.map { application(it) }))
            }
            app.backend.on(HttpMethod.Get, profilePath) { ok(profile()) }
            this.pages.flatten().forEach { acceptApplications(it) }
        }

        fun acceptApplications(id: String) {
            onSend(id) {
                pending += id
                created(application(id))
            }
            onWithdraw(id) {
                pending -= id
                ok(application(id, "WITHDRAWN"))
            }
        }

        fun application(id: String, status: String = "PENDING") =
            teamApplicationJson("a-$id", status, positionId = "rp-$id")

        fun profile() = profileJson("me").replace("ACTIVE", profileStatus)

        fun onSend(id: String, response: () -> MockResponse) =
            app.backend.on(HttpMethod.Post, sendPath(id)) { response() }

        fun onWithdraw(id: String, response: () -> MockResponse) =
            app.backend.on(HttpMethod.Post, "${applicationPath(id)}/withdraw") { response() }

        private fun route(sessionId: String) {
            app.backend.on(HttpMethod.Get, "$sessionsPath/$sessionId") { request ->
                val cursor = assertNotNull(request.data.url.parameters["cursor"])
                page(cursor) ?: ok(render(sessionId, cursor.removePrefix("c").toInt()))
            }
            app.backend.on(HttpMethod.Post, "$sessionsPath/$sessionId/impressions", noContent())
        }

        fun render(sessionId: String, index: Int) = teamPageJson(
            items = pages[index].mapNotNull { team ->
                val open = (positions[team] ?: listOf(team)) - unavailable - pending
                open.firstOrNull()?.let { main ->
                    teamCardJson(team, open.map { teamOptionJson(it) }, recommended = main)
                }
            },
            sessionId = sessionId,
            pageCursor = "c$index",
            nextCursor = "c${index + 1}".takeIf { index < pages.lastIndex },
            previousCursor = "c${index - 1}".takeIf { index > 0 },
        )

        fun viewModel() = TeamFeedViewModel(
            app.teamRecommendationRepository,
            app.teamApplicationRepository,
            app.profileRepository,
        )

        fun creations() = app.backend.calls(HttpMethod.Post, sessionsPath)

        fun cursors(sessionId: String = "s1") =
            app.backend.calls(HttpMethod.Get, "$sessionsPath/$sessionId")
                .map { it.data.url.parameters["cursor"] }

        fun impressionBodies(sessionId: String = "s1") =
            app.backend.calls(HttpMethod.Post, "$sessionsPath/$sessionId/impressions").map { it.body }

        fun sends(id: String) = app.backend.calls(HttpMethod.Post, sendPath(id))

        fun withdrawals(id: String) =
            app.backend.calls(HttpMethod.Post, "${applicationPath(id)}/withdraw")

        fun searches() = app.backend.calls(HttpMethod.Get, ownPath)
    }

    private fun teams(range: IntRange) = range.map { "t$it" }

    private fun pages(count: Int) =
        (0 until count).map { page -> teams(page * 5 + 1..page * 5 + 5) }.toTypedArray()

    private fun entryIds(ids: List<String>) =
        """{"entryIds":[${ids.joinToString(",") { "\"e-$it\"" }}]}"""

    private fun TeamFeedViewModel.ids() = state.value.cards.map { it.recommendation.team.id }

    private fun TeamFeedViewModel.currentId() = state.value.current?.recommendation?.team?.id

    private fun TeamFeedViewModel.card(id: String) =
        state.value.cards.single { it.recommendation.team.id == id }

    private fun TeamFeedViewModel.optionIds(id: String) =
        card(id).recommendation.options.map { it.position.id }

    private fun TeamFeedViewModel.form() = assertNotNull(state.value.form)

    private fun TeamFeedViewModel.open(team: String, position: String = team) =
        openPosition("e-$team", "rp-$position")

    private fun TestScope.started(feed: Feed): TeamFeedViewModel =
        feed.viewModel().also { advanceUntilIdle() }

    private fun TestScope.apply(
        viewModel: TeamFeedViewModel,
        team: String,
        position: String = team,
    ) {
        viewModel.open(team, position)
        viewModel.sendApplication()
        advanceUntilIdle()
        assertEquals(
            TeamApplicationStatus.PENDING,
            viewModel.card(team).applications["rp-$position"]?.status,
        )
    }

    private fun TestScope.returnToScreen(viewModel: TeamFeedViewModel) {
        viewModel.onScreenHidden()
        viewModel.onScreenShown()
        advanceUntilIdle()
    }

    private fun TestScope.show(viewModel: TeamFeedViewModel, millis: Long = 1_001) {
        viewModel.onCardVisible(viewModel.state.value.currentEntryId)
        advanceTimeBy(millis)
        runCurrent()
    }

    @Test
    fun feedLoadsPagesAndMovesInBothDirections() = runViewModelTest {
        val feed = Feed(teams(1..3), teams(4..6))
        val viewModel = feed.viewModel()
        assertTrue(viewModel.state.value.loading)
        advanceUntilIdle()

        assertEquals("t1", viewModel.currentId())
        assertEquals(teams(1..6), viewModel.ids())
        assertTrue(feed.creations().single().body.endsWith(""""pageSize":10}"""))
        viewModel.next()
        viewModel.onCardSettled("e-t4")
        assertEquals("t4", viewModel.currentId())
        viewModel.previous()
        assertEquals("t3", viewModel.currentId())
    }

    @Test
    fun emptyFeedDiffersFromFeedViewedToTheEnd() = runViewModelTest {
        val empty = started(Feed(emptyList()))
        assertTrue(empty.state.value.exhausted)
        assertTrue(empty.state.value.empty)

        val viewModel = started(Feed(teams(1..1)))
        assertFalse(viewModel.state.value.empty)
        viewModel.next()
        advanceUntilIdle()
        assertTrue(viewModel.state.value.exhausted)
        assertFalse(viewModel.state.value.empty)
    }

    @Test
    fun loadingAndFailedFeedIsNotEmpty() = runViewModelTest {
        val feed = Feed(teams(1..1))
        feed.app.backend.on(HttpMethod.Post, sessionsPath) { throw IOException("offline") }
        val viewModel = feed.viewModel()
        assertFalse(viewModel.state.value.empty)
        advanceUntilIdle()

        assertNotNull(viewModel.state.value.error)
        assertFalse(viewModel.state.value.empty)
    }

    @Test
    fun refreshMayReturnSameTeamsInNewSession() = runViewModelTest {
        val feed = Feed(teams(1..2))
        val viewModel = started(feed)
        viewModel.onCardSettled(null)
        advanceUntilIdle()

        viewModel.refresh()
        advanceUntilIdle()

        assertEquals("s2", viewModel.state.value.sessionId)
        assertEquals("t1", viewModel.currentId())
        assertEquals(teams(1..2), viewModel.ids())
        assertNull(viewModel.state.value.notice)
        assertNotEquals(feed.creations()[0].body, feed.creations()[1].body)
    }

    @Test
    fun emptyRefreshKeepsCardsAndSaysThereIsNothingNew() = runViewModelTest {
        val feed = Feed(teams(1..2))
        val viewModel = started(feed)
        viewModel.onCardSettled(null)

        feed.pages = listOf(emptyList())
        viewModel.refresh()
        advanceUntilIdle()

        assertEquals(teams(1..2), viewModel.ids())
        assertEquals(
            FeedNotice(TeamFeedViewModel.NO_NEW_TEAMS, false),
            viewModel.state.value.notice,
        )
    }

    @Test
    fun impressionNeedsWholeSecondInARow() = runViewModelTest {
        val feed = Feed(teams(1..3))
        val viewModel = started(feed)

        repeat(2) {
            show(viewModel, millis = 950)
            viewModel.onCardVisible(null)
        }
        viewModel.onScreenHidden()
        advanceUntilIdle()
        assertEquals(emptyList(), feed.impressionBodies())

        show(viewModel)
        viewModel.onScreenHidden()
        advanceUntilIdle()
        assertEquals(listOf(entryIds(teams(1..1))), feed.impressionBodies())
    }

    @Test
    fun impressionsAreCountedOnceAndSentInBatch() = runViewModelTest {
        val feed = Feed(teams(1..12))
        val viewModel = started(feed)

        show(viewModel)
        viewModel.onCardVisible(null)
        show(viewModel)
        repeat(FeedImpressions.SEND_THRESHOLD - 1) {
            viewModel.next()
            show(viewModel)
        }
        advanceUntilIdle()
        viewModel.onScreenHidden()
        advanceUntilIdle()

        assertEquals(listOf(entryIds(teams(1..10))), feed.impressionBodies())
    }

    @Test
    fun applicationIsSentToRequestPositionAndCardStays() = runViewModelTest {
        val feed = Feed(teams(1..3))
        val viewModel = started(feed)

        viewModel.open("t1")
        viewModel.onMessage("  Помогу с дизайном ")
        viewModel.sendApplication()
        assertTrue(viewModel.state.value.busy)
        assertNotNull(viewModel.state.value.form)
        advanceUntilIdle()

        assertFalse(viewModel.state.value.busy)
        assertNull(viewModel.state.value.form)
        assertEquals("t1", viewModel.currentId())
        assertEquals("a-t1", viewModel.card("t1").applications["rp-t1"]?.id)
        assertEquals("""{"message":"Помогу с дизайном"}""", feed.sends("t1").single().body)
        assertEquals(emptyList(), feed.searches())
        assertEquals(emptyList(), feed.cursors())
    }

    @Test
    fun repeatedTapsSendAndWithdrawOnce() = runViewModelTest {
        val feed = Feed(teams(1..3))
        val viewModel = started(feed)

        viewModel.open("t1")
        repeat(2) { viewModel.sendApplication() }
        viewModel.closePosition()
        viewModel.open("t2")
        viewModel.sendApplication()
        advanceUntilIdle()
        assertEquals(1, feed.sends("t1").size)
        assertEquals(0, feed.sends("t2").size)

        viewModel.open("t1")
        assertEquals("a-t1", viewModel.form().application?.id)
        viewModel.sendApplication()
        repeat(2) { viewModel.withdrawApplication() }
        advanceUntilIdle()
        assertEquals(1, feed.sends("t1").size)
        assertEquals(1, feed.withdrawals("t1").size)
    }

    @Test
    fun unknownPositionIsNotOpened() = runViewModelTest {
        val viewModel = started(Feed(teams(1..3)))

        viewModel.openPosition("e-unknown", "rp-t1")
        viewModel.openPosition("e-t1", "tp-t1")
        viewModel.onMessage("text")
        viewModel.sendApplication()
        viewModel.withdrawApplication()

        assertNull(viewModel.state.value.form)
        assertFalse(viewModel.state.value.busy)
    }

    @Test
    fun teamIsOpenedFromFeedOnly() = runViewModelTest {
        val viewModel = started(Feed(teams(1..3)))

        viewModel.openTeam("e-unknown")
        assertNull(viewModel.state.value.team)

        viewModel.openTeam("e-t1")
        assertEquals("t1", viewModel.state.value.team?.recommendation?.team?.id)
        viewModel.closeTeam()
        assertNull(viewModel.state.value.team)
    }

    @Test
    fun applicationSentFromTeamReturnsToIt() = runViewModelTest {
        val feed = Feed(teams(1..3))
        feed.positions["t1"] = listOf("t1", "x")
        feed.acceptApplications("x")
        val viewModel = started(feed)

        viewModel.openTeam("e-t1")
        apply(viewModel, "t1", "x")
        assertNull(viewModel.state.value.form)
        assertEquals(setOf("rp-x"), viewModel.state.value.team?.applications?.keys)

        returnToScreen(viewModel)
        assertEquals(setOf("rp-x"), viewModel.state.value.team?.applications?.keys)

        viewModel.open("t1", "x")
        viewModel.withdrawApplication()
        advanceUntilIdle()
        assertEquals(emptySet(), viewModel.state.value.team?.applications?.keys)
    }

    @Test
    fun teamClosesForGoodWhenItLeavesFeed() = runViewModelTest {
        val feed = Feed(teams(1..3))
        feed.onSend("t1") { fail(404) }
        val viewModel = started(feed)
        viewModel.openTeam("e-t1")
        viewModel.open("t1")
        feed.unavailable += "t1"

        viewModel.sendApplication()
        advanceUntilIdle()
        assertNull(viewModel.state.value.team)
        assertNotNull(viewModel.form().error)

        feed.unavailable -= "t1"
        returnToScreen(viewModel)
        assertEquals(teams(1..3), viewModel.ids())
        assertNull(viewModel.state.value.team)
    }

    @Test
    fun openingTeamClearsPreviousNotice() = runViewModelTest {
        val feed = Feed(teams(1..3))
        feed.onSend("t1") { fail(503) }
        val viewModel = started(feed)
        viewModel.open("t1")
        viewModel.sendApplication()
        viewModel.closePosition()
        advanceUntilIdle()
        assertNotNull(viewModel.state.value.notice)

        viewModel.openTeam("e-t1")
        assertNull(viewModel.state.value.notice)
    }

    @Test
    fun tooLongMessageIsNotSent() = runViewModelTest {
        val feed = Feed(teams(1..3))
        val viewModel = started(feed)
        viewModel.open("t1")

        viewModel.onMessage("a".repeat(TeamInput.APPLICATION_MESSAGE_MAX + 1))
        viewModel.sendApplication()
        advanceUntilIdle()
        assertNotNull(viewModel.form().messageError)
        assertEquals(emptyList(), feed.sends("t1"))

        viewModel.onMessage("a".repeat(TeamInput.APPLICATION_MESSAGE_MAX))
        assertNull(viewModel.form().messageError)
        viewModel.sendApplication()
        advanceUntilIdle()
        assertEquals(1, feed.sends("t1").size)
    }

    @Test
    fun failedSendKeepsMessageForRetry() = runViewModelTest {
        val feed = Feed(teams(1..3))
        feed.onSend("t1") { fail(503) }
        val viewModel = started(feed)
        viewModel.open("t1")
        viewModel.onMessage("Привет")

        viewModel.sendApplication()
        advanceUntilIdle()
        assertEquals("Привет", viewModel.form().message)
        assertEquals("Сервер временно недоступен. Попробуйте позже", viewModel.form().error)
        assertFalse(viewModel.state.value.busy)
        assertTrue(viewModel.card("t1").applications.isEmpty())

        feed.acceptApplications("t1")
        viewModel.sendApplication()
        assertNull(viewModel.form().error)
        advanceUntilIdle()
        assertNull(viewModel.state.value.form)
        assertEquals(feed.sends("t1")[0].body, feed.sends("t1")[1].body)
    }

    @Test
    fun typingClearsErrorButKeepsOfferToOpenProfile() = runViewModelTest {
        val feed = Feed(teams(1..3))
        feed.onSend("t1") { fail(503) }
        val viewModel = started(feed)
        viewModel.open("t1")
        viewModel.sendApplication()
        advanceUntilIdle()
        assertNotNull(viewModel.form().error)
        viewModel.onMessage("Привет")
        assertNull(viewModel.form().error)

        feed.profileStatus = "HIDDEN"
        feed.onSend("t1") { fail(409) }
        viewModel.sendApplication()
        advanceUntilIdle()
        viewModel.onMessage("Привет!")
        assertEquals(TeamErrors.PROFILE_HIDDEN, viewModel.form().error)
        assertTrue(viewModel.form().profileHidden)
    }

    @Test
    fun errorAfterClosingFormIsShownInFeedAndDraftIsKept() = runViewModelTest {
        val feed = Feed(teams(1..3))
        feed.onSend("t1") { fail(503) }
        val viewModel = started(feed)
        viewModel.open("t1")
        viewModel.onMessage("Привет")
        viewModel.sendApplication()
        viewModel.closePosition()
        viewModel.open("t2")
        advanceUntilIdle()

        assertEquals("", viewModel.form().message)
        assertNull(viewModel.form().error)
        assertEquals(true, viewModel.state.value.notice?.error)
        viewModel.open("t1")
        assertEquals("Привет", viewModel.form().message)

        feed.acceptApplications("t1")
        viewModel.sendApplication()
        assertNull(viewModel.state.value.notice)
        advanceUntilIdle()
        viewModel.open("t1")
        assertEquals("", viewModel.form().message)
    }

    @Test
    fun applicationWithLostResponseIsFound() = runViewModelTest {
        val feed = Feed(teams(1..3))
        feed.onSend("t1") {
            feed.pending += "t1"
            throw IOException("connection reset")
        }
        val viewModel = started(feed)

        viewModel.open("t1")
        viewModel.sendApplication()
        advanceUntilIdle()

        assertNull(viewModel.state.value.form)
        assertEquals("a-t1", viewModel.card("t1").applications["rp-t1"]?.id)
        assertEquals(1, feed.sends("t1").size)
        val search = feed.searches().single().data.url.parameters
        assertEquals("PENDING", search["status"])
    }

    @Test
    fun applicationThatDidNotReachServerIsReported() = runViewModelTest {
        val feed = Feed(teams(1..3))
        feed.pending += "other"
        feed.onSend("t1") { throw IOException("connection reset") }
        val viewModel = started(feed)
        viewModel.open("t1")
        viewModel.sendApplication()
        advanceUntilIdle()
        assertEquals(TeamErrors.NOT_SENT, viewModel.form().error)

        feed.app.backend.on(HttpMethod.Get, ownPath) { throw IOException("offline") }
        viewModel.sendApplication()
        advanceUntilIdle()
        assertEquals(
            "Нет соединения. Не удалось проверить, отправлен ли отклик. Попробуйте ещё раз",
            viewModel.form().error,
        )
        assertTrue(viewModel.card("t1").applications.isEmpty())
    }

    @Test
    fun duplicateApplicationIsShownAsSent() = runViewModelTest {
        val feed = Feed(teams(1..3))
        feed.onSend("t1") {
            feed.pending += "t1"
            fail(409, "A pending application for this position already exists")
        }
        val viewModel = started(feed)

        viewModel.open("t1")
        viewModel.sendApplication()
        advanceUntilIdle()

        assertNull(viewModel.state.value.form)
        assertEquals("a-t1", viewModel.card("t1").applications["rp-t1"]?.id)
        assertEquals(emptyList(), feed.app.backend.calls(HttpMethod.Get, profilePath))
    }

    @Test
    fun rejectedApplicationExplainsItselfAndRereadsPage() = runViewModelTest {
        listOf(
            fail(409, "Reapplying is unavailable until 2026-12-26T12:00:00") to
                "Сейчас на эту позицию нельзя откликнуться",
            fail(404, "Team request not found") to "Набор закрыт или команда больше недоступна",
        ).forEach { (response, text) ->
            val feed = Feed(teams(1..3))
            feed.positions["t1"] = listOf("t1", "x")
            feed.onSend("t1") {
                feed.unavailable += "t1"
                response
            }
            val viewModel = started(feed)
            viewModel.open("t1")
            viewModel.onMessage("Привет")

            viewModel.sendApplication()
            advanceUntilIdle()

            assertEquals(text, viewModel.form().error)
            assertEquals("Привет", viewModel.form().message)
            assertFalse(viewModel.form().profileHidden)
            assertFalse(viewModel.state.value.busy)
            assertEquals(listOf<String?>("c0"), feed.cursors())
            assertEquals(listOf("rp-x"), viewModel.optionIds("t1"))
        }
    }

    @Test
    fun formKeepsErrorWhenTeamLeavesFeed() = runViewModelTest {
        val feed = Feed(teams(1..3))
        feed.onSend("t1") {
            feed.unavailable += "t1"
            fail(404)
        }
        val viewModel = started(feed)

        viewModel.open("t1")
        viewModel.sendApplication()
        advanceUntilIdle()

        assertEquals(teams(2..3), viewModel.ids())
        assertEquals("t2", viewModel.currentId())
        assertEquals("rp-t1", viewModel.form().positionId)
        assertNotNull(viewModel.form().error)
    }

    @Test
    fun restrictedAccountSeesReasonWithoutRereading() = runViewModelTest {
        val feed = Feed(teams(1..3))
        feed.onSend("t1") { fail(403, "Account is permanently banned: spam") }
        val viewModel = started(feed)

        viewModel.open("t1")
        viewModel.sendApplication()
        advanceUntilIdle()

        assertTrue(viewModel.form().error.orEmpty().startsWith("Доступ к аккаунту ограничен"))
        assertEquals(emptyList(), feed.searches())
        assertEquals(emptyList(), feed.cursors())
    }

    @Test
    fun hiddenProfileCanBeOpenedFromForm() = runViewModelTest {
        val feed = Feed(teams(1..3))
        feed.profileStatus = "HIDDEN"
        feed.onSend("t1") { fail(409, "Profile must be active") }
        feed.app.backend.on(HttpMethod.Patch, profilePath) { throw IOException("offline") }
        val viewModel = started(feed)
        viewModel.open("t1")
        viewModel.onMessage("Привет")
        viewModel.activateProfile()
        assertFalse(viewModel.state.value.busy)

        viewModel.sendApplication()
        advanceUntilIdle()
        assertTrue(viewModel.form().profileHidden)
        assertEquals(TeamErrors.PROFILE_HIDDEN, viewModel.form().error)
        assertEquals(emptyList(), feed.cursors())

        viewModel.activateProfile()
        advanceUntilIdle()
        assertTrue(viewModel.form().profileHidden)
        assertNotEquals(TeamErrors.PROFILE_HIDDEN, viewModel.form().error)

        feed.app.backend.on(HttpMethod.Patch, profilePath) {
            feed.profileStatus = "ACTIVE"
            feed.acceptApplications("t1")
            ok(feed.profile())
        }
        repeat(2) { viewModel.activateProfile() }
        advanceUntilIdle()
        assertFalse(viewModel.form().profileHidden)
        assertNull(viewModel.form().error)
        assertEquals("Привет", viewModel.form().message)
        val activations = feed.app.backend.calls(HttpMethod.Patch, profilePath)
        assertEquals(2, activations.size)
        assertEquals("""{"status":"ACTIVE"}""", activations.last().body)

        viewModel.sendApplication()
        advanceUntilIdle()
        assertNotNull(viewModel.card("t1").applications["rp-t1"])
    }

    @Test
    fun incompleteProfileIsNotOfferedToOpen() = runViewModelTest {
        val feed = Feed(teams(1..3))
        feed.profileStatus = "DRAFT"
        feed.onSend("t1") { fail(409) }
        val viewModel = started(feed)

        viewModel.open("t1")
        viewModel.sendApplication()
        advanceUntilIdle()

        assertEquals(TeamErrors.PROFILE_INCOMPLETE, viewModel.form().error)
        assertFalse(viewModel.form().profileHidden)
    }

    @Test
    fun failedProfileCheckFallsBackToCommonText() = runViewModelTest {
        val feed = Feed(teams(1..3))
        feed.onSend("t1") { fail(409) }
        feed.app.backend.on(HttpMethod.Get, profilePath) { fail(503) }
        val viewModel = started(feed)

        viewModel.open("t1")
        viewModel.sendApplication()
        advanceUntilIdle()

        assertEquals("Сейчас на эту позицию нельзя откликнуться", viewModel.form().error)
        assertEquals(listOf<String?>("c0"), feed.cursors())
    }

    @Test
    fun returningToScreenKeepsCardWithApplicationInPlace() = runViewModelTest {
        val feed = Feed(teams(1..5))
        feed.positions["t4"] = listOf("t4", "x")
        val viewModel = started(feed)
        viewModel.onCardSettled("e-t2")
        apply(viewModel, "t2")
        apply(viewModel, "t4")

        feed.unavailable += "t3"
        returnToScreen(viewModel)

        assertEquals(listOf("t1", "t2", "t4", "t5"), viewModel.ids())
        assertEquals("t2", viewModel.currentId())
        assertNotNull(viewModel.card("t2").applications["rp-t2"])
        assertNotNull(viewModel.card("t4").applications["rp-t4"])
        assertEquals(listOf("rp-t4", "rp-x"), viewModel.optionIds("t4"))

        feed.unavailable += listOf("t1", "t5")
        feed.unavailable -= "t3"
        returnToScreen(viewModel)
        assertEquals(listOf("t2", "t3", "t4"), viewModel.ids().sorted())
        assertEquals("t2", viewModel.ids().first())
    }

    @Test
    fun cardWithApplicationSurvivesPageEviction() = runViewModelTest {
        val feed = Feed(*pages(6))
        val viewModel = started(feed)
        teams(1..5).forEach { apply(viewModel, it) }

        repeat(25) {
            viewModel.next()
            advanceUntilIdle()
        }
        assertFalse("t1" in viewModel.ids())
        repeat(25) {
            viewModel.previous()
            advanceUntilIdle()
        }

        assertEquals("t1", viewModel.currentId())
        assertEquals(teams(1..5), viewModel.ids().take(5))
        assertNotNull(viewModel.card("t5").applications["rp-t5"])
    }

    @Test
    fun applicationWithdrawnElsewhereReturnsPosition() = runViewModelTest {
        val feed = Feed(teams(1..3))
        feed.positions["t1"] = listOf("t1", "x")
        feed.acceptApplications("x")
        val viewModel = started(feed)
        apply(viewModel, "t1")
        apply(viewModel, "t1", "x")
        apply(viewModel, "t2")

        feed.pending -= setOf("t1", "t2")
        returnToScreen(viewModel)

        assertEquals(teams(1..3), viewModel.ids())
        assertEquals(setOf("rp-x"), viewModel.card("t1").applications.keys)
        assertTrue(viewModel.card("t2").applications.isEmpty())

        returnToScreen(viewModel)
        assertEquals(setOf("rp-x"), viewModel.card("t1").applications.keys)
        assertEquals(2, feed.searches().size)

        feed.pending -= "x"
        returnToScreen(viewModel)
        assertEquals(listOf("rp-t1", "rp-x"), viewModel.optionIds("t1"))
        assertTrue(viewModel.card("t1").applications.isEmpty())
        returnToScreen(viewModel)
        assertEquals(3, feed.searches().size)
    }

    @Test
    fun acceptedApplicationReleasesCard() = runViewModelTest {
        val feed = Feed(teams(1..3))
        val viewModel = started(feed)
        apply(viewModel, "t1")

        feed.pending -= "t1"
        feed.unavailable += "t1"
        returnToScreen(viewModel)

        assertEquals(teams(2..3), viewModel.ids())
        assertEquals("t2", viewModel.currentId())
    }

    @Test
    fun failedCheckKeepsApplications() = runViewModelTest {
        val feed = Feed(teams(1..3))
        val viewModel = started(feed)
        apply(viewModel, "t1")
        feed.pending -= "t1"
        feed.app.backend.on(HttpMethod.Get, ownPath) { fail(503) }

        returnToScreen(viewModel)

        assertNotNull(viewModel.card("t1").applications["rp-t1"])
        assertNull(viewModel.state.value.notice)
        assertNull(viewModel.state.value.error)
    }

    @Test
    fun applicationSentDuringCheckIsKept() = runViewModelTest {
        val feed = Feed(teams(1..3))
        val viewModel = started(feed)
        apply(viewModel, "t1")
        feed.app.backend.on(HttpMethod.Get, ownPath) {
            viewModel.open("t2")
            viewModel.sendApplication()
            ok(teamApplicationPageJson(listOf(feed.application("t1"))))
        }

        returnToScreen(viewModel)

        assertEquals(1, feed.sends("t2").size)
        assertNotNull(viewModel.card("t1").applications["rp-t1"])
        assertNotNull(viewModel.card("t2").applications["rp-t2"])
    }

    @Test
    fun applicationOnEvictedPageIsAlsoChecked() = runViewModelTest {
        val feed = Feed(*pages(6))
        val viewModel = started(feed)
        apply(viewModel, "t1")
        repeat(25) {
            viewModel.next()
            advanceUntilIdle()
        }
        assertFalse("t1" in viewModel.ids())

        feed.pending -= "t1"
        returnToScreen(viewModel)
        repeat(25) {
            viewModel.previous()
            advanceUntilIdle()
        }

        assertEquals("t1", viewModel.currentId())
        assertTrue(viewModel.card("t1").applications.isEmpty())
    }

    @Test
    fun newSessionTakesCardsFromServerOnly() = runViewModelTest {
        val feed = Feed(teams(1..2))
        feed.positions["t1"] = listOf("t1", "x")
        val viewModel = started(feed)
        apply(viewModel, "t1")
        apply(viewModel, "t2")
        viewModel.onCardSettled(null)

        viewModel.refresh()
        advanceUntilIdle()
        returnToScreen(viewModel)

        assertEquals("s2", viewModel.state.value.sessionId)
        assertEquals(listOf("t1"), viewModel.ids())
        assertEquals(listOf("rp-x"), viewModel.optionIds("t1"))
        assertTrue(viewModel.card("t1").applications.isEmpty())
    }

    @Test
    fun applicationDuringRereadingIsNotOverwritten() = runViewModelTest {
        val feed = Feed(teams(1..3))
        val viewModel = started(feed)
        var applied = false
        feed.page = {
            if (applied) {
                null
            } else {
                applied = true
                val stale = feed.render("s1", 0)
                viewModel.open("t1")
                viewModel.sendApplication()
                ok(stale)
            }
        }

        viewModel.onScreenShown()
        advanceUntilIdle()

        assertNotNull(viewModel.card("t1").applications["rp-t1"])
        assertEquals(teams(1..3), viewModel.ids())
        assertEquals(listOf<String?>("c0", "c0"), feed.cursors())
    }

    @Test
    fun newSessionWaitsForApplicationInProgress() = runViewModelTest {
        val feed = Feed(teams(1..2))
        val viewModel = started(feed)

        viewModel.open("t1")
        viewModel.sendApplication()
        viewModel.refresh()
        advanceUntilIdle()

        val paths = feed.app.backend.requests.map { it.path }
        assertEquals(listOf(sessionsPath, sendPath("t1"), sessionsPath), paths)
        assertEquals(listOf("t2"), viewModel.ids())
    }

    @Test
    fun withdrawnApplicationReturnsPositionFromServer() = runViewModelTest {
        val feed = Feed(teams(1..3))
        feed.positions["t1"] = listOf("t1", "x")
        val viewModel = started(feed)
        apply(viewModel, "t1")
        feed.unavailable += "x"

        viewModel.open("t1")
        viewModel.withdrawApplication()
        advanceUntilIdle()

        assertNull(viewModel.state.value.form)
        assertNull(viewModel.state.value.notice)
        assertFalse(viewModel.state.value.busy)
        assertEquals("t1", viewModel.currentId())
        assertTrue(viewModel.card("t1").applications.isEmpty())
        assertEquals(listOf("rp-t1"), viewModel.optionIds("t1"))
        assertEquals(listOf<String?>("c0"), feed.cursors())
    }

    @Test
    fun withdrawnApplicationOfClosedTeamReleasesCard() = runViewModelTest {
        val feed = Feed(teams(1..3))
        val viewModel = started(feed)
        apply(viewModel, "t1")
        feed.unavailable += "t1"

        viewModel.open("t1")
        viewModel.withdrawApplication()
        advanceUntilIdle()

        assertEquals(teams(2..3), viewModel.ids())
        assertEquals("t2", viewModel.currentId())
    }

    @Test
    fun cardStaysWhileAnotherApplicationIsPending() = runViewModelTest {
        val feed = Feed(teams(1..3))
        feed.positions["t2"] = listOf("t2", "x")
        feed.acceptApplications("x")
        val viewModel = started(feed)
        apply(viewModel, "t2")
        apply(viewModel, "t2", "x")
        assertEquals(setOf("rp-t2", "rp-x"), viewModel.card("t2").applications.keys)

        feed.unavailable += "t2"
        viewModel.open("t2")
        viewModel.withdrawApplication()
        advanceUntilIdle()

        assertEquals(teams(1..3), viewModel.ids())
        assertEquals(setOf("rp-x"), viewModel.card("t2").applications.keys)
    }

    @Test
    fun decisionMadeBeforeWithdrawalIsExplained() = runViewModelTest {
        mapOf(
            "ACCEPTED" to "Команда «Team t1» уже приняла ваш отклик",
            "DECLINED" to "Команда «Team t1» отклонила ваш отклик",
        ).forEach { (status, text) ->
            val feed = Feed(teams(1..3))
            val viewModel = started(feed)
            apply(viewModel, "t1")
            feed.onWithdraw("t1") { fail(409, "Team application is already resolved: $status") }
            feed.app.backend.on(
                HttpMethod.Get,
                applicationPath("t1"),
                ok(feed.application("t1", status)),
            )

            viewModel.open("t1")
            viewModel.withdrawApplication()
            advanceUntilIdle()

            assertNull(viewModel.state.value.form)
            assertEquals(FeedNotice(text, false), viewModel.state.value.notice)
            assertEquals(teams(2..3), viewModel.ids())
            assertEquals(listOf<String?>("c0"), feed.cursors())
        }
    }

    @Test
    fun failedWithdrawalKeepsApplication() = runViewModelTest {
        listOf<Pair<() -> MockResponse, String>>(
            { throw IOException("offline") } to
                "Нет соединения. Не удалось отозвать отклик. Попробуйте ещё раз",
            { fail(409) } to "Команда уже ответила на этот отклик",
        ).forEach { (response, text) ->
            val feed = Feed(teams(1..3))
            val viewModel = started(feed)
            apply(viewModel, "t1")
            feed.onWithdraw("t1", response)
            feed.app.backend.on(HttpMethod.Get, applicationPath("t1"), fail(503))

            viewModel.open("t1")
            viewModel.withdrawApplication()
            advanceUntilIdle()

            assertEquals(text, viewModel.form().error)
            assertEquals("a-t1", viewModel.form().application?.id)
            assertNotNull(viewModel.card("t1").applications["rp-t1"])

            feed.acceptApplications("t1")
            viewModel.withdrawApplication()
            advanceUntilIdle()
            assertTrue(viewModel.card("t1").applications.isEmpty())
        }
    }
}
