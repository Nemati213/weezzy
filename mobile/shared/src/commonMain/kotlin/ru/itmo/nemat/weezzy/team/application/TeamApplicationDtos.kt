package ru.itmo.nemat.weezzy.team.application

import kotlinx.serialization.Serializable

@Serializable
enum class TeamApplicationStatus { PENDING, ACCEPTED, DECLINED, WITHDRAWN }

@Serializable
data class CreateTeamApplicationRequest(val message: String? = null)

@Serializable
data class TeamApplicationResponse(
    val id: String,
    val teamId: String,
    val teamName: String,
    val requestId: String,
    val positionId: String,
    val teamPositionId: String,
    val positionName: String,
    val applicantProfileId: String,
    val message: String? = null,
    val status: TeamApplicationStatus,
    val createdAt: String,
    val resolvedAt: String? = null,
)
