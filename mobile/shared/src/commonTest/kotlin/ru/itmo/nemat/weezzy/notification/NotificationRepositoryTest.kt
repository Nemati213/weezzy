package ru.itmo.nemat.weezzy.notification

import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.io.IOException
import kotlinx.serialization.json.jsonPrimitive
import ru.itmo.nemat.weezzy.TestApp
import ru.itmo.nemat.weezzy.fail
import ru.itmo.nemat.weezzy.network.AppError
import ru.itmo.nemat.weezzy.network.WeezzyJson
import ru.itmo.nemat.weezzy.noContent
import ru.itmo.nemat.weezzy.ok
import ru.itmo.nemat.weezzy.runViewModelTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NotificationRepositoryTest {

    private val countPath = "/api/notifications/me/unread-count"
    private val listPath = "/api/notifications/me"
    private val readAllPath = "/api/notifications/me/read-all"

    @Test
    fun unreadCountIsRequestedWithAccessToken() = runViewModelTest {
        val app = TestApp()
        app.backend.on(HttpMethod.Get, countPath, ok("""{"count":12}"""))

        assertEquals(12L, app.notificationRepository.unreadCount().getOrThrow())

        val request = app.backend.calls(HttpMethod.Get, countPath).single()
        assertEquals("Bearer a1", request.data.headers[HttpHeaders.Authorization])
    }

    @Test
    fun notificationsPassCursorAndLimitAndParseCards() = runViewModelTest {
        val app = TestApp()
        app.backend.on(HttpMethod.Get, listPath, ok(page(likeJson, teamJson, lunchJson, nextCursor = "c2")))

        val page = app.notificationRepository.notifications("c1", 20).getOrThrow()

        val (like, team, lunch) = page.content
        assertEquals("NEW_LIKE", like.type)
        assertEquals("p1", like.profile?.profileId)
        assertEquals("Anna", like.profile?.displayName)
        assertEquals("https://cdn.test/p1.jpg", like.profile?.photo?.downloadUrl)
        assertNull(like.readAt)
        assertEquals("p1", like.payload["sourceProfileId"]?.jsonPrimitive?.content)
        assertEquals("Rocket", team.team?.name)
        assertEquals("Backend", team.team?.positionName)
        assertNull(team.profile?.photo)
        assertEquals("2026-12-18T10:00:00", team.readAt)
        assertEquals("Kronverksky", lunch.location?.name)
        assertEquals("CASUAL_CHAT", lunch.payload["topic"]?.jsonPrimitive?.content)
        assertEquals("c2", page.nextCursor)
        val request = app.backend.calls(HttpMethod.Get, listPath).single()
        assertEquals("20", request.data.url.parameters["limit"])
        assertEquals("c1", request.data.url.parameters["cursor"])
        assertEquals("Bearer a1", request.data.headers[HttpHeaders.Authorization])
    }

    @Test
    fun firstPageHasNoCursorAndUnknownTypeIsKept() = runViewModelTest {
        val app = TestApp()
        app.backend.on(
            HttpMethod.Get,
            listPath,
            ok(page("""{"id":"n9","type":"SOMETHING_NEW","payload":{},"createdAt":"2026-12-18T10:00:00"}""")),
        )

        val page = app.notificationRepository.notifications(null, 20).getOrThrow()

        val notification = page.content.single()
        assertEquals("SOMETHING_NEW", notification.type)
        assertNull(notification.profile)
        assertNull(notification.team)
        assertNull(notification.location)
        assertNull(page.nextCursor)
        assertNull(app.backend.requests.single().data.url.parameters["cursor"])
    }

    @Test
    fun markAsReadPatchesUnreadNotificationAndReportsEvent() = runViewModelTest {
        val app = TestApp()
        val events = collectEvents(app)
        app.backend.on(HttpMethod.Patch, "/api/notifications/me/n1/read", ok(read(likeJson)))

        val result = app.notificationRepository.markAsRead(notification(likeJson)).getOrThrow()
        runCurrent()

        assertEquals("2026-12-18T12:00:00", result.readAt)
        assertEquals("Anna", result.profile?.displayName)
        val request = app.backend.calls(HttpMethod.Patch, "/api/notifications/me/n1/read").single()
        assertEquals("", request.body)
        assertEquals("Bearer a1", request.data.headers[HttpHeaders.Authorization])
        assertEquals(listOf<NotificationReadEvent>(NotificationReadEvent.One), events)
    }

    @Test
    fun alreadyReadNotificationIsNotSentAgain() = runViewModelTest {
        val app = TestApp()
        val events = collectEvents(app)
        val readNotification = notification(teamJson)

        val result = app.notificationRepository.markAsRead(readNotification).getOrThrow()
        runCurrent()

        assertEquals(readNotification, result)
        assertTrue(app.backend.requests.isEmpty())
        assertTrue(events.isEmpty())
    }

    @Test
    fun markAllAsReadPatchesAndReportsEvent() = runViewModelTest {
        val app = TestApp()
        val events = collectEvents(app)
        app.backend.on(HttpMethod.Patch, readAllPath, noContent())

        assertTrue(app.notificationRepository.markAllAsRead().isSuccess)
        runCurrent()

        assertEquals("", app.backend.calls(HttpMethod.Patch, readAllPath).single().body)
        assertEquals(listOf<NotificationReadEvent>(NotificationReadEvent.All), events)
    }

    @Test
    fun backendErrorsAreMappedToAppErrorWithoutEvents() = runViewModelTest {
        listOf(400, 403, 404, 409, 500).forEach { status ->
            val app = TestApp()
            val events = collectEvents(app)
            app.backend.on(HttpMethod.Get, countPath, fail(status))
            app.backend.on(HttpMethod.Get, listPath, fail(status))
            app.backend.on(HttpMethod.Patch, "/api/notifications/me/n1/read", fail(status))
            app.backend.on(HttpMethod.Patch, readAllPath, fail(status))
            val repository = app.notificationRepository

            listOf(
                repository.unreadCount().exceptionOrNull(),
                repository.notifications(null, 20).exceptionOrNull(),
                repository.markAsRead(notification(likeJson)).exceptionOrNull(),
                repository.markAllAsRead().exceptionOrNull(),
            ).forEach { error -> assertEquals(status, assertIs<AppError.Http>(error).status) }
            runCurrent()
            assertTrue(events.isEmpty())
        }
    }

    @Test
    fun rejectedRefreshAfterUnauthorizedIsReported() = runViewModelTest {
        val app = TestApp()
        app.backend.on(HttpMethod.Get, listPath, fail(401))
        app.backend.on(HttpMethod.Post, "/api/auth/refresh", fail(401))

        val error = app.notificationRepository.notifications(null, 20).exceptionOrNull()

        assertEquals(401, assertIs<AppError.Http>(error).status)
    }

    @Test
    fun networkFailureIsReported() = runViewModelTest {
        val app = TestApp()
        val events = collectEvents(app)
        app.backend.on(HttpMethod.Get, countPath) { throw IOException("offline") }
        app.backend.on(HttpMethod.Get, listPath) { throw IOException("offline") }
        app.backend.on(HttpMethod.Patch, "/api/notifications/me/n1/read") { throw IOException("offline") }
        app.backend.on(HttpMethod.Patch, readAllPath) { throw IOException("offline") }
        val repository = app.notificationRepository

        assertIs<AppError.Network>(repository.unreadCount().exceptionOrNull())
        assertIs<AppError.Network>(repository.notifications(null, 20).exceptionOrNull())
        assertIs<AppError.Network>(repository.markAsRead(notification(likeJson)).exceptionOrNull())
        assertIs<AppError.Network>(repository.markAllAsRead().exceptionOrNull())
        runCurrent()
        assertTrue(events.isEmpty())
    }

    private fun TestScope.collectEvents(app: TestApp): List<NotificationReadEvent> {
        val events = mutableListOf<NotificationReadEvent>()
        backgroundScope.launch { app.notificationRepository.readEvents.collect { events += it } }
        runCurrent()
        return events
    }
}

private const val photoJson =
    """{"id":"ph1","downloadUrl":"https://cdn.test/p1.jpg","contentType":"image/jpeg",""" +
        """"sizeBytes":100,"position":0,"avatar":true}"""

private const val likeJson =
    """{"id":"n1","type":"NEW_LIKE","payload":{"sourceProfileId":"p1"},""" +
        """"createdAt":"2026-12-18T11:00:00",""" +
        """"profile":{"profileId":"p1","displayName":"Anna","photo":$photoJson}}"""

private const val teamJson =
    """{"id":"n2","type":"TEAM_INVITATION_ACCEPTED","payload":{"invitationId":"i1"},""" +
        """"readAt":"2026-12-18T10:00:00","createdAt":"2026-12-18T09:00:00",""" +
        """"profile":{"profileId":"p2","displayName":"Ivan","photo":null},""" +
        """"team":{"teamId":"t1","name":"Rocket","positionId":"tp1","positionName":"Backend"},""" +
        """"location":null}"""

private const val lunchJson =
    """{"id":"n3","type":"LUNCH_GROUP_FORMED","payload":{"locationId":"l1","topic":"CASUAL_CHAT"},""" +
        """"createdAt":"2026-12-18T08:00:00","location":{"locationId":"l1","name":"Kronverksky"}}"""

private fun page(vararg items: String, nextCursor: String? = null) =
    """{"content":[${items.joinToString(",")}]""" +
        (nextCursor?.let { ""","nextCursor":"$it"}""" } ?: "}")

private fun read(json: String) = json.replaceFirst("{", """{"readAt":"2026-12-18T12:00:00",""")

private fun notification(json: String): NotificationResponse = WeezzyJson.decodeFromString(json)
