package ru.itmo.nemat.weezzy.team.recommendation

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody

class TeamRecommendationApi(private val client: HttpClient) {

    suspend fun createSession(
        request: CreateTeamRecommendationSessionRequest,
    ): TeamRecommendationPageResponse =
        client.post(SESSIONS_PATH) { setBody(request) }.body()

    suspend fun sessionPage(sessionId: String, cursor: String): TeamRecommendationPageResponse =
        client.get("$SESSIONS_PATH/$sessionId") { parameter("cursor", cursor) }.body()

    suspend fun recordImpressions(
        sessionId: String,
        request: RecordTeamRecommendationImpressionsRequest,
    ) {
        client.post("$SESSIONS_PATH/$sessionId/impressions") { setBody(request) }
    }

    private companion object {
        const val SESSIONS_PATH = "api/team-recommendations/me/sessions"
    }
}
