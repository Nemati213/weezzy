package ru.itmo.nemat.weezzy.notification.ui

import io.ktor.http.HttpMethod
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.io.IOException
import ru.itmo.nemat.weezzy.TestApp
import ru.itmo.nemat.weezzy.fail
import ru.itmo.nemat.weezzy.noContent
import ru.itmo.nemat.weezzy.notification.NotificationProfileTarget
import ru.itmo.nemat.weezzy.notification.unread
import ru.itmo.nemat.weezzy.ok
import ru.itmo.nemat.weezzy.runViewModelTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class NotificationsViewModelTest {

    private val listPath = "/api/notifications/me"
    private val readAllPath = "/api/notifications/me/read-all"

    @Test
    fun firstPageLoadsAndMorePagesAreAppendedWithoutDuplicates() = runViewModelTest {
        val app = TestApp()
        app.backend.on(HttpMethod.Get, listPath) { request ->
            when (request.data.url.parameters["cursor"]) {
                null -> ok(page(listOf(like("n1"), like("n2")), nextCursor = "c2"))
                else -> ok(page(listOf(like("n2"), like("n3"))))
            }
        }
        val viewModel = NotificationsViewModel(app.notificationRepository)

        viewModel.refresh()
        runCurrent()
        assertEquals(listOf("n1", "n2"), viewModel.state.value.notifications.map { it.id })
        assertFalse(viewModel.state.value.loading)
        assertEquals("c2", viewModel.state.value.nextCursor)

        viewModel.loadMore()
        viewModel.loadMore()
        runCurrent()

        assertEquals(listOf("n1", "n2", "n3"), viewModel.state.value.notifications.map { it.id })
        assertNull(viewModel.state.value.nextCursor)
        assertEquals(2, app.backend.calls(HttpMethod.Get, listPath).size)
        val request = app.backend.calls(HttpMethod.Get, listPath).last()
        assertEquals("c2", request.data.url.parameters["cursor"])
        assertEquals("20", request.data.url.parameters["limit"])
    }

    @Test
    fun emptyListAndErrorsAreReported() = runViewModelTest {
        val app = TestApp()
        var response = fail(500)
        app.backend.on(HttpMethod.Get, listPath) { response }
        val viewModel = NotificationsViewModel(app.notificationRepository)

        viewModel.refresh()
        runCurrent()
        assertEquals("Сервер временно недоступен. Попробуйте позже", viewModel.state.value.error)
        assertFalse(viewModel.state.value.empty)

        response = ok(page(emptyList()))
        viewModel.refresh()
        runCurrent()
        assertNull(viewModel.state.value.error)
        assertTrue(viewModel.state.value.empty)
    }

    @Test
    fun failedNextPageKeepsLoadedNotifications() = runViewModelTest {
        val app = TestApp()
        app.backend.on(HttpMethod.Get, listPath) { request ->
            if (request.data.url.parameters["cursor"] == null) {
                ok(page(listOf(like("n1")), nextCursor = "c2"))
            } else {
                throw IOException("offline")
            }
        }
        val viewModel = NotificationsViewModel(app.notificationRepository)
        viewModel.refresh()
        runCurrent()

        viewModel.loadMore()
        runCurrent()

        assertEquals(listOf("n1"), viewModel.state.value.notifications.map { it.id })
        assertEquals("c2", viewModel.state.value.nextCursor)
        assertNotNull(viewModel.state.value.error)
        assertFalse(viewModel.state.value.loadingMore)
    }

    @Test
    fun clickOnUnreadLikeMarksItReadAndOpensProfile() = runViewModelTest {
        val app = TestApp()
        app.backend.on(HttpMethod.Get, listPath, ok(page(listOf(like("n1"), match("n2")))))
        app.backend.on(HttpMethod.Patch, "/api/notifications/me/n1/read", ok(like("n1", read = true)))
        val viewModel = loaded(app)

        val first = viewModel.state.value.notifications.first()
        viewModel.onNotificationClick(first)
        viewModel.onNotificationClick(first)
        assertEquals(NotificationProfileTarget("p-n1", matched = false), viewModel.state.value.openProfile)
        runCurrent()

        assertEquals(1, app.backend.calls(HttpMethod.Patch, "/api/notifications/me/n1/read").size)
        assertFalse(viewModel.state.value.notifications.first().unread)
        assertTrue(viewModel.state.value.notifications.last().unread)
        viewModel.onProfileOpened()
        assertNull(viewModel.state.value.openProfile)

        viewModel.onNotificationClick(viewModel.state.value.notifications.last().copy(readAt = "2026"))
        runCurrent()
        assertEquals(NotificationProfileTarget("p-n2", matched = true), viewModel.state.value.openProfile)
        assertEquals(1, app.backend.requests.count { it.method == HttpMethod.Patch })
    }

    @Test
    fun notificationWithoutProfileIsOnlyMarkedRead() = runViewModelTest {
        val app = TestApp()
        app.backend.on(HttpMethod.Get, listPath, ok(page(listOf(sanction("n1")))))
        app.backend.on(HttpMethod.Patch, "/api/notifications/me/n1/read", ok(sanction("n1", read = true)))
        val viewModel = loaded(app)

        viewModel.onNotificationClick(viewModel.state.value.notifications.single())
        runCurrent()

        assertNull(viewModel.state.value.openProfile)
        assertFalse(viewModel.state.value.notifications.single().unread)
    }

    @Test
    fun failedReadKeepsNotificationUnreadAndShowsError() = runViewModelTest {
        val app = TestApp()
        app.backend.on(HttpMethod.Get, listPath, ok(page(listOf(like("n1")))))
        app.backend.on(HttpMethod.Patch, "/api/notifications/me/n1/read", fail(500))
        val viewModel = loaded(app)

        viewModel.onNotificationClick(viewModel.state.value.notifications.single())
        runCurrent()

        assertTrue(viewModel.state.value.notifications.single().unread)
        assertEquals("Сервер временно недоступен. Попробуйте позже", viewModel.state.value.actionError)
        assertEquals(NotificationProfileTarget("p-n1", matched = false), viewModel.state.value.openProfile)

        app.backend.on(HttpMethod.Patch, "/api/notifications/me/n1/read", ok(like("n1", read = true)))
        viewModel.onNotificationClick(viewModel.state.value.notifications.single())
        assertNull(viewModel.state.value.actionError)
        runCurrent()
        assertFalse(viewModel.state.value.notifications.single().unread)
    }

    @Test
    fun markAllAsReadMarksLoadedNotificationsOnce() = runViewModelTest {
        val app = TestApp()
        app.backend.on(HttpMethod.Get, listPath, ok(page(listOf(like("n1"), sanction("n2", read = true)))))
        app.backend.on(HttpMethod.Patch, readAllPath, noContent())
        val viewModel = loaded(app)
        assertTrue(viewModel.state.value.hasUnread)

        viewModel.markAllAsRead()
        viewModel.markAllAsRead()
        assertTrue(viewModel.state.value.markingAll)
        runCurrent()

        assertEquals(1, app.backend.calls(HttpMethod.Patch, readAllPath).size)
        assertFalse(viewModel.state.value.markingAll)
        assertFalse(viewModel.state.value.hasUnread)
        assertEquals("2026-12-18T12:00:00", viewModel.state.value.notifications.last().readAt)
    }

    @Test
    fun failedMarkAllKeepsUnreadAndShowsError() = runViewModelTest {
        val app = TestApp()
        app.backend.on(HttpMethod.Get, listPath, ok(page(listOf(like("n1")))))
        app.backend.on(HttpMethod.Patch, readAllPath) { throw IOException("offline") }
        val viewModel = loaded(app)

        viewModel.markAllAsRead()
        runCurrent()

        assertTrue(viewModel.state.value.hasUnread)
        assertFalse(viewModel.state.value.markingAll)
        assertEquals(
            "Нет соединения с сервером. Проверьте интернет и попробуйте ещё раз",
            viewModel.state.value.actionError,
        )
    }

    private fun TestScope.loaded(app: TestApp): NotificationsViewModel {
        val viewModel = NotificationsViewModel(app.notificationRepository)
        viewModel.refresh()
        runCurrent()
        return viewModel
    }
}

private fun readAt(read: Boolean) = if (read) ""","readAt":"2026-12-18T12:00:00"""" else ""

private fun like(id: String, read: Boolean = false) =
    """{"id":"$id","type":"NEW_LIKE","payload":{},"createdAt":"2026-12-18T10:00:00"${readAt(read)},""" +
        """"profile":{"profileId":"p-$id","displayName":"Anna"}}"""

private fun match(id: String) =
    """{"id":"$id","type":"NEW_MATCH","payload":{},"createdAt":"2026-12-18T10:00:00",""" +
        """"profile":{"profileId":"p-$id","displayName":"Boris"}}"""

private fun sanction(id: String, read: Boolean = false) =
    """{"id":"$id","type":"ADMIN_SANCTION","payload":{"type":"TEMPORARY_SUSPENSION"},""" +
        """"createdAt":"2026-12-18T10:00:00"${readAt(read)}}"""

private fun page(items: List<String>, nextCursor: String? = null) =
    """{"content":[${items.joinToString(",")}]""" +
        (nextCursor?.let { ""","nextCursor":"$it"}""" } ?: "}")
