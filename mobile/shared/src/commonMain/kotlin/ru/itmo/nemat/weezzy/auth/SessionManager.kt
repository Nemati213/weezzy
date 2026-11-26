package ru.itmo.nemat.weezzy.auth

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable

@Serializable
data class StoredSession(
    val accessToken: String,
    val refreshToken: String,
    val user: AuthUserResponse,
)

interface TokenStorage {
    suspend fun read(): StoredSession?
    suspend fun write(session: StoredSession)
    suspend fun clear()
}

enum class LogoutReason { USER, EXPIRED }

sealed interface SessionState {
    data object Loading : SessionState
    data class LoggedOut(val reason: LogoutReason? = null) : SessionState
    data class LoggedIn(val user: AuthUserResponse) : SessionState
}

class SessionManager(private val storage: TokenStorage) {

    private val mutex = Mutex()
    private var restored = false
    private var current: StoredSession? = null

    private val _state = MutableStateFlow<SessionState>(SessionState.Loading)
    val state: StateFlow<SessionState> = _state.asStateFlow()

    suspend fun restore() {
        mutex.withLock { ensureRestored() }
    }

    suspend fun session(): StoredSession? = mutex.withLock {
        ensureRestored()
        current
    }

    suspend fun start(response: AuthTokenResponse) = mutex.withLock {
        restored = true
        save(response.toStoredSession())
    }

    suspend fun replaceTokens(usedRefreshToken: String, response: AuthTokenResponse): Boolean =
        mutex.withLock {
            ensureRestored()
            if (current?.refreshToken != usedRefreshToken) return@withLock false
            save(response.toStoredSession())
            true
        }

    suspend fun expire(usedRefreshToken: String) = mutex.withLock {
        ensureRestored()
        if (current?.refreshToken == usedRefreshToken) {
            drop(LogoutReason.EXPIRED)
        }
    }

    suspend fun end() = mutex.withLock {
        restored = true
        drop(LogoutReason.USER)
    }

    private suspend fun ensureRestored() {
        if (restored) return
        current = runCatching { storage.read() }.getOrNull()
        restored = true
        _state.value = current?.let { SessionState.LoggedIn(it.user) } ?: SessionState.LoggedOut()
    }

    private suspend fun save(session: StoredSession) {
        storage.write(session)
        current = session
        _state.value = SessionState.LoggedIn(session.user)
    }

    private suspend fun drop(reason: LogoutReason) {
        current = null
        runCatching { storage.clear() }
        _state.value = SessionState.LoggedOut(reason)
    }

    private fun AuthTokenResponse.toStoredSession() = StoredSession(
        accessToken = accessToken,
        refreshToken = refreshToken,
        user = user,
    )
}
