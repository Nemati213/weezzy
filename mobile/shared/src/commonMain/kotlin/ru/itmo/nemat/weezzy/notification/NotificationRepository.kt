package ru.itmo.nemat.weezzy.notification

import ru.itmo.nemat.weezzy.network.apiCall

class NotificationRepository(private val api: NotificationApi) {

    suspend fun unreadCount(): Result<Long> = apiCall { api.unreadCount().count }
}
