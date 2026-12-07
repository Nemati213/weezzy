package ru.itmo.nemat.weezzy.connection

import kotlinx.serialization.Serializable
import ru.itmo.nemat.weezzy.profile.ProfileResponse

@Serializable
enum class ProfileVoteAction { LIKE, PASS }

@Serializable
data class CreateVoteRequest(val action: ProfileVoteAction)

@Serializable
data class VoteResponse(
    val sourceProfileId: String,
    val targetProfileId: String,
    val action: ProfileVoteAction,
    val targetDeleted: Boolean = false,
    val matched: Boolean = false,
)

@Serializable
data class ProfileMatchResponse(
    val matchedProfile: ProfileResponse,
    val createdAt: String? = null,
)

@Serializable
data class MatchPageResponse(
    val content: List<ProfileMatchResponse>,
    val nextCursor: String? = null,
)
