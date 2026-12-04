package ru.itmo.nemat.weezzy.connection

import ru.itmo.nemat.weezzy.network.apiCall

class ConnectionRepository(private val api: ConnectionApi) {

    suspend fun vote(targetProfileId: String, action: ProfileVoteAction): Result<VoteResponse> =
        apiCall { api.vote(targetProfileId, CreateVoteRequest(action)) }
}
