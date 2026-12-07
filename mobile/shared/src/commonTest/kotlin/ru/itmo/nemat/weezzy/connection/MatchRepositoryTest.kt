package ru.itmo.nemat.weezzy.connection

import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import kotlinx.io.IOException
import ru.itmo.nemat.weezzy.TestApp
import ru.itmo.nemat.weezzy.fail
import ru.itmo.nemat.weezzy.network.AppError
import ru.itmo.nemat.weezzy.noContent
import ru.itmo.nemat.weezzy.ok
import ru.itmo.nemat.weezzy.recommendation.matchPage
import ru.itmo.nemat.weezzy.recommendation.profileJson
import ru.itmo.nemat.weezzy.runViewModelTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MatchRepositoryTest {

    @Test
    fun matchesPassCursorAndLimitAndParseContacts() = runViewModelTest {
        val app = TestApp()
        app.backend.on(HttpMethod.Get, "/api/matches", ok(matchPage(listOf("p1", "p2"), nextCursor = "c2")))

        val page = app.connectionRepository.matches("c1", 20).getOrThrow()

        assertEquals(listOf("p1", "p2"), page.content.map { it.matchedProfile.id })
        assertEquals("tg_p1", page.content.first().matchedProfile.telegram)
        assertEquals("c2", page.nextCursor)
        val request = app.backend.requests.single()
        assertEquals("20", request.data.url.parameters["limit"])
        assertEquals("c1", request.data.url.parameters["cursor"])
        assertEquals("Bearer a1", request.data.headers[HttpHeaders.Authorization])
    }

    @Test
    fun firstMatchesPageHasNoCursor() = runViewModelTest {
        val app = TestApp()
        app.backend.on(HttpMethod.Get, "/api/matches", ok(matchPage(emptyList())))

        val page = app.connectionRepository.matches(null, 20).getOrThrow()

        assertTrue(page.content.isEmpty())
        assertNull(page.nextCursor)
        assertNull(app.backend.requests.single().data.url.parameters["cursor"])
    }

    @Test
    fun unmatchTreatsMissingMatchAsSuccess() = runViewModelTest {
        val app = TestApp()
        app.backend.on(HttpMethod.Delete, "/api/matches/p1", noContent())
        app.backend.on(HttpMethod.Delete, "/api/matches/p2", fail(404, "Match not found"))
        app.backend.on(HttpMethod.Delete, "/api/matches/p3", fail(409, "Cannot interact with deleted profile"))

        assertTrue(app.connectionRepository.unmatch("p1").isSuccess)
        assertTrue(app.connectionRepository.unmatch("p2").isSuccess)
        val error = app.connectionRepository.unmatch("p3").exceptionOrNull()
        assertEquals(409, assertIs<AppError.Http>(error).status)
        assertEquals(ConnectionErrors.PROFILE_DELETED, ConnectionErrors.profileAction(error))
    }

    @Test
    fun blockPostsWithoutBodyAndMapsErrors() = runViewModelTest {
        val app = TestApp()
        app.backend.on(HttpMethod.Post, "/api/blocks/p1", ok("""{"blockedProfile":${profileJson("p1")}}"""))
        app.backend.on(HttpMethod.Post, "/api/blocks/p2", fail(404))
        app.backend.on(HttpMethod.Post, "/api/blocks/p3", fail(400))

        assertTrue(app.connectionRepository.block("p1").isSuccess)
        assertEquals("", app.backend.calls(HttpMethod.Post, "/api/blocks/p1").single().body)
        val unavailable = assertIs<AppError.Http>(app.connectionRepository.block("p2").exceptionOrNull())
        assertEquals(ConnectionErrors.PROFILE_UNAVAILABLE, ConnectionErrors.profileAction(unavailable))
        assertEquals(400, assertIs<AppError.Http>(app.connectionRepository.block("p3").exceptionOrNull()).status)
    }

    @Test
    fun networkErrorsAreReported() = runViewModelTest {
        val app = TestApp()
        app.backend.on(HttpMethod.Get, "/api/matches") { throw IOException("offline") }
        app.backend.on(HttpMethod.Delete, "/api/matches/p1") { throw IOException("offline") }
        app.backend.on(HttpMethod.Post, "/api/blocks/p1") { throw IOException("offline") }

        assertIs<AppError.Network>(app.connectionRepository.matches(null, 20).exceptionOrNull())
        assertIs<AppError.Network>(app.connectionRepository.unmatch("p1").exceptionOrNull())
        assertIs<AppError.Network>(app.connectionRepository.block("p1").exceptionOrNull())
    }

    @Test
    fun profileByIdIsLoaded() = runViewModelTest {
        val app = TestApp()
        app.backend.on(HttpMethod.Get, "/api/profiles/p1", ok(profileJson("p1", telegram = "tg_p1")))
        app.backend.on(HttpMethod.Get, "/api/profiles/p2", fail(404))

        assertEquals("tg_p1", app.profileRepository.profile("p1").getOrThrow().telegram)
        assertEquals(404, assertIs<AppError.Http>(app.profileRepository.profile("p2").exceptionOrNull()).status)
    }
}
