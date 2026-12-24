package ru.itmo.nemat.weezzy.team.application

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import ru.itmo.nemat.weezzy.profile.PageResponse

class TeamApplicationApi(private val client: HttpClient) {

    suspend fun send(
        requestPositionId: String,
        request: CreateTeamApplicationRequest,
    ): TeamApplicationResponse =
        client.post("api/team-request-positions/$requestPositionId/applications") {
            setBody(request)
        }.body()

    suspend fun withdraw(applicationId: String): TeamApplicationResponse =
        client.post("$APPLICATIONS_PATH/$applicationId/withdraw").body()

    suspend fun application(applicationId: String): TeamApplicationResponse =
        client.get("$APPLICATIONS_PATH/$applicationId").body()

    suspend fun ownApplications(
        status: TeamApplicationStatus?,
        page: Int,
        size: Int,
    ): PageResponse<TeamApplicationResponse> =
        client.get("$APPLICATIONS_PATH/me") {
            status?.let { parameter("status", it.name) }
            parameter("page", page)
            parameter("size", size)
        }.body()

    private companion object {
        const val APPLICATIONS_PATH = "api/team-applications"
    }
}
