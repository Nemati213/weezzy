package ru.itmo.nemat.weezzy.recommendation

import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import kotlinx.io.IOException
import ru.itmo.nemat.weezzy.TestApp
import ru.itmo.nemat.weezzy.fail
import ru.itmo.nemat.weezzy.network.AppError
import ru.itmo.nemat.weezzy.ok
import ru.itmo.nemat.weezzy.runViewModelTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

class RecommendationRepositoryTest {

    private val path = "/api/recommendations"

    @Test
    fun firstPageIsRequestedWithLimitOnlyAndParsed() = runViewModelTest {
        val app = TestApp()
        app.backend.on(HttpMethod.Get, path) {
            ok(
                """{"content":[${recommendationJson("p1", "Анна", listOf("Kotlin"))}],""" +
                    """"nextCursor":"c1"}"""
            )
        }

        val page = app.recommendationRepository.page(cursor = null, limit = 10).getOrThrow()

        val card = page.content.single()
        assertEquals("p1", card.profile.id)
        assertEquals("Анна", card.profile.displayName)
        assertEquals(listOf("Kotlin"), card.matchedSkills)
        assertEquals(listOf("Найти команду"), card.matchedGoals)
        assertEquals("c1", page.nextCursor)
        val request = app.backend.calls(HttpMethod.Get, path).single().data
        assertEquals("10", request.url.parameters["limit"])
        assertNull(request.url.parameters["cursor"])
        assertEquals("Bearer a1", request.headers[HttpHeaders.Authorization])
    }

    @Test
    fun nextPageSendsCursor() = runViewModelTest {
        val app = TestApp()
        app.backend.on(HttpMethod.Get, path, ok(recommendationPage(emptyList())))

        val page = app.recommendationRepository.page(cursor = "abc+/=", limit = 5).getOrThrow()

        assertEquals(emptyList(), page.content)
        assertNull(page.nextCursor)
        val request = app.backend.calls(HttpMethod.Get, path).single().data
        assertEquals("abc+/=", request.url.parameters["cursor"])
        assertEquals("5", request.url.parameters["limit"])
    }

    @Test
    fun backendAndNetworkErrorsAreMapped() = runViewModelTest {
        listOf(400, 403, 404, 409, 500).forEach { status ->
            val app = TestApp()
            app.backend.on(HttpMethod.Get, path, fail(status))
            val error = app.recommendationRepository.page(null, 10).exceptionOrNull()
            assertEquals(status, assertIs<AppError.Http>(error).status)
        }
        val offline = TestApp()
        offline.backend.on(HttpMethod.Get, path) { throw IOException("offline") }
        assertIs<AppError.Network>(offline.recommendationRepository.page(null, 10).exceptionOrNull())
    }
}
