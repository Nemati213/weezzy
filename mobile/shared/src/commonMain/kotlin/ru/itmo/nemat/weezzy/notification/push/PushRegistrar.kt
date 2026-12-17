package ru.itmo.nemat.weezzy.notification.push

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import ru.itmo.nemat.weezzy.auth.SessionManager
import ru.itmo.nemat.weezzy.auth.SessionState
import kotlin.time.Duration.Companion.seconds

class PushRegistrar(
    private val sessionManager: SessionManager,
    private val repository: PushDeviceRepository,
    private val tokenProvider: PushTokenProvider,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
) {

    private var watching: Job? = null

    fun start() {
        if (watching?.isActive == true) return
        watching = scope.launch {
            var loggedIn = false
            sessionManager.state.collectLatest { state ->
                when (state) {
                    is SessionState.LoggedIn -> {
                        loggedIn = true
                        attempt { tokenProvider.currentToken() }?.let { register(it) }
                    }
                    is SessionState.LoggedOut -> if (loggedIn) {
                        loggedIn = false
                        attempt { tokenProvider.deleteToken() }
                    }
                    SessionState.Loading -> Unit
                }
            }
        }
    }

    fun onNewToken(token: String) {
        scope.launch {
            if (sessionManager.session() != null) register(token)
        }
    }

    suspend fun unregister() {
        withTimeoutOrNull(UNREGISTER_TIMEOUT) {
            attempt { tokenProvider.currentToken() }?.let { repository.unregister(it) }
        }
    }

    private suspend fun register(token: String) {
        repository.register(token, tokenProvider.platform)
    }

    private suspend inline fun <T> attempt(block: () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    companion object {
        val UNREGISTER_TIMEOUT = 5.seconds
    }
}
