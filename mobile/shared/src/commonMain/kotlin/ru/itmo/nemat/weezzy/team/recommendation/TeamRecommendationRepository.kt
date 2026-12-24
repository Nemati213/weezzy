package ru.itmo.nemat.weezzy.team.recommendation

import ru.itmo.nemat.weezzy.network.apiCall

class TeamRecommendationRepository(private val api: TeamRecommendationApi) {

    suspend fun createSession(
        clientRequestId: String,
        pageSize: Int,
    ): Result<TeamRecommendationPageResponse> = apiCall {
        api.createSession(CreateTeamRecommendationSessionRequest(clientRequestId, pageSize))
    }

    suspend fun sessionPage(
        sessionId: String,
        cursor: String,
    ): Result<TeamRecommendationPageResponse> = apiCall { api.sessionPage(sessionId, cursor) }

    suspend fun recordImpressions(sessionId: String, entryIds: List<String>): Result<Unit> = apiCall {
        api.recordImpressions(sessionId, RecordTeamRecommendationImpressionsRequest(entryIds))
    }
}
