package ru.itmo.nemat.weezzy.team

import ru.itmo.nemat.weezzy.network.apiCall
import ru.itmo.nemat.weezzy.profile.PageResponse

class TeamRepository(private val api: TeamApi) {

    suspend fun ownTeams(page: Int, size: Int): Result<PageResponse<TeamMembershipResponse>> =
        apiCall { api.ownTeams(page, size) }

    suspend fun team(teamId: String): Result<TeamResponse> = apiCall { api.team(teamId) }

    suspend fun leave(teamId: String): Result<Unit> = apiCall { api.leave(teamId) }
}
