package ru.itmo.nemat.weezzy.team

import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import kotlinx.io.IOException
import ru.itmo.nemat.weezzy.TestApp
import ru.itmo.nemat.weezzy.fail
import ru.itmo.nemat.weezzy.network.AppError
import ru.itmo.nemat.weezzy.noContent
import ru.itmo.nemat.weezzy.ok
import ru.itmo.nemat.weezzy.runViewModelTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class TeamRepositoryTest {

    private val ownPath = "/api/teams/me"
    private val teamPath = "/api/teams/t1"
    private val leavePath = "$teamPath/members/me"

    @Test
    fun ownTeamsPassPageAndReadMembership() = runViewModelTest {
        val app = TestApp()
        val items = listOf(
            teamMembershipJson("t1", owner = true),
            teamMembershipJson("t2", status = "ARCHIVED"),
        )
        app.backend.on(HttpMethod.Get, ownPath, ok(teamApplicationPageJson(items, 1, hasNext = true)))

        val page = app.teamRepository.ownTeams(page = 1, size = 20).getOrThrow()

        assertTrue(page.hasNext)
        val (first, second) = page.content
        assertEquals("t1", first.teamId)
        assertTrue(first.owner)
        assertEquals("Developer", first.positionName)
        assertEquals(3L, first.memberCount)
        assertEquals(2L, first.remainingSlotsCount)
        assertFalse(second.owner)
        assertEquals(TeamStatus.ARCHIVED, second.status)
        val request = app.backend.requests.single().data
        assertEquals("1", request.url.parameters["page"])
        assertEquals("20", request.url.parameters["size"])
        assertFalse("status" in request.url.parameters)
        assertEquals("Bearer a1", request.headers[HttpHeaders.Authorization])
    }

    @Test
    fun teamIsReadWithMembersAndPositions() = runViewModelTest {
        val app = TestApp()
        app.backend.on(HttpMethod.Get, teamPath, ok(teamJson("t1")))

        val team = app.teamRepository.team("t1").getOrThrow()

        assertEquals("About t1", team.description)
        assertEquals(TeamStatus.ACTIVE, team.status)
        assertEquals(listOf("p-t1", "me"), team.members.map { it.profileId })
        val position = team.positions.single()
        assertEquals(2, position.capacity)
        assertEquals(1L, position.filledSlotsCount)
        assertEquals(listOf("Skill k1"), position.skills.map { it.name })
    }

    @Test
    fun leavingSendsNoBody() = runViewModelTest {
        val app = TestApp()
        app.backend.on(HttpMethod.Delete, leavePath, noContent())

        assertTrue(app.teamRepository.leave("t1").isSuccess)

        val request = app.backend.requests.single()
        assertEquals("", request.body)
        assertEquals("Bearer a1", request.data.headers[HttpHeaders.Authorization])
    }

    @Test
    fun errorsAreReturned() = runViewModelTest {
        listOf(403, 404, 409).forEach { status ->
            val app = TestApp()
            app.backend.on(HttpMethod.Get, ownPath, fail(status))
            app.backend.on(HttpMethod.Get, teamPath, fail(status))
            app.backend.on(HttpMethod.Delete, leavePath, fail(status))
            val errors = listOf(
                app.teamRepository.ownTeams(0, 20).exceptionOrNull(),
                app.teamRepository.team("t1").exceptionOrNull(),
                app.teamRepository.leave("t1").exceptionOrNull(),
            )
            errors.forEach { assertEquals(status, assertIs<AppError.Http>(it).status) }
        }
        val offline = TestApp()
        offline.backend.on(HttpMethod.Delete, leavePath) { throw IOException("offline") }
        assertIs<AppError.Network>(offline.teamRepository.leave("t1").exceptionOrNull())
    }
}
