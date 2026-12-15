package ru.itmo.nemat.weezzy.notification

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import ru.itmo.nemat.weezzy.profile.ProfilePhotoResponse

@Serializable
data class UnreadNotificationCountResponse(val count: Long)

@Serializable
data class NotificationProfileResponse(
    val profileId: String,
    val displayName: String,
    val photo: ProfilePhotoResponse? = null,
)

@Serializable
data class NotificationTeamResponse(
    val teamId: String,
    val name: String,
    val positionId: String? = null,
    val positionName: String? = null,
)

@Serializable
data class NotificationLocationResponse(
    val locationId: String,
    val name: String,
)

@Serializable
data class NotificationResponse(
    val id: String,
    val type: String,
    val payload: JsonObject = JsonObject(emptyMap()),
    val readAt: String? = null,
    val createdAt: String? = null,
    val profile: NotificationProfileResponse? = null,
    val team: NotificationTeamResponse? = null,
    val location: NotificationLocationResponse? = null,
)

@Serializable
data class NotificationPageResponse(
    val content: List<NotificationResponse>,
    val nextCursor: String? = null,
)
