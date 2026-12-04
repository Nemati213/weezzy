package ru.itmo.nemat.weezzy.recommendation

import ru.itmo.nemat.weezzy.network.apiCall

class RecommendationRepository(private val api: RecommendationApi) {

    suspend fun page(cursor: String?, limit: Int): Result<RecommendationPageResponse> =
        apiCall { api.page(cursor, limit) }
}
