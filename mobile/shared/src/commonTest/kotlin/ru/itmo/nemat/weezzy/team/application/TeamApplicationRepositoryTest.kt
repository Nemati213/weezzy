package ru.itmo.nemat.weezzy.team.application

import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import kotlinx.io.IOException
import ru.itmo.nemat.weezzy.TestApp
import ru.itmo.nemat.weezzy.created
import ru.itmo.nemat.weezzy.fail
import ru.itmo.nemat.weezzy.network.AppError
import ru.itmo.nemat.weezzy.ok
import ru.itmo.nemat.weezzy.runViewModelTest
import ru.itmo.nemat.weezzy.team.teamApplicationJson
import ru.itmo.nemat.weezzy.team.teamApplicationPageJson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TeamApplicationRepositoryTest {

    private val sendPath = "/api/team-request-positions/rp1/applications"
    private val ownPath = "/api/team-applications/me"
    private val applicationPath = "/api/team-applications/a1"
    private val withdrawPath = "$applicationPath/withdraw"

    @Test
    fun sendUsesRequestPositionAndTrimsMessage() = runViewModelTest {
        val app = TestApp()
        app.backend.on(
            HttpMethod.Post,
            sendPath,
            created(teamApplicationJson("a1", message = "Помогу с дизайном")),
        )

        val application = app.teamApplicationRepository.send("rp1", "  Помогу с дизайном\n").getOrThrow()

        assertEquals("a1", application.id)
        assertEquals("rp1", application.positionId)
        assertEquals("tp1", application.teamPositionId)
        assertEquals("Team a1", application.teamName)
        assertEquals("Position a1", application.positionName)
        assertEquals("Помогу с дизайном", application.message)
        assertEquals(TeamApplicationStatus.PENDING, application.status)
        assertNull(application.resolvedAt)
        val request = app.backend.requests.single()
        assertEquals("""{"message":"Помогу с дизайном"}""", request.body)
        assertEquals("Bearer a1", request.data.headers[HttpHeaders.Authorization])
    }

    @Test
    fun blankMessageIsOmitted() = runViewModelTest {
        listOf("", "  \n").forEach { message ->
            val app = TestApp()
            app.backend.on(HttpMethod.Post, sendPath, created(teamApplicationJson("a1")))

            val application = app.teamApplicationRepository.send("rp1", message).getOrThrow()

            assertNull(application.message)
            assertEquals("{}", app.backend.requests.single().body)
        }
    }

    @Test
    fun withdrawSendsNoBodyAndReturnsResolvedApplication() = runViewModelTest {
        val app = TestApp()
        app.backend.on(
            HttpMethod.Post,
            withdrawPath,
            ok(teamApplicationJson("a1", "WITHDRAWN", resolvedAt = "2026-12-25T13:00:00")),
        )

        val application = app.teamApplicationRepository.withdraw("a1").getOrThrow()

        assertEquals(TeamApplicationStatus.WITHDRAWN, application.status)
        assertEquals("2026-12-25T13:00:00", application.resolvedAt)
        val request = app.backend.requests.single()
        assertEquals("", request.body)
        assertEquals("Bearer a1", request.data.headers[HttpHeaders.Authorization])
    }

    @Test
    fun withdrawOfDecidedApplicationReturnsDecision() = runViewModelTest {
        val app = TestApp()
        app.backend.on(HttpMethod.Post, withdrawPath, fail(409))
        app.backend.on(HttpMethod.Get, applicationPath, ok(teamApplicationJson("a1", "ACCEPTED")))

        val application = app.teamApplicationRepository.withdraw("a1").getOrThrow()

        assertEquals(TeamApplicationStatus.ACCEPTED, application.status)
    }

    @Test
    fun withdrawKeepsConflictWhenDecisionIsUnknown() = runViewModelTest {
        val app = TestApp()
        app.backend.on(HttpMethod.Post, withdrawPath, fail(409))
        app.backend.on(HttpMethod.Get, applicationPath) { throw IOException("offline") }

        val error = app.teamApplicationRepository.withdraw("a1").exceptionOrNull()

        assertEquals(409, assertIs<AppError.Http>(error).status)
    }

    @Test
    fun applicationIsReadWithEveryStatus() = runViewModelTest {
        TeamApplicationStatus.entries.forEach { status ->
            val app = TestApp()
            app.backend.on(HttpMethod.Get, applicationPath, ok(teamApplicationJson("a1", status.name)))

            assertEquals(status, app.teamApplicationRepository.application("a1").getOrThrow().status)
            val request = app.backend.requests.single()
            assertEquals("Bearer a1", request.data.headers[HttpHeaders.Authorization])
        }
    }

    @Test
    fun ownApplicationsPassStatusAndPage() = runViewModelTest {
        val app = TestApp()
        app.backend.on(
            HttpMethod.Get,
            ownPath,
            ok(
                teamApplicationPageJson(
                    listOf(teamApplicationJson("a1"), teamApplicationJson("a2")),
                    page = 1,
                    hasNext = true,
                ),
            ),
        )

        val page = app.teamApplicationRepository
            .ownApplications(TeamApplicationStatus.PENDING, page = 1, size = 20).getOrThrow()

        assertEquals(listOf("a1", "a2"), page.content.map { it.id })
        assertTrue(page.hasNext)
        val request = app.backend.requests.single().data
        assertEquals("PENDING", request.url.parameters["status"])
        assertEquals("1", request.url.parameters["page"])
        assertEquals("20", request.url.parameters["size"])
        assertEquals("Bearer a1", request.headers[HttpHeaders.Authorization])
    }

    @Test
    fun ownApplicationsWithoutStatusReturnWholeHistory() = runViewModelTest {
        val app = TestApp()
        app.backend.on(HttpMethod.Get, ownPath, ok(teamApplicationPageJson(emptyList())))

        val page = app.teamApplicationRepository.ownApplications(null, page = 0, size = 20).getOrThrow()

        assertEquals(emptyList(), page.content)
        assertFalse(page.hasNext)
        assertFalse("status" in app.backend.requests.single().data.url.parameters)
    }

    @Test
    fun pendingApplicationIsSearchedByRequestPositionOnEveryPage() = runViewModelTest {
        val app = TestApp()
        app.backend.on(HttpMethod.Get, ownPath) { request ->
            val page = request.data.url.parameters["page"]?.toInt() ?: 0
            ok(
                teamApplicationPageJson(
                    listOf(teamApplicationJson("a$page", positionId = "rp$page")),
                    page = page,
                    hasNext = page < 2,
                ),
            )
        }

        assertEquals("a1", app.teamApplicationRepository.findPending("rp1").getOrThrow()?.id)
        assertEquals(2, app.backend.requests.size)
        assertNull(app.teamApplicationRepository.findPending("tp1").getOrThrow())

        val pages = app.backend.requests.map { it.data.url.parameters["page"] }
        assertEquals(listOf<String?>("0", "1", "0", "1", "2"), pages)
        assertTrue(app.backend.requests.all { it.data.url.parameters["status"] == "PENDING" })
    }

    @Test
    fun pendingIdsAreCollectedFromEveryPage() = runViewModelTest {
        val app = TestApp()
        app.backend.on(HttpMethod.Get, ownPath) { request ->
            val page = request.data.url.parameters["page"]?.toInt() ?: 0
            ok(
                teamApplicationPageJson(
                    listOf(teamApplicationJson("a$page")), page = page, hasNext = page < 2,
                ),
            )
        }

        assertEquals(setOf("a0", "a1", "a2"), app.teamApplicationRepository.pendingIds().getOrThrow())
        assertTrue(app.backend.requests.all { it.data.url.parameters["status"] == "PENDING" })
    }

    @Test
    fun backendErrorsAreMapped() = runViewModelTest {
        listOf(400, 401, 403, 404, 409, 500).forEach { status ->
            operations.forEach { (method, path, call) ->
                val app = TestApp()
                app.backend.on(HttpMethod.Post, "/api/auth/refresh", fail(401))
                app.backend.on(method, path, fail(status))
                val error = call(app.teamApplicationRepository).exceptionOrNull()
                assertEquals(status, assertIs<AppError.Http>(error).status)
                assertEquals(1, app.backend.calls(method, path).size)
            }
        }
    }

    @Test
    fun networkErrorsAreMapped() = runViewModelTest {
        operations.forEach { (method, path, call) ->
            val app = TestApp()
            app.backend.on(method, path) { throw IOException("offline") }
            assertIs<AppError.Network>(call(app.teamApplicationRepository).exceptionOrNull())
        }
    }

    private data class Operation(
        val method: HttpMethod,
        val path: String,
        val call: suspend (TeamApplicationRepository) -> Result<*>,
    )

    private val operations = listOf(
        Operation(HttpMethod.Post, sendPath) { it.send("rp1", "") },
        Operation(HttpMethod.Post, withdrawPath) { it.withdraw("a1") },
        Operation(HttpMethod.Get, applicationPath) { it.application("a1") },
        Operation(HttpMethod.Get, ownPath) { it.ownApplications(null, page = 0, size = 20) },
        Operation(HttpMethod.Get, ownPath) { it.findPending("rp1") },
        Operation(HttpMethod.Get, ownPath) { it.pendingIds() },
    )
}
