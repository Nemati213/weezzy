package ru.itmo.nemat.weezzy.recommendation

import ru.itmo.nemat.weezzy.network.apiCall

class RecommendationRepository(private val api: RecommendationApi) {

    suspend fun createSession(
        clientRequestId: String,
        pageSize: Int,
    ): Result<RecommendationSessionPageResponse> =
        apiCall { api.createSession(CreateRecommendationSessionRequest(clientRequestId, pageSize)) }

    suspend fun sessionPage(
        sessionId: String,
        cursor: String,
    ): Result<RecommendationSessionPageResponse> = apiCall { api.sessionPage(sessionId, cursor) }

    suspend fun recordImpressions(sessionId: String, entryIds: List<String>): Result<Unit> =
        apiCall { api.recordImpressions(sessionId, RecordRecommendationImpressionsRequest(entryIds)) }
}
