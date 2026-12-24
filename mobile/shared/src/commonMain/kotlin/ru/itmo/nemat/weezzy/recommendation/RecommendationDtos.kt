package ru.itmo.nemat.weezzy.recommendation

import kotlinx.serialization.Serializable
import ru.itmo.nemat.weezzy.connection.ProfileVoteAction
import ru.itmo.nemat.weezzy.feed.FeedItem
import ru.itmo.nemat.weezzy.profile.ProfileResponse

@Serializable
data class CreateRecommendationSessionRequest(
    val clientRequestId: String,
    val pageSize: Int,
)

@Serializable
data class RecordRecommendationImpressionsRequest(val entryIds: List<String>)

@Serializable
data class RecommendationSessionItemResponse(
    override val entryId: String,
    val profile: ProfileResponse,
    val score: Int = 0,
    val matchedSkills: List<String> = emptyList(),
    val matchedInterests: List<String> = emptyList(),
    val matchedGoals: List<String> = emptyList(),
    val myVote: ProfileVoteAction? = null,
    val matched: Boolean = false,
) : FeedItem

@Serializable
data class RecommendationSessionPageResponse(
    val sessionId: String,
    val createdAt: String,
    val expiresAt: String,
    val pageSize: Int,
    val entryCount: Int,
    val snapshotLimited: Boolean,
    val items: List<RecommendationSessionItemResponse>,
    val pageCursor: String,
    val nextCursor: String? = null,
    val previousCursor: String? = null,
)
