package ru.itmo.nemat.weezzy.team.application

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.toSet
import ru.itmo.nemat.weezzy.network.AppError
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

    suspend fun withdraw(applicationId: String): Result<TeamApplicationResponse> {
        val result = apiCall { api.withdraw(applicationId) }
        val error = result.exceptionOrNull()
        if (error !is AppError.Http || error.status != 409) return result
        return application(applicationId).takeIf { it.isSuccess } ?: result
    }

    suspend fun application(applicationId: String): Result<TeamApplicationResponse> =
        apiCall { api.application(applicationId) }

    suspend fun ownApplications(
        status: TeamApplicationStatus?,
        page: Int,
        size: Int,
    ): Result<PageResponse<TeamApplicationResponse>> =
        apiCall { api.ownApplications(status, page, size) }

    suspend fun findPending(requestPositionId: String): Result<TeamApplicationResponse?> =
        apiCall { pending().firstOrNull { it.positionId == requestPositionId } }

    suspend fun pendingIds(): Result<Set<String>> =
        apiCall { pending().map { it.id }.toSet() }

    private fun pending(): Flow<TeamApplicationResponse> = flow {
        var page = 0
        do {
            val response = api.ownApplications(
                TeamApplicationStatus.PENDING, page++, SEARCH_PAGE_SIZE,
            )
            response.content.forEach { emit(it) }
        } while (response.hasNext)
    }

    private companion object {
        const val SEARCH_PAGE_SIZE = 100
    }
}
