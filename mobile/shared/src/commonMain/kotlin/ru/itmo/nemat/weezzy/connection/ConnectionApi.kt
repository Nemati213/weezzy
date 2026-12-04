package ru.itmo.nemat.weezzy.connection

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.post
import io.ktor.client.request.setBody

class ConnectionApi(private val client: HttpClient) {

    suspend fun vote(targetProfileId: String, request: CreateVoteRequest): VoteResponse =
        client.post("api/votes/$targetProfileId") { setBody(request) }.body()
}
