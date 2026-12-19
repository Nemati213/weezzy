package ru.itmo.nemat.weezzy.android

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import org.koin.android.ext.android.inject
import ru.itmo.nemat.weezzy.App
import ru.itmo.nemat.weezzy.notification.push.PushEvents

class MainActivity : ComponentActivity() {

    private val pushEvents: PushEvents by inject()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        if (savedInstanceState == null) handlePushTap(intent)
        setContent {
            App()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handlePushTap(intent)
    }

    private fun handlePushTap(intent: Intent?) {
        pushEvents.onNotificationTapped(intent?.getStringExtra(PushEvents.NOTIFICATION_ID_KEY))
    }
}
