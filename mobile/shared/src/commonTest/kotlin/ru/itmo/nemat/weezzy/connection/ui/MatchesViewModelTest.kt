package ru.itmo.nemat.weezzy.connection.ui

import io.ktor.http.HttpMethod
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.io.IOException
import ru.itmo.nemat.weezzy.TestApp
import ru.itmo.nemat.weezzy.fail
import ru.itmo.nemat.weezzy.ok
import ru.itmo.nemat.weezzy.recommendation.matchPage
import ru.itmo.nemat.weezzy.runViewModelTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class MatchesViewModelTest {

    private val path = "/api/matches"

    private fun ids(state: MatchesUiState) = state.matches.map { it.matchedProfile.id }

    private fun TestApp.pages(vararg pages: Pair<String?, String>) {
        val byCursor = pages.toMap()
        backend.on(HttpMethod.Get, path) { request ->
            ok(byCursor.getValue(request.data.url.parameters["cursor"]))
        }
    }

    @Test
    fun firstPageAndNextPagesWithoutDuplicates() = runViewModelTest {
        val app = TestApp()
        app.pages(
            null to matchPage(listOf("p1", "p2"), nextCursor = "c2"),
            "c2" to matchPage(listOf("p2", "p3")),
        )
        val viewModel = MatchesViewModel(app.connectionRepository)

        viewModel.refresh()
        assertTrue(viewModel.state.value.loading)
        advanceUntilIdle()
        assertEquals(listOf("p1", "p2"), ids(viewModel.state.value))
        assertEquals("c2", viewModel.state.value.nextCursor)
        assertEquals(
            MatchesViewModel.PAGE_SIZE.toString(),
            app.backend.requests.single().data.url.parameters["limit"],
        )

        viewModel.loadMore()
        viewModel.loadMore()
        assertTrue(viewModel.state.value.loadingMore)
        advanceUntilIdle()

        val state = viewModel.state.value
        assertEquals(listOf("p1", "p2", "p3"), ids(state))
        assertNull(state.nextCursor)
        assertFalse(state.loadingMore)
        assertEquals(2, app.backend.requests.size)

        viewModel.loadMore()
        advanceUntilIdle()
        assertEquals(2, app.backend.requests.size)
    }

    @Test
    fun emptyListIsReported() = runViewModelTest {
        val app = TestApp()
        app.pages(null to matchPage(emptyList()))
        val viewModel = MatchesViewModel(app.connectionRepository)

        viewModel.refresh()
        advanceUntilIdle()

        assertTrue(viewModel.state.value.empty)
    }

    @Test
    fun refreshKeepsListVisibleAndReplacesIt() = runViewModelTest {
        val app = TestApp()
        var first = true
        app.backend.on(HttpMethod.Get, path) {
            ok(if (first) matchPage(listOf("p1", "p2")) else matchPage(listOf("p2"))).also { first = false }
        }
        val viewModel = MatchesViewModel(app.connectionRepository)
        viewModel.refresh()
        advanceUntilIdle()

        viewModel.refresh()
        assertFalse(viewModel.state.value.loading)
        assertEquals(listOf("p1", "p2"), ids(viewModel.state.value))
        advanceUntilIdle()

        assertEquals(listOf("p2"), ids(viewModel.state.value))
    }

    @Test
    fun errorsKeepLoadedMatchesAndAllowRetry() = runViewModelTest {
        val app = TestApp()
        var failNext = true
        app.backend.on(HttpMethod.Get, path) { request ->
            when (request.data.url.parameters["cursor"]) {
                null -> ok(matchPage(listOf("p1"), nextCursor = "c2"))
                else -> if (failNext) {
                    failNext = false
                    throw IOException("offline")
                } else {
                    ok(matchPage(listOf("p2")))
                }
            }
        }
        val viewModel = MatchesViewModel(app.connectionRepository)
        viewModel.refresh()
        advanceUntilIdle()

        viewModel.loadMore()
        advanceUntilIdle()
        assertEquals(
            "Нет соединения с сервером. Проверьте интернет и попробуйте ещё раз",
            viewModel.state.value.error,
        )
        assertEquals(listOf("p1"), ids(viewModel.state.value))

        viewModel.loadMore()
        advanceUntilIdle()
        assertNull(viewModel.state.value.error)
        assertEquals(listOf("p1", "p2"), ids(viewModel.state.value))
    }

    @Test
    fun firstPageErrorIsShown() = runViewModelTest {
        val app = TestApp()
        app.backend.on(HttpMethod.Get, path, fail(500))
        val viewModel = MatchesViewModel(app.connectionRepository)

        viewModel.refresh()
        advanceUntilIdle()

        val state = viewModel.state.value
        assertFalse(state.loading)
        assertFalse(state.empty)
        assertEquals("Сервер временно недоступен. Попробуйте позже", state.error)
    }
}
