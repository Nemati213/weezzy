package ru.itmo.nemat.weezzy.team

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import ru.itmo.nemat.weezzy.profile.PageResponse

class TeamApi(private val client: HttpClient) {

    suspend fun ownTeams(page: Int, size: Int): PageResponse<TeamMembershipResponse> =
        client.get("$TEAMS_PATH/me") {
            parameter("page", page)
            parameter("size", size)
        }.body()

    suspend fun team(teamId: String): TeamResponse = client.get("$TEAMS_PATH/$teamId").body()

    suspend fun leave(teamId: String) {
        client.delete("$TEAMS_PATH/$teamId/members/me")
    }

    private companion object {
        const val TEAMS_PATH = "api/teams"
    }
}
