package ru.itmo.nemat.weezzy

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.koinInject
import ru.itmo.nemat.weezzy.auth.LogoutReason
import ru.itmo.nemat.weezzy.auth.SessionManager
import ru.itmo.nemat.weezzy.auth.SessionState
import ru.itmo.nemat.weezzy.auth.ui.AuthNavHost
import ru.itmo.nemat.weezzy.auth.ui.LoginNotice
import ru.itmo.nemat.weezzy.designsystem.WeezzyLoading
import ru.itmo.nemat.weezzy.designsystem.WeezzyTheme
import ru.itmo.nemat.weezzy.main.MainRoot

@Composable
fun App() {
    WeezzyTheme {
        val sessionManager = koinInject<SessionManager>()
        val session by sessionManager.state.collectAsStateWithLifecycle()

        LaunchedEffect(sessionManager) { sessionManager.restore() }

        Surface(modifier = Modifier.fillMaxSize(), color = WeezzyTheme.colors.background) {
            when (val current = session) {
                SessionState.Loading -> WeezzyLoading()
                is SessionState.LoggedOut -> AuthNavHost(
                    initialNotice = LoginNotice.SESSION_EXPIRED
                        .takeIf { current.reason == LogoutReason.EXPIRED },
                )
                is SessionState.LoggedIn -> MainRoot(current.user.id)
            }
        }
    }
}
