package ru.itmo.nemat.weezzy.team.ui

import io.ktor.http.HttpMethod
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.io.IOException
import ru.itmo.nemat.weezzy.TestApp
import ru.itmo.nemat.weezzy.fail
import ru.itmo.nemat.weezzy.ok
import ru.itmo.nemat.weezzy.runViewModelTest
import ru.itmo.nemat.weezzy.team.application.TeamApplicationStatus
import ru.itmo.nemat.weezzy.team.teamApplicationJson
import ru.itmo.nemat.weezzy.team.teamApplicationPageJson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class TeamApplicationsViewModelTest {

    private val ownPath = "/api/team-applications/me"
    private val offline = "Нет соединения. Не удалось отозвать отклик. Попробуйте ещё раз"

    private fun withdrawPath(id: String) = "/api/team-applications/$id/withdraw"

    private fun TestApp.pages(vararg pages: List<String>) {
        backend.on(HttpMethod.Get, ownPath) { request ->
            val page = request.data.url.parameters["page"]?.toInt() ?: 0
            ok(teamApplicationPageJson(pages[page], page = page, hasNext = page < pages.lastIndex))
        }
    }

    private fun applications(vararg ids: String) = ids.map { teamApplicationJson(it) }

    private fun TestScope.opened(app: TestApp, id: String? = null): TeamApplicationsViewModel {
        val viewModel = TeamApplicationsViewModel(app.teamApplicationRepository)
        viewModel.refresh()
        advanceUntilIdle()
        id?.let { viewModel.open(it) }
        return viewModel
    }

    private fun TeamApplicationsViewModel.ids() = state.value.applications.map { it.id }

    private fun TeamApplicationsViewModel.status(id: String) =
        state.value.applications.single { it.id == id }.status

    @Test
    fun wholeHistoryIsLoadedByPagesWithoutDuplicates() = runViewModelTest {
        val app = TestApp()
        app.pages(applications("a1", "a2"), applications("a2", "a3"))
        val viewModel = TeamApplicationsViewModel(app.teamApplicationRepository)
        assertTrue(viewModel.state.value.loading)
        viewModel.refresh()
        advanceUntilIdle()
        assertEquals(listOf("a1", "a2"), viewModel.ids())

        repeat(2) { viewModel.loadMore() }
        assertTrue(viewModel.state.value.loadingMore)
        advanceUntilIdle()
        viewModel.loadMore()
        advanceUntilIdle()

        assertEquals(listOf("a1", "a2", "a3"), viewModel.ids())
        val urls = app.backend.requests.map { it.data.url.parameters }
        assertEquals(listOf<String?>("0", "1"), urls.map { it["page"] })
        assertTrue(urls.none { "status" in it })
    }

    @Test
    fun emptyListDiffersFromLoadingAndError() = runViewModelTest {
        val app = TestApp()
        app.backend.on(HttpMethod.Get, ownPath) { throw IOException("offline") }
        val viewModel = TeamApplicationsViewModel(app.teamApplicationRepository)
        assertFalse(viewModel.state.value.empty)
        viewModel.refresh()
        advanceUntilIdle()
        assertNotNull(viewModel.state.value.error)
        assertFalse(viewModel.state.value.empty)

        app.pages(emptyList())
        viewModel.refresh()
        advanceUntilIdle()
        assertTrue(viewModel.state.value.empty)
    }

    @Test
    fun failedNextPageKeepsListAndIsRetried() = runViewModelTest {
        val app = TestApp()
        app.pages(applications("a1"), applications("a2"))
        val viewModel = opened(app)
        app.backend.on(HttpMethod.Get, ownPath) { fail(503) }
        viewModel.loadMore()
        advanceUntilIdle()
        assertEquals(listOf("a1"), viewModel.ids())
        assertNotNull(viewModel.state.value.error)
        assertFalse(viewModel.state.value.loadingMore)

        app.pages(applications("a1"), applications("a2"))
        viewModel.loadMore()
        advanceUntilIdle()
        assertEquals(listOf("a1", "a2"), viewModel.ids())
        assertNull(viewModel.state.value.error)
    }

    @Test
    fun withdrawalUpdatesListAndClosesApplication() = runViewModelTest {
        val app = TestApp()
        app.pages(applications("a1", "a2"))
        app.backend.on(HttpMethod.Post, withdrawPath("a1"), ok(teamApplicationJson("a1", "WITHDRAWN")))
        val viewModel = opened(app, "a1")

        repeat(2) { viewModel.withdraw() }
        assertTrue(viewModel.state.value.withdrawing)
        advanceUntilIdle()

        assertEquals(1, app.backend.calls(HttpMethod.Post, withdrawPath("a1")).size)
        assertFalse(viewModel.state.value.withdrawing)
        assertNull(viewModel.state.value.opened)
        assertEquals(TeamApplicationStatus.WITHDRAWN, viewModel.status("a1"))
        assertEquals(TeamApplicationStatus.PENDING, viewModel.status("a2"))
    }

    @Test
    fun decisionMadeBeforeWithdrawalIsShown() = runViewModelTest {
        val app = TestApp()
        app.pages(applications("a1"))
        app.backend.on(HttpMethod.Post, withdrawPath("a1"), fail(409))
        app.backend.on(
            HttpMethod.Get, "/api/team-applications/a1", ok(teamApplicationJson("a1", "ACCEPTED")),
        )
        val viewModel = opened(app, "a1")

        viewModel.withdraw()
        advanceUntilIdle()

        assertEquals(TeamApplicationStatus.ACCEPTED, viewModel.state.value.opened?.status)
        assertNull(viewModel.state.value.openedError)
        viewModel.withdraw()
        advanceUntilIdle()
        assertEquals(1, app.backend.calls(HttpMethod.Post, withdrawPath("a1")).size)
    }

    @Test
    fun failedWithdrawalIsShownInOpenedApplication() = runViewModelTest {
        val app = TestApp()
        app.pages(applications("a1"))
        app.backend.on(HttpMethod.Post, withdrawPath("a1")) { throw IOException("offline") }
        val viewModel = opened(app, "a1")

        viewModel.withdraw()
        advanceUntilIdle()
        assertEquals(offline, viewModel.state.value.openedError)
        assertNull(viewModel.state.value.listError)
        assertEquals(TeamApplicationStatus.PENDING, viewModel.status("a1"))

        viewModel.close()
        assertNull(viewModel.state.value.listError)
        viewModel.open("a1")
        app.backend.on(HttpMethod.Post, withdrawPath("a1"), ok(teamApplicationJson("a1", "WITHDRAWN")))
        viewModel.withdraw()
        advanceUntilIdle()
        assertEquals(TeamApplicationStatus.WITHDRAWN, viewModel.status("a1"))
    }

    @Test
    fun failureOfClosedApplicationIsShownInList() = runViewModelTest {
        val app = TestApp()
        app.pages(applications("a1", "a2"))
        app.backend.on(HttpMethod.Post, withdrawPath("a1")) { throw IOException("offline") }
        val viewModel = opened(app, "a1")

        viewModel.withdraw()
        viewModel.close()
        viewModel.open("a2")
        advanceUntilIdle()

        assertNull(viewModel.state.value.openedError)
        assertEquals(offline, viewModel.state.value.listError)
    }

    @Test
    fun refreshWaitsForWithdrawal() = runViewModelTest {
        val app = TestApp()
        var status = "PENDING"
        app.backend.on(HttpMethod.Get, ownPath) {
            ok(teamApplicationPageJson(listOf(teamApplicationJson("a1", status))))
        }
        app.backend.on(HttpMethod.Post, withdrawPath("a1")) {
            status = "WITHDRAWN"
            ok(teamApplicationJson("a1", status))
        }
        val viewModel = opened(app, "a1")

        viewModel.withdraw()
        viewModel.refresh()
        advanceUntilIdle()

        assertEquals(TeamApplicationStatus.WITHDRAWN, viewModel.status("a1"))
        assertEquals(
            listOf(HttpMethod.Get, HttpMethod.Post, HttpMethod.Get),
            app.backend.requests.map { it.method },
        )
    }
}
