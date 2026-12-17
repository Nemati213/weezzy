package ru.itmo.nemat.weezzy.main

import io.ktor.http.HttpMethod
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import ru.itmo.nemat.weezzy.TestApp
import ru.itmo.nemat.weezzy.fail
import ru.itmo.nemat.weezzy.noContent
import ru.itmo.nemat.weezzy.notification.NotificationResponse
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
        val viewModel = MainTabsViewModel(app.notificationRepository, app.pushEvents)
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
    fun readingNotificationsUpdatesBadgeWithoutWaitingForPolling() = runViewModelTest {
        val app = TestApp()
        app.backend.on(HttpMethod.Get, path, ok("""{"count":2}"""))
        app.backend.on(HttpMethod.Patch, "/api/notifications/me/n1/read", ok(readJson("n1")))
        app.backend.on(HttpMethod.Patch, "/api/notifications/me/n2/read", ok(readJson("n2")))
        app.backend.on(HttpMethod.Patch, "/api/notifications/me/read-all", noContent())
        val viewModel = MainTabsViewModel(app.notificationRepository, app.pushEvents)
        viewModel.onVisible()
        runCurrent()
        assertEquals(2L, viewModel.state.value.unreadNotifications)

        app.notificationRepository.markAsRead(unread("n1"))
        runCurrent()
        assertEquals(1L, viewModel.state.value.unreadNotifications)

        app.notificationRepository.markAllAsRead()
        runCurrent()
        assertEquals(0L, viewModel.state.value.unreadNotifications)

        app.notificationRepository.markAsRead(unread("n2"))
        runCurrent()
        assertEquals(0L, viewModel.state.value.unreadNotifications)
        assertEquals(1, app.backend.calls(HttpMethod.Get, path).size)
        viewModel.onHidden()
    }

    @Test
    fun failedReadDoesNotChangeBadge() = runViewModelTest {
        val app = TestApp()
        app.backend.on(HttpMethod.Get, path, ok("""{"count":4}"""))
        app.backend.on(HttpMethod.Patch, "/api/notifications/me/n1/read", fail(500))
        app.backend.on(HttpMethod.Patch, "/api/notifications/me/read-all", fail(500))
        val viewModel = MainTabsViewModel(app.notificationRepository, app.pushEvents)
        viewModel.onVisible()
        runCurrent()

        app.notificationRepository.markAsRead(unread("n1"))
        app.notificationRepository.markAllAsRead()
        runCurrent()

        assertEquals(4L, viewModel.state.value.unreadNotifications)
        viewModel.onHidden()
    }

    @Test
    fun repeatedVisibilityDoesNotStartSecondPolling() = runViewModelTest {
        val app = TestApp()
        app.backend.on(HttpMethod.Get, path, ok("""{"count":1}"""))
        val viewModel = MainTabsViewModel(app.notificationRepository, app.pushEvents)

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
    fun receivedPushRefreshesBadgeWithoutWaitingForPolling() = runViewModelTest {
        val app = TestApp()
        var count = 1
        app.backend.on(HttpMethod.Get, path) { ok("""{"count":$count}""") }
        val viewModel = MainTabsViewModel(app.notificationRepository, app.pushEvents)
        viewModel.onVisible()
        runCurrent()
        assertEquals(1L, viewModel.state.value.unreadNotifications)

        count = 2
        app.pushEvents.onMessageReceived()
        runCurrent()

        assertEquals(2L, viewModel.state.value.unreadNotifications)
        assertEquals(2, app.backend.calls(HttpMethod.Get, path).size)
        viewModel.onHidden()
    }

    @Test
    fun failedRequestKeepsLastCountAndPollingContinues() = runViewModelTest {
        val app = TestApp()
        var response = ok("""{"count":5}""")
        app.backend.on(HttpMethod.Get, path) { response }
        val viewModel = MainTabsViewModel(app.notificationRepository, app.pushEvents)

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

private fun unread(id: String) = NotificationResponse(id = id, type = "NEW_LIKE")

private fun readJson(id: String) =
    """{"id":"$id","type":"NEW_LIKE","payload":{},"readAt":"2026-12-18T12:00:00"}"""
