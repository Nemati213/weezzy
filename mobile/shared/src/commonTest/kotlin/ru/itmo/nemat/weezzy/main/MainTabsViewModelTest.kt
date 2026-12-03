package ru.itmo.nemat.weezzy.main

import io.ktor.http.HttpMethod
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import ru.itmo.nemat.weezzy.TestApp
import ru.itmo.nemat.weezzy.fail
import ru.itmo.nemat.weezzy.ok
import ru.itmo.nemat.weezzy.runViewModelTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class MainTabsViewModelTest {

    private val path = "/api/notifications/me/unread-count"
    private val interval = MainTabsViewModel.UNREAD_POLL_INTERVAL.inWholeMilliseconds

    @Test
    fun unreadCountIsPolledOnlyWhileVisible() = runViewModelTest {
        val app = TestApp()
        var count = 3
        app.backend.on(HttpMethod.Get, path) { ok("""{"count":$count}""") }
        val viewModel = MainTabsViewModel(app.notificationRepository)
        runCurrent()
        assertEquals(0, app.backend.calls(HttpMethod.Get, path).size)

        viewModel.onVisible()
        runCurrent()
        assertEquals(3L, viewModel.state.value.unreadNotifications)

        count = 0
        advanceTimeBy(interval - 1)
        assertEquals(1, app.backend.calls(HttpMethod.Get, path).size)
        advanceTimeBy(1)
        runCurrent()
        assertEquals(2, app.backend.calls(HttpMethod.Get, path).size)
        assertEquals(0L, viewModel.state.value.unreadNotifications)

        viewModel.onHidden()
        advanceTimeBy(interval * 3)
        runCurrent()
        assertEquals(2, app.backend.calls(HttpMethod.Get, path).size)

        count = 7
        viewModel.onVisible()
        runCurrent()
        assertEquals(3, app.backend.calls(HttpMethod.Get, path).size)
        assertEquals(7L, viewModel.state.value.unreadNotifications)
        viewModel.onHidden()
    }

    @Test
    fun repeatedVisibilityDoesNotStartSecondPolling() = runViewModelTest {
        val app = TestApp()
        app.backend.on(HttpMethod.Get, path, ok("""{"count":1}"""))
        val viewModel = MainTabsViewModel(app.notificationRepository)

        viewModel.onVisible()
        viewModel.onVisible()
        runCurrent()
        viewModel.onVisible()
        advanceTimeBy(interval)
        runCurrent()

        assertEquals(2, app.backend.calls(HttpMethod.Get, path).size)
        viewModel.onHidden()
    }

    @Test
    fun failedRequestKeepsLastCountAndPollingContinues() = runViewModelTest {
        val app = TestApp()
        var response = ok("""{"count":5}""")
        app.backend.on(HttpMethod.Get, path) { response }
        val viewModel = MainTabsViewModel(app.notificationRepository)

        viewModel.onVisible()
        runCurrent()
        assertEquals(5L, viewModel.state.value.unreadNotifications)

        response = fail(500)
        advanceTimeBy(interval)
        runCurrent()
        assertEquals(5L, viewModel.state.value.unreadNotifications)

        response = ok("""{"count":2}""")
        advanceTimeBy(interval)
        runCurrent()
        assertEquals(2L, viewModel.state.value.unreadNotifications)
        assertEquals(3, app.backend.calls(HttpMethod.Get, path).size)
        viewModel.onHidden()
    }
}
