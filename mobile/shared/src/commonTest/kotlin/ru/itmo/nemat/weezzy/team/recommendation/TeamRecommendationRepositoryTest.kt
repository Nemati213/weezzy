package ru.itmo.nemat.weezzy.team.recommendation

import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import kotlinx.io.IOException
import ru.itmo.nemat.weezzy.TestApp
import ru.itmo.nemat.weezzy.created
import ru.itmo.nemat.weezzy.fail
import ru.itmo.nemat.weezzy.network.AppError
import ru.itmo.nemat.weezzy.noContent
import ru.itmo.nemat.weezzy.ok
import ru.itmo.nemat.weezzy.runViewModelTest
import ru.itmo.nemat.weezzy.team.teamCardJson
import ru.itmo.nemat.weezzy.team.teamOptionJson
import ru.itmo.nemat.weezzy.team.teamPageJson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TeamRecommendationRepositoryTest {

    private val sessionsPath = "/api/team-recommendations/me/sessions"
    private val sessionPath = "$sessionsPath/s1"
    private val impressionsPath = "$sessionPath/impressions"
    private val requestId = "00000000-0000-4000-8000-000000000001"

    @Test
    fun createSendsRequestIdWithPageSizeAndParsesCard() = runViewModelTest {
        val app = TestApp()
        val option = teamOptionJson("t1", matched = listOf("k1"), unmatched = listOf("k2", "k3"))
        app.backend.on(
            HttpMethod.Post,
            sessionsPath,
            created(teamPageJson(listOf(teamCardJson("t1", listOf(option))), nextCursor = "c1")),
        )

        val page = app.teamRecommendationRepository.createSession(requestId, 10).getOrThrow()

        assertEquals("s1", page.sessionId)
        assertEquals(10, page.pageSize)
        assertEquals("c0", page.pageCursor)
        assertEquals("c1", page.nextCursor)
        assertNull(page.previousCursor)
        val card = page.items.single()
        assertEquals("e-t1", card.entryId)
        assertEquals("Team t1", card.team.name)
        assertEquals("Purpose t1", card.team.purpose)
        assertNull(card.team.description)
        val member = card.team.members.single()
        assertEquals(card.team.ownerProfileId, member.profileId)
        assertEquals("owner_t1", member.username)
        assertEquals("Designer", member.positionName)
        assertEquals("http://storage.test/t1.jpg", member.photos.single().downloadUrl)
        val parsed = card.options.single()
        assertEquals("Request t1", parsed.request.title)
        assertEquals("2027-01-10T18:00:00", parsed.request.recruitmentDeadline)
        assertEquals(1L, parsed.position.remainingSlotsCount)
        assertEquals(listOf("k1", "k2", "k3"), parsed.position.skills.map { it.id })
        assertEquals(listOf("k1"), parsed.matchedSkillIds)
        assertEquals(listOf("k2", "k3"), parsed.unmatchedSkillIds)
        val request = app.backend.requests.single()
        assertEquals("""{"clientRequestId":"$requestId","pageSize":10}""", request.body)
        assertEquals("Bearer a1", request.data.headers[HttpHeaders.Authorization])
    }

    @Test
    fun recommendedOptionIsFoundByTeamPosition() = runViewModelTest {
        val app = TestApp()
        val options = listOf(teamOptionJson("a"), teamOptionJson("b"))
        app.backend.on(
            HttpMethod.Post,
            sessionsPath,
            created(teamPageJson(listOf(teamCardJson("t1", options, recommended = "b")))),
        )

        val card = app.teamRecommendationRepository.createSession(requestId, 10).getOrThrow()
            .items.single()

        assertEquals("tp-b", card.recommendedOption?.position?.teamPositionId)
        assertEquals("rp-b", card.recommendedOption?.position?.id)
        assertNull(card.copy(recommendedTeamPositionId = "rp-b").recommendedOption)
    }

    @Test
    fun repeatedCreateReturnsExistingSession() = runViewModelTest {
        val app = TestApp()
        app.backend.on(HttpMethod.Post, sessionsPath, ok(teamPageJson(emptyList())))

        val page = app.teamRecommendationRepository.createSession(requestId, 10).getOrThrow()

        assertEquals("s1", page.sessionId)
        assertEquals(emptyList(), page.items)
        assertNull(page.nextCursor)
    }

    @Test
    fun pageSendsCursorAndKeepsNeighboursOfEmptyWindow() = runViewModelTest {
        val app = TestApp()
        app.backend.on(
            HttpMethod.Get,
            sessionPath,
            ok(teamPageJson(emptyList(), pageCursor = "c1", nextCursor = "c2", previousCursor = "c0")),
        )

        val page = app.teamRecommendationRepository.sessionPage("s1", "abc+/=").getOrThrow()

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

        val result = app.teamRecommendationRepository.recordImpressions("s1", listOf("e1", "e2"))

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
                val error = call(app.teamRecommendationRepository).exceptionOrNull()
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
            assertIs<AppError.Network>(call(app.teamRecommendationRepository).exceptionOrNull())
        }
    }

    private data class Operation(
        val method: HttpMethod,
        val path: String,
        val call: suspend (TeamRecommendationRepository) -> Result<*>,
    )

    private val operations = listOf(
        Operation(HttpMethod.Post, sessionsPath) { it.createSession(requestId, 10) },
        Operation(HttpMethod.Get, sessionPath) { it.sessionPage("s1", "c1") },
        Operation(HttpMethod.Post, impressionsPath) { it.recordImpressions("s1", listOf("e1")) },
    )
}
