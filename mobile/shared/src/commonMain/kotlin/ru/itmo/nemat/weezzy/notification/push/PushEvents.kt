package ru.itmo.nemat.weezzy.notification.push

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

class PushEvents {

    private val _openNotifications = MutableStateFlow(false)
    val openNotifications: StateFlow<Boolean> = _openNotifications.asStateFlow()

    private val _received = MutableSharedFlow<Unit>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val received: SharedFlow<Unit> = _received.asSharedFlow()

    fun onNotificationTapped(notificationId: String?) {
        if (notificationId.isNullOrBlank()) return
        _openNotifications.value = true
    }

    fun onOpenNotificationsHandled() {
        _openNotifications.value = false
    }

    fun onMessageReceived() {
        _received.tryEmit(Unit)
    }

    companion object {
        const val NOTIFICATION_ID_KEY = "notificationId"
    }
}
