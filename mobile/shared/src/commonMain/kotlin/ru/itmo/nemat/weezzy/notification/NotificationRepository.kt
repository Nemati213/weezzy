package ru.itmo.nemat.weezzy.notification

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import ru.itmo.nemat.weezzy.network.apiCall

sealed interface NotificationReadEvent {
    data object One : NotificationReadEvent
    data object All : NotificationReadEvent
}

class NotificationRepository(private val api: NotificationApi) {

    private val _readEvents = MutableSharedFlow<NotificationReadEvent>(extraBufferCapacity = 64)
    val readEvents: SharedFlow<NotificationReadEvent> = _readEvents.asSharedFlow()

    suspend fun unreadCount(): Result<Long> = apiCall { api.unreadCount().count }

    suspend fun notifications(cursor: String?, limit: Int): Result<NotificationPageResponse> =
        apiCall { api.notifications(cursor, limit) }

    suspend fun markAsRead(notification: NotificationResponse): Result<NotificationResponse> {
        if (notification.readAt != null) return Result.success(notification)
        return apiCall { api.markAsRead(notification.id) }
            .onSuccess { _readEvents.tryEmit(NotificationReadEvent.One) }
    }

    suspend fun markAllAsRead(): Result<Unit> =
        apiCall { api.markAllAsRead() }
            .onSuccess { _readEvents.tryEmit(NotificationReadEvent.All) }
}
