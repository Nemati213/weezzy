package ru.itmo.nemat.weezzy.moderation

import kotlinx.serialization.Serializable

@Serializable
enum class ProfileReportReason { SPAM, HARASSMENT, INAPPROPRIATE_CONTENT, FAKE_PROFILE, OTHER }

@Serializable
data class CreateProfileReportRequest(
    val reason: ProfileReportReason,
    val comment: String? = null,
)

@Serializable
data class ProfileReportResponse(
    val id: String,
    val targetProfileId: String,
    val reason: ProfileReportReason,
    val comment: String? = null,
    val status: String? = null,
)
