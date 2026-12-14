package ru.itmo.nemat.weezzy.connection

import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import kotlinx.io.IOException
import ru.itmo.nemat.weezzy.TestApp
import ru.itmo.nemat.weezzy.fail
import ru.itmo.nemat.weezzy.network.AppError
import ru.itmo.nemat.weezzy.noContent
import ru.itmo.nemat.weezzy.ok
import ru.itmo.nemat.weezzy.recommendation.voteJson
import ru.itmo.nemat.weezzy.runViewModelTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class ConnectionRepositoryTest {

    private val path = "/api/votes/p1"

    @Test
    fun voteSendsOnlyActionAndReportsMatch() = runViewModelTest {
        val app = TestApp()
        app.backend.on(HttpMethod.Post, path, ok(voteJson("p1", matched = true)))

        val result = app.connectionRepository.vote("p1", ProfileVoteAction.LIKE).getOrThrow()

        assertTrue(result.matched)
        val request = app.backend.calls(HttpMethod.Post, path).single()
        assertEquals("""{"action":"LIKE"}""", request.body)
        assertEquals("Bearer a1", request.data.headers[HttpHeaders.Authorization])
    }

    @Test
    fun missingMatchedFlagMeansNoMatch() = runViewModelTest {
        val app = TestApp()
        app.backend.on(
            HttpMethod.Post,
            path,
            ok("""{"sourceProfileId":"me","targetProfileId":"p1","action":"PASS"}"""),
        )

        val result = app.connectionRepository.vote("p1", ProfileVoteAction.PASS).getOrThrow()

        assertFalse(result.matched)
        assertEquals("""{"action":"PASS"}""", app.backend.requests.single().body)
    }

    @Test
    fun errorsAreMappedAndUnavailableTargetsRecognized() = runViewModelTest {
        listOf(400, 403, 404, 409, 500).forEach { status ->
            val app = TestApp()
            app.backend.on(HttpMethod.Post, path, fail(status))
            val error = app.connectionRepository.vote("p1", ProfileVoteAction.LIKE).exceptionOrNull()
            assertEquals(status, assertIs<AppError.Http>(error).status)
            assertEquals(status in setOf(403, 404, 409), ConnectionErrors.isTargetUnavailable(error))
        }
        val offline = TestApp()
        offline.backend.on(HttpMethod.Post, path) { throw IOException("offline") }
        val error = offline.connectionRepository.vote("p1", ProfileVoteAction.LIKE).exceptionOrNull()
        assertIs<AppError.Network>(error)
        assertFalse(ConnectionErrors.isTargetUnavailable(error))
    }

    @Test
    fun removeVoteSendsDeleteWithoutBody() = runViewModelTest {
        val app = TestApp()
        app.backend.on(HttpMethod.Delete, path, noContent())

        assertTrue(app.connectionRepository.removeVote("p1").isSuccess)

        val request = app.backend.requests.single()
        assertEquals(HttpMethod.Delete, request.method)
        assertEquals(path, request.path)
        assertEquals("", request.body)
        assertEquals("Bearer a1", request.data.headers[HttpHeaders.Authorization])
    }

    @Test
    fun removeVoteErrorsAreMapped() = runViewModelTest {
        listOf(400, 401, 403, 404, 409, 500).forEach { status ->
            val app = TestApp()
            app.backend.on(HttpMethod.Post, "/api/auth/refresh", fail(401))
            app.backend.on(HttpMethod.Delete, path, fail(status))
            val error = app.connectionRepository.removeVote("p1").exceptionOrNull()
            assertEquals(status, assertIs<AppError.Http>(error).status)
        }
        val offline = TestApp()
        offline.backend.on(HttpMethod.Delete, path) { throw IOException("offline") }
        assertIs<AppError.Network>(offline.connectionRepository.removeVote("p1").exceptionOrNull())
    }
}
