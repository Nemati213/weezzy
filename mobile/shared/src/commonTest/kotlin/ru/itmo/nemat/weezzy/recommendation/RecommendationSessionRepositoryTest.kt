package ru.itmo.nemat.weezzy.recommendation

import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import kotlinx.io.IOException
import ru.itmo.nemat.weezzy.TestApp
import ru.itmo.nemat.weezzy.connection.ProfileVoteAction
import ru.itmo.nemat.weezzy.created
import ru.itmo.nemat.weezzy.fail
import ru.itmo.nemat.weezzy.network.AppError
import ru.itmo.nemat.weezzy.noContent
import ru.itmo.nemat.weezzy.ok
import ru.itmo.nemat.weezzy.runViewModelTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RecommendationSessionRepositoryTest {

    private val sessionsPath = "/api/recommendations/me/sessions"
    private val sessionPath = "$sessionsPath/s1"
    private val impressionsPath = "$sessionPath/impressions"
    private val requestId = "00000000-0000-4000-8000-000000000001"

    @Test
    fun createSendsRequestIdWithPageSizeAndParsesFirstPage() = runViewModelTest {
        val app = TestApp()
        app.backend.on(
            HttpMethod.Post,
            sessionsPath,
            created(
                sessionPageJson(
                    items = listOf(
                        sessionItemJson("p1"),
                        sessionItemJson("p2", myVote = "LIKE", matched = true),
                        sessionItemJson("p3", myVote = "PASS"),
                    ),
                    nextCursor = "c1",
                    snapshotLimited = true,
                ),
            ),
        )

        val page = app.recommendationRepository.createSession(requestId, 10).getOrThrow()

        assertEquals("s1", page.sessionId)
        assertTrue(page.snapshotLimited)
        assertEquals("c0", page.pageCursor)
        assertEquals("c1", page.nextCursor)
        assertNull(page.previousCursor)
        assertEquals(listOf("e-p1", "e-p2", "e-p3"), page.items.map { it.entryId })
        assertEquals(
            listOf(null, ProfileVoteAction.LIKE, ProfileVoteAction.PASS),
            page.items.map { it.myVote },
        )
        assertEquals(listOf(false, true, false), page.items.map { it.matched })
        assertEquals("Person p1", page.items.first().profile.displayName)
        assertEquals(listOf("Найти команду"), page.items.first().matchedGoals)
        val request = app.backend.requests.single()
        assertEquals("""{"clientRequestId":"$requestId","pageSize":10}""", request.body)
        assertEquals("Bearer a1", request.data.headers[HttpHeaders.Authorization])
    }

    @Test
    fun repeatedCreateReturnsExistingSession() = runViewModelTest {
        val app = TestApp()
        app.backend.on(HttpMethod.Post, sessionsPath, ok(sessionPageJson(emptyList())))

        val page = app.recommendationRepository.createSession(requestId, 10).getOrThrow()

        assertEquals("s1", page.sessionId)
        assertEquals(emptyList(), page.items)
        assertNull(page.nextCursor)
        assertFalse(page.snapshotLimited)
    }

    @Test
    fun pageSendsCursorAndKeepsNeighboursOfEmptyWindow() = runViewModelTest {
        val app = TestApp()
        app.backend.on(
            HttpMethod.Get,
            sessionPath,
            ok(
                sessionPageJson(
                    items = emptyList(),
                    pageCursor = "c1",
                    nextCursor = "c2",
                    previousCursor = "c0",
                ),
            ),
        )

        val page = app.recommendationRepository.sessionPage("s1", "abc+/=").getOrThrow()

        assertEquals(emptyList(), page.items)
        assertEquals("c1", page.pageCursor)
        assertEquals("c2", page.nextCursor)
        assertEquals("c0", page.previousCursor)
        val request = app.backend.requests.single().data
        assertEquals("abc+/=", request.url.parameters["cursor"])
        assertEquals("Bearer a1", request.headers[HttpHeaders.Authorization])
    }

    @Test
    fun impressionsSendEntryIdsOfSession() = runViewModelTest {
        val app = TestApp()
        app.backend.on(HttpMethod.Post, impressionsPath, noContent())

        val result = app.recommendationRepository.recordImpressions("s1", listOf("e1", "e2"))

        assertTrue(result.isSuccess)
        val request = app.backend.requests.single()
        assertEquals("""{"entryIds":["e1","e2"]}""", request.body)
        assertEquals("Bearer a1", request.data.headers[HttpHeaders.Authorization])
    }

    @Test
    fun backendErrorsAreMapped() = runViewModelTest {
        listOf(400, 401, 403, 404, 409, 500).forEach { status ->
            operations.forEach { (method, path, call) ->
                val app = TestApp()
                app.backend.on(HttpMethod.Post, "/api/auth/refresh", fail(401))
                app.backend.on(method, path, fail(status))
                val error = call(app.recommendationRepository).exceptionOrNull()
                assertEquals(status, assertIs<AppError.Http>(error).status)
            }
        }
    }

    @Test
    fun networkErrorsAreMapped() = runViewModelTest {
        operations.forEach { (method, path, call) ->
            val app = TestApp()
            app.backend.on(method, path) { throw IOException("offline") }
            assertIs<AppError.Network>(call(app.recommendationRepository).exceptionOrNull())
        }
    }

    private data class Operation(
        val method: HttpMethod,
        val path: String,
        val call: suspend (RecommendationRepository) -> Result<*>,
    )

    private val operations = listOf(
        Operation(HttpMethod.Post, sessionsPath) { it.createSession(requestId, 10) },
        Operation(HttpMethod.Get, sessionPath) { it.sessionPage("s1", "c1") },
        Operation(HttpMethod.Post, impressionsPath) { it.recordImpressions("s1", listOf("e1")) },
    )
}
