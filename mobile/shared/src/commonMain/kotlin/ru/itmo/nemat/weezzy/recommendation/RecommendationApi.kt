package ru.itmo.nemat.weezzy.recommendation

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.parameter

class RecommendationApi(private val client: HttpClient) {

    suspend fun page(cursor: String?, limit: Int): RecommendationPageResponse =
        client.get("api/recommendations") {
            parameter("limit", limit)
            cursor?.let { parameter("cursor", it) }
        }.body()
}
