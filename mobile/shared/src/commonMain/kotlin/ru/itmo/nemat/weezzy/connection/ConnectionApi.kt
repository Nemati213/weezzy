package ru.itmo.nemat.weezzy.connection

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody

class ConnectionApi(private val client: HttpClient) {

    suspend fun vote(targetProfileId: String, request: CreateVoteRequest): VoteResponse =
        client.post("api/votes/$targetProfileId") { setBody(request) }.body()

    suspend fun removeVote(targetProfileId: String) {
        client.delete("api/votes/$targetProfileId")
    }

    suspend fun matches(cursor: String?, limit: Int): MatchPageResponse =
        client.get("api/matches") {
            parameter("limit", limit)
            cursor?.let { parameter("cursor", it) }
        }.body()

    suspend fun unmatch(matchedProfileId: String) {
        client.delete("api/matches/$matchedProfileId")
    }

    suspend fun block(profileId: String) {
        client.post("api/blocks/$profileId")
    }
}
