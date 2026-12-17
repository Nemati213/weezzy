package ru.itmo.nemat.weezzy.android

import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import org.koin.android.ext.android.inject
import ru.itmo.nemat.weezzy.notification.push.PushEvents
import ru.itmo.nemat.weezzy.notification.push.PushRegistrar

class WeezzyMessagingService : FirebaseMessagingService() {

    private val registrar: PushRegistrar by inject()
    private val events: PushEvents by inject()

    @Suppress("OVERRIDE_DEPRECATION")
    override fun onNewToken(token: String) {
        registrar.onNewToken(token)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        events.onMessageReceived()
    }
}
