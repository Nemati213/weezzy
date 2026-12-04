package ru.itmo.nemat.weezzy.recommendation

import kotlinx.serialization.Serializable
import ru.itmo.nemat.weezzy.profile.ProfileResponse

@Serializable
data class ProfileRecommendationResponse(
    val profile: ProfileResponse,
    val score: Int = 0,
    val matchedSkills: List<String> = emptyList(),
    val matchedInterests: List<String> = emptyList(),
    val matchedGoals: List<String> = emptyList(),
)

@Serializable
data class RecommendationPageResponse(
    val content: List<ProfileRecommendationResponse>,
    val nextCursor: String? = null,
)
