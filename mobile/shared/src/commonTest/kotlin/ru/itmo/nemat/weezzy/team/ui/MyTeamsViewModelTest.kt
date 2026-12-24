package ru.itmo.nemat.weezzy.team.ui

import io.ktor.http.HttpMethod
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.io.IOException
import ru.itmo.nemat.weezzy.TestApp
import ru.itmo.nemat.weezzy.fail
import ru.itmo.nemat.weezzy.noContent
import ru.itmo.nemat.weezzy.ok
import ru.itmo.nemat.weezzy.recommendation.profileJson
import ru.itmo.nemat.weezzy.runViewModelTest
import ru.itmo.nemat.weezzy.team.teamApplicationPageJson
import ru.itmo.nemat.weezzy.team.teamJson
import ru.itmo.nemat.weezzy.team.teamMembershipJson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class MyTeamsViewModelTest {

    private val ownPath = "/api/teams/me"
    private val offline = "Нет соединения. Не удалось выйти из команды. Попробуйте ещё раз"

    private fun leavePath(id: String) = "/api/teams/$id/members/me"

    private fun TestApp.pages(vararg pages: List<String>) {
        backend.on(HttpMethod.Get, ownPath) { request ->
            val page = request.data.url.parameters["page"]?.toInt() ?: 0
            ok(teamApplicationPageJson(pages[page], page = page, hasNext = page < pages.lastIndex))
        }
    }

    private fun memberships(vararg ids: String) = ids.map { teamMembershipJson(it) }

    private fun app(vararg ids: String): TestApp {
        val app = TestApp()
        app.pages(memberships(*ids))
        ids.forEach { app.backend.on(HttpMethod.Get, "/api/teams/$it", ok(teamJson(it))) }
        app.backend.on(HttpMethod.Get, "/api/profiles/me", ok(profileJson("me")))
        return app
    }

    private fun TestScope.started(app: TestApp, opened: String? = null): MyTeamsViewModel {
        val viewModel = MyTeamsViewModel(app.teamRepository, app.profileRepository)
        viewModel.refresh()
        advanceUntilIdle()
        opened?.let {
            viewModel.open(it)
            advanceUntilIdle()
        }
        return viewModel
    }

    private fun MyTeamsViewModel.confirmLeave() {
        requestLeave()
        leave()
    }

    private fun MyTeamsViewModel.ids() = state.value.teams.map { it.teamId }

    private fun TestApp.leaves(id: String) = backend.calls(HttpMethod.Delete, leavePath(id)).size

    @Test
    fun teamsAreLoadedByPagesWithoutDuplicates() = runViewModelTest {
        val app = app()
        app.pages(memberships("t1", "t2"), memberships("t2", "t3"))
        val viewModel = MyTeamsViewModel(app.teamRepository, app.profileRepository)
        assertTrue(viewModel.state.value.loading)
        viewModel.refresh()
        advanceUntilIdle()
        assertEquals(listOf("t1", "t2"), viewModel.ids())

        repeat(2) { viewModel.loadMore() }
        assertTrue(viewModel.state.value.loadingMore)
        advanceUntilIdle()
        viewModel.loadMore()
        advanceUntilIdle()

        assertEquals(listOf("t1", "t2", "t3"), viewModel.ids())
        val pages = app.backend.calls(HttpMethod.Get, ownPath).map { it.data.url.parameters["page"] }
        assertEquals(listOf<String?>("0", "1"), pages)
    }

    @Test
    fun emptyListDiffersFromLoadingAndError() = runViewModelTest {
        val app = app()
        app.backend.on(HttpMethod.Get, ownPath) { throw IOException("offline") }
        val viewModel = started(app)
        assertNotNull(viewModel.state.value.error)
        assertFalse(viewModel.state.value.empty)

        app.pages(emptyList())
        viewModel.refresh()
        assertFalse(viewModel.state.value.empty)
        advanceUntilIdle()
        assertTrue(viewModel.state.value.empty)
    }

    @Test
    fun failedNextPageKeepsListAndIsRetried() = runViewModelTest {
        val app = app()
        app.pages(memberships("t1"), memberships("t2"))
        val viewModel = started(app)
        app.backend.on(HttpMethod.Get, ownPath) { fail(503) }
        viewModel.loadMore()
        advanceUntilIdle()
        assertEquals(listOf("t1"), viewModel.ids())
        assertNotNull(viewModel.state.value.error)

        app.pages(memberships("t1"), memberships("t2"))
        viewModel.loadMore()
        advanceUntilIdle()
        assertEquals(listOf("t1", "t2"), viewModel.ids())
        assertNull(viewModel.state.value.error)
    }

    @Test
    fun openedTeamShowsMembersAndKnowsOwnProfile() = runViewModelTest {
        val viewModel = started(app("t1", "t2"))
        viewModel.open("unknown")
        assertNull(viewModel.state.value.opened)

        viewModel.open("t1")
        assertEquals("Team t1", viewModel.state.value.opened?.membership?.name)
        assertEquals(true, viewModel.state.value.opened?.loading)
        advanceUntilIdle()

        val opened = assertNotNull(viewModel.state.value.opened)
        assertFalse(opened.loading)
        assertEquals(listOf("p-t1", "me"), opened.team?.members?.map { it.profileId })
        assertEquals("me", viewModel.state.value.ownProfileId)
    }

    @Test
    fun hiddenTeamCanStillBeLeft() = runViewModelTest {
        val app = app("t1")
        app.backend.on(HttpMethod.Get, "/api/teams/t1", fail(404))
        app.backend.on(HttpMethod.Delete, leavePath("t1"), noContent())
        val viewModel = started(app, "t1")

        val opened = assertNotNull(viewModel.state.value.opened)
        assertTrue(opened.hidden)
        assertNull(opened.team)
        assertEquals("Состав недоступен: команда в архиве или временно скрыта", opened.error)

        app.pages(emptyList())
        viewModel.confirmLeave()
        advanceUntilIdle()
        assertEquals(1, app.leaves("t1"))
        assertTrue(viewModel.state.value.empty)
    }

    @Test
    fun archivedTeamIsNotRequestedAndCannotBeLeft() = runViewModelTest {
        val app = app("t1")
        app.pages(listOf(teamMembershipJson("t1", status = "ARCHIVED")))
        val viewModel = started(app, "t1")

        viewModel.confirmLeave()
        advanceUntilIdle()

        assertEquals(true, viewModel.state.value.opened?.archived)
        assertEquals(false, viewModel.state.value.opened?.loading)
        assertFalse(viewModel.state.value.confirming)
        assertEquals(0, app.backend.calls(HttpMethod.Get, "/api/teams/t1").size)
        assertEquals(0, app.leaves("t1"))
    }

    @Test
    fun ownerCannotLeave() = runViewModelTest {
        val app = app("t1")
        app.pages(listOf(teamMembershipJson("t1", owner = true)))
        val viewModel = started(app, "t1")

        viewModel.confirmLeave()
        advanceUntilIdle()

        assertFalse(viewModel.state.value.confirming)
        assertEquals(0, app.leaves("t1"))
    }

    @Test
    fun failedDetailsAreRetried() = runViewModelTest {
        val app = app("t1")
        app.backend.on(HttpMethod.Get, "/api/teams/t1", fail(503))
        val viewModel = started(app, "t1")
        assertNotNull(viewModel.state.value.opened?.error)
        assertEquals(false, viewModel.state.value.opened?.hidden)

        app.backend.on(HttpMethod.Get, "/api/teams/t1", ok(teamJson("t1")))
        viewModel.loadDetails()
        advanceUntilIdle()
        assertNull(viewModel.state.value.opened?.error)
        assertNotNull(viewModel.state.value.opened?.team)
    }

    @Test
    fun returningToScreenRefreshesOpenedTeam() = runViewModelTest {
        val app = app("t1")
        val viewModel = started(app, "t1")
        app.pages(listOf(teamMembershipJson("t1", members = 4)))
        app.backend.on(HttpMethod.Get, "/api/teams/t1", fail(503))

        viewModel.refresh()
        assertNotNull(viewModel.state.value.opened?.team)
        advanceUntilIdle()

        val opened = assertNotNull(viewModel.state.value.opened)
        assertEquals(4L, opened.membership.memberCount)
        assertNotNull(opened.team)
        assertNotNull(opened.error)
        assertEquals(1, app.backend.calls(HttpMethod.Get, "/api/profiles/me").size)
    }

    @Test
    fun detailsOfClosedTeamAreDropped() = runViewModelTest {
        val viewModel = started(app("t1", "t2"))

        viewModel.open("t1")
        viewModel.close()
        advanceUntilIdle()
        assertNull(viewModel.state.value.opened)

        viewModel.open("t1")
        viewModel.open("t2")
        advanceUntilIdle()
        assertEquals("t2", viewModel.state.value.opened?.team?.id)
    }

    @Test
    fun leavingNeedsConfirmationAndIsSentOnce() = runViewModelTest {
        val app = app("t1", "t2")
        app.backend.on(HttpMethod.Delete, leavePath("t1")) {
            app.pages(memberships("t2"))
            noContent()
        }
        val viewModel = started(app, "t1")

        viewModel.leave()
        viewModel.requestLeave()
        viewModel.dismissLeave()
        viewModel.leave()
        advanceUntilIdle()
        assertEquals(0, app.leaves("t1"))

        repeat(2) { viewModel.confirmLeave() }
        assertEquals("t1", viewModel.state.value.leavingId)
        advanceUntilIdle()

        assertEquals(1, app.leaves("t1"))
        assertNull(viewModel.state.value.leavingId)
        assertNull(viewModel.state.value.opened)
        assertEquals(listOf("t2"), viewModel.ids())
    }

    @Test
    fun failedLeavingIsShownInOpenedTeamAndRetried() = runViewModelTest {
        val app = app("t1")
        app.backend.on(HttpMethod.Delete, leavePath("t1")) { throw IOException("offline") }
        val viewModel = started(app, "t1")

        viewModel.confirmLeave()
        advanceUntilIdle()
        assertEquals(offline, viewModel.state.value.openedError)
        assertNull(viewModel.state.value.listError)
        assertEquals(listOf("t1"), viewModel.ids())

        viewModel.requestLeave()
        assertNull(viewModel.state.value.openedError)
        app.pages(emptyList())
        app.backend.on(HttpMethod.Delete, leavePath("t1"), noContent())
        viewModel.leave()
        advanceUntilIdle()
        assertTrue(viewModel.state.value.empty)
    }

    @Test
    fun failureOfClosedTeamIsShownInList() = runViewModelTest {
        val app = app("t1", "t2")
        app.backend.on(HttpMethod.Delete, leavePath("t1")) { throw IOException("offline") }
        val viewModel = started(app, "t1")

        viewModel.confirmLeave()
        viewModel.close()
        viewModel.open("t2")
        advanceUntilIdle()

        assertNull(viewModel.state.value.openedError)
        assertEquals(offline, viewModel.state.value.listError)
        assertEquals("t2", viewModel.state.value.opened?.id)
    }

    @Test
    fun teamArchivedBeforeLeavingIsUpdated() = runViewModelTest {
        val app = app("t1")
        app.backend.on(HttpMethod.Delete, leavePath("t1"), fail(409))
        val viewModel = started(app, "t1")
        app.pages(listOf(teamMembershipJson("t1", status = "ARCHIVED")))
        app.backend.on(HttpMethod.Get, "/api/teams/t1", fail(404))

        viewModel.confirmLeave()
        advanceUntilIdle()

        val state = viewModel.state.value
        assertEquals("Команда уже в архиве, выйти из неё нельзя", state.openedError)
        assertEquals(true, state.opened?.archived)
        assertEquals(false, state.opened?.canLeave)
        assertNull(state.opened?.team)
    }

    @Test
    fun refreshWaitsForLeaving() = runViewModelTest {
        val app = app("t1")
        app.backend.on(HttpMethod.Delete, leavePath("t1")) {
            app.pages(emptyList())
            noContent()
        }
        val viewModel = started(app, "t1")

        viewModel.confirmLeave()
        viewModel.refresh()
        advanceUntilIdle()

        assertTrue(viewModel.state.value.empty)
        assertNull(viewModel.state.value.opened)
    }

    @Test
    fun listRequestedBeforeLeavingDoesNotReturnTeam() = runViewModelTest {
        val app = app("t1", "t2")
        app.backend.on(HttpMethod.Delete, leavePath("t1"), noContent())
        val viewModel = started(app, "t1")
        app.backend.on(HttpMethod.Get, ownPath) {
            app.pages(memberships("t2"))
            viewModel.confirmLeave()
            ok(teamApplicationPageJson(memberships("t1", "t2")))
        }

        viewModel.refresh()
        advanceUntilIdle()

        assertEquals(1, app.leaves("t1"))
        assertEquals(listOf("t2"), viewModel.ids())
        assertNull(viewModel.state.value.opened)
    }
}
