package ru.itmo.nemat.weezzy.team.recommendation

import kotlinx.serialization.Serializable
import ru.itmo.nemat.weezzy.feed.FeedItem
import ru.itmo.nemat.weezzy.profile.CatalogItem
import ru.itmo.nemat.weezzy.profile.ProfilePhotoResponse

@Serializable
data class CreateTeamRecommendationSessionRequest(
    val clientRequestId: String,
    val pageSize: Int,
)

@Serializable
data class RecordTeamRecommendationImpressionsRequest(val entryIds: List<String>)

@Serializable
data class TeamMemberResponse(
    val profileId: String,
    val displayName: String,
    val username: String? = null,
    val positionId: String,
    val positionName: String,
    val joinedAt: String? = null,
    val photos: List<ProfilePhotoResponse> = emptyList(),
)

@Serializable
data class TeamRecommendationTeamResponse(
    val id: String,
    val name: String,
    val purpose: String,
    val description: String? = null,
    val ownerProfileId: String,
    val members: List<TeamMemberResponse> = emptyList(),
)

@Serializable
data class TeamRecommendationRequestResponse(
    val id: String,
    val title: String,
    val description: String? = null,
    val recruitmentDeadline: String,
)

@Serializable
data class TeamRequestPositionResponse(
    val id: String,
    val teamPositionId: String,
    val name: String,
    val description: String? = null,
    val capacity: Int,
    val filledSlotsCount: Long,
    val remainingSlotsCount: Long,
    val skills: List<CatalogItem> = emptyList(),
)

@Serializable
data class TeamRecommendationPositionResponse(
    val request: TeamRecommendationRequestResponse,
    val position: TeamRequestPositionResponse,
    val matchedSkillIds: List<String> = emptyList(),
    val unmatchedSkillIds: List<String> = emptyList(),
)

@Serializable
data class TeamRecommendationResponse(
    override val entryId: String,
    val team: TeamRecommendationTeamResponse,
    val recommendedTeamPositionId: String,
    val options: List<TeamRecommendationPositionResponse>,
) : FeedItem {
    val recommendedOption: TeamRecommendationPositionResponse?
        get() = options.firstOrNull { it.position.teamPositionId == recommendedTeamPositionId }
}

@Serializable
data class TeamRecommendationPageResponse(
    val sessionId: String,
    val createdAt: String,
    val expiresAt: String,
    val pageSize: Int,
    val items: List<TeamRecommendationResponse>,
    val pageCursor: String,
    val nextCursor: String? = null,
    val previousCursor: String? = null,
)
