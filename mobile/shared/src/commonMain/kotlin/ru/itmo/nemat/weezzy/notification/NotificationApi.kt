package ru.itmo.nemat.weezzy.notification

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get

class NotificationApi(private val client: HttpClient) {

    suspend fun unreadCount(): UnreadNotificationCountResponse =
        client.get("api/notifications/me/unread-count").body()
}
