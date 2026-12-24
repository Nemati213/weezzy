package ru.itmo.nemat.weezzy.team.application

import ru.itmo.nemat.weezzy.network.apiCall
import ru.itmo.nemat.weezzy.profile.PageResponse

class TeamApplicationRepository(private val api: TeamApplicationApi) {

    suspend fun send(requestPositionId: String, message: String): Result<TeamApplicationResponse> =
        apiCall {
            api.send(
                requestPositionId,
                CreateTeamApplicationRequest(message.trim().ifEmpty { null }),
            )
        }

    suspend fun withdraw(applicationId: String): Result<TeamApplicationResponse> =
        apiCall { api.withdraw(applicationId) }

    suspend fun application(applicationId: String): Result<TeamApplicationResponse> =
        apiCall { api.application(applicationId) }

    suspend fun ownApplications(
        status: TeamApplicationStatus?,
        page: Int,
        size: Int,
    ): Result<PageResponse<TeamApplicationResponse>> =
        apiCall { api.ownApplications(status, page, size) }

    suspend fun findPending(requestPositionId: String): Result<TeamApplicationResponse?> = apiCall {
        var page = 0
        var found: TeamApplicationResponse?
        do {
            val response = api.ownApplications(
                TeamApplicationStatus.PENDING, page++, SEARCH_PAGE_SIZE,
            )
            found = response.content.firstOrNull { it.positionId == requestPositionId }
        } while (found == null && response.hasNext)
        found
    }

    private companion object {
        const val SEARCH_PAGE_SIZE = 100
    }
}
