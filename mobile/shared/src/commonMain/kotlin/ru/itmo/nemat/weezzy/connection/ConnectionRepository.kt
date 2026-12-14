package ru.itmo.nemat.weezzy.connection

import ru.itmo.nemat.weezzy.network.AppError
import ru.itmo.nemat.weezzy.network.apiCall

class ConnectionRepository(private val api: ConnectionApi) {

    suspend fun vote(targetProfileId: String, action: ProfileVoteAction): Result<VoteResponse> =
        apiCall { api.vote(targetProfileId, CreateVoteRequest(action)) }

    suspend fun removeVote(targetProfileId: String): Result<Unit> =
        apiCall { api.removeVote(targetProfileId) }

    suspend fun matches(cursor: String?, limit: Int): Result<MatchPageResponse> =
        apiCall { api.matches(cursor, limit) }

    suspend fun unmatch(matchedProfileId: String): Result<Unit> =
        apiCall { api.unmatch(matchedProfileId) }.recoverCatching { error ->
            if (error is AppError.Http && error.status == 404) Unit else throw error
        }

    suspend fun block(profileId: String): Result<Unit> = apiCall { api.block(profileId) }
}
