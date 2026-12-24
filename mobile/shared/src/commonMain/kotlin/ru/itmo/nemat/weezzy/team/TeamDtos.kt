package ru.itmo.nemat.weezzy.team

import kotlinx.serialization.Serializable
import ru.itmo.nemat.weezzy.profile.CatalogItem
import ru.itmo.nemat.weezzy.team.recommendation.TeamMemberResponse

@Serializable
enum class TeamStatus { ACTIVE, ARCHIVED }

@Serializable
data class TeamMembershipResponse(
    val teamId: String,
    val name: String,
    val purpose: String,
    val status: TeamStatus,
    val ownerProfileId: String,
    val owner: Boolean,
    val positionId: String,
    val positionName: String,
    val memberCount: Long,
    val remainingSlotsCount: Long,
    val joinedAt: String,
    val updatedAt: String? = null,
)

@Serializable
data class TeamPositionResponse(
    val id: String,
    val name: String,
    val description: String? = null,
    val capacity: Int,
    val filledSlotsCount: Long,
    val remainingSlotsCount: Long,
    val skills: List<CatalogItem> = emptyList(),
)

@Serializable
data class TeamResponse(
    val id: String,
    val name: String,
    val purpose: String,
    val description: String? = null,
    val ownerProfileId: String,
    val status: TeamStatus,
    val members: List<TeamMemberResponse> = emptyList(),
    val positions: List<TeamPositionResponse> = emptyList(),
    val createdAt: String? = null,
    val updatedAt: String? = null,
)
