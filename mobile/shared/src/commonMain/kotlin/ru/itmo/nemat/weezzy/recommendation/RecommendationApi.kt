package ru.itmo.nemat.weezzy.recommendation

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody

class RecommendationApi(private val client: HttpClient) {

    suspend fun createSession(
        request: CreateRecommendationSessionRequest,
    ): RecommendationSessionPageResponse =
        client.post(SESSIONS_PATH) { setBody(request) }.body()

    suspend fun sessionPage(sessionId: String, cursor: String): RecommendationSessionPageResponse =
        client.get("$SESSIONS_PATH/$sessionId") { parameter("cursor", cursor) }.body()

    suspend fun recordImpressions(
        sessionId: String,
        request: RecordRecommendationImpressionsRequest,
    ) {
        client.post("$SESSIONS_PATH/$sessionId/impressions") { setBody(request) }
    }

    private companion object {
        const val SESSIONS_PATH = "api/recommendations/me/sessions"
    }
}
