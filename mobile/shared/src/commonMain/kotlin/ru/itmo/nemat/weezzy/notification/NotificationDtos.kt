package ru.itmo.nemat.weezzy.notification

import kotlinx.serialization.Serializable

@Serializable
data class UnreadNotificationCountResponse(val count: Long)
