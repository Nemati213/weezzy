package ru.itmo.nemat.weezzy.notification

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.patch

class NotificationApi(private val client: HttpClient) {

    suspend fun unreadCount(): UnreadNotificationCountResponse =
        client.get("api/notifications/me/unread-count").body()

    suspend fun notifications(cursor: String?, limit: Int): NotificationPageResponse =
        client.get("api/notifications/me") {
            parameter("limit", limit)
            cursor?.let { parameter("cursor", it) }
        }.body()

    suspend fun markAsRead(notificationId: String): NotificationResponse =
        client.patch("api/notifications/me/$notificationId/read").body()

    suspend fun markAllAsRead() {
        client.patch("api/notifications/me/read-all")
    }
}
