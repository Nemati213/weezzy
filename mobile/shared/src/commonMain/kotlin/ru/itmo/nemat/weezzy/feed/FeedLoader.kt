package ru.itmo.nemat.weezzy.feed

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import ru.itmo.nemat.weezzy.network.AppError
import ru.itmo.nemat.weezzy.network.isTemporary
import ru.itmo.nemat.weezzy.profile.ProfileErrors

data class FeedSession<T : FeedItem>(
    val sessionId: String,
    val page: FeedPage<T>,
    val snapshotLimited: Boolean = false,
)

interface FeedSource<T : FeedItem> {
    suspend fun createSession(clientRequestId: String, pageSize: Int): Result<FeedSession<T>>

    suspend fun sessionPage(sessionId: String, cursor: String): Result<FeedPage<T>>

    suspend fun recordImpressions(sessionId: String, entryIds: List<String>): Result<Unit>
}

@OptIn(ExperimentalUuidApi::class)
class FeedLoader<T : FeedItem>(
    private val scope: CoroutineScope,
    private val source: FeedSource<T>,
    private val pageSize: Int,
    private val nothingNewText: String,
    visibleMillis: Long,
    private val state: () -> FeedState<T>,
    private val update: ((FeedState<T>) -> FeedState<T>) -> Unit,
    private val awaitActions: suspend () -> Unit = {},
    private val actionCount: () -> Int = { 0 },
) {
    private val impressions = FeedImpressions(scope, visibleMillis, source::recordImpressions)
    private val stalePages = ArrayDeque<String>()
    private var clientRequestId = Uuid.random().toString()
    private var refreshRequestId: String? = null
    private var sessionLost = false
    private var backwardFailed = false
    private var loadJob: Job? = null

    var moves = 0
        private set

    fun refresh() {
        val state = state()
        if (state.refreshing || (state.sessionId == null && state.error == null)) return
        loadJob?.cancel()
        if (state.sessionId == null) {
            startNewSession()
        } else {
            update { it.copy(refreshing = true, notice = null) }
        }
        load()
    }

    fun retry() {
        if (state().error == null) return
        if (sessionLost) startNewSession() else update { it.copy(error = null) }
        load()
    }

    fun next() {
        val state = state()
        if (state.current == null) return
        moveTo(state.cards.getOrNull(state.currentIndex + 1)?.entryId)
        load()
    }

    fun previous() {
        val state = state()
        if (state.currentIndex > 0) {
            moveTo(state.cards[state.currentIndex - 1].entryId)
        } else {
            backwardFailed = false
        }
        load()
    }

    fun onCardSettled(entryId: String?) {
        val state = state()
        when {
            entryId != null && entryId !in state.window -> return
            entryId != state.currentEntryId -> moveTo(entryId)
            state.currentIndex == 0 -> backwardFailed = false
            else -> return
        }
        load()
    }

    fun onCardVisible(entryId: String?) {
        impressions.watch(state().sessionId, entryId)
    }

    fun onScreenShown() {
        impressions.send()
        val state = state()
        if (state.sessionId == null) return
        val pages = state.window.pages
        val current = pages.firstOrNull { page ->
            page.items.any { it.entryId == state.currentEntryId }
        } ?: pages.last()
        stalePages.clear()
        stalePages += current.cursor
        stalePages += pages.map { it.cursor }.filter { it != current.cursor }
        load()
    }

    fun onScreenHidden() {
        impressions.send()
    }

    fun reloadPageOf(entryId: String) {
        val page = state().window.pages
            .firstOrNull { page -> page.items.any { it.entryId == entryId } } ?: return
        if (page.cursor !in stalePages) stalePages.addFirst(page.cursor)
        load()
    }

    fun moveTo(entryId: String?) {
        moves++
        backwardFailed = false
        if (entryId == null && sessionLost) {
            startNewSession()
        } else {
            update { it.copy(currentEntryId = entryId, error = null, notice = null) }
        }
    }

    fun load() {
        if (loadJob?.isActive == true) return
        loadJob = scope.launch {
            while (true) {
                val state = state()
                when {
                    state.refreshing -> replaceSession()
                    state.sessionId == null ->
                        if (state.error == null) createSession() else return@launch
                    stalePages.isNotEmpty() ->
                        reloadPage(state.sessionId, stalePages.removeFirst())
                    else -> {
                        val direction = neededDirection(state) ?: return@launch
                        loadPage(state.sessionId, direction)
                    }
                }
            }
        }
    }

    private fun startNewSession() {
        clientRequestId = Uuid.random().toString()
        sessionLost = false
        backwardFailed = false
        stalePages.clear()
        update { FeedState() }
    }

    private fun neededDirection(state: FeedState<T>): FeedDirection? {
        val index = state.currentIndex
        val canLoadNext = state.window.nextCursor != null && state.error == null
        val canLoadPrevious = state.window.previousCursor != null && !backwardFailed
        return when {
            sessionLost -> null
            canLoadNext && state.cards.size - index - 1 <= PREFETCH_THRESHOLD ->
                FeedDirection.FORWARD
            canLoadPrevious && index <= PREFETCH_THRESHOLD -> FeedDirection.BACKWARD
            else -> null
        }
    }

    private suspend fun createSession() {
        awaitActions()
        impressions.flush()
        source.createSession(clientRequestId, pageSize).fold(
            onSuccess = { session -> update { it.withSession(session) } },
            onFailure = { error ->
                if (!error.isTemporary()) clientRequestId = Uuid.random().toString()
                update { it.copy(error = ProfileErrors.common(error)) }
            },
        )
    }

    private suspend fun replaceSession() {
        awaitActions()
        impressions.flush()
        val requestId = refreshRequestId ?: Uuid.random().toString().also { refreshRequestId = it }
        source.createSession(requestId, pageSize).fold(
            onSuccess = { session ->
                refreshRequestId = null
                if (session.page.items.isEmpty() && session.page.nextCursor == null) {
                    update {
                        it.copy(refreshing = false, notice = FeedNotice(nothingNewText, false))
                    }
                } else {
                    sessionLost = false
                    backwardFailed = false
                    stalePages.clear()
                    update { FeedState<T>().withSession(session) }
                }
            },
            onFailure = { error ->
                if (!error.isTemporary()) refreshRequestId = null
                update {
                    it.copy(
                        refreshing = false,
                        notice = FeedNotice(ProfileErrors.common(error), true),
                    )
                }
            },
        )
    }

    private suspend fun loadPage(sessionId: String, direction: FeedDirection) {
        val window = state().window
        val cursor = when (direction) {
            FeedDirection.FORWARD -> window.nextCursor
            FeedDirection.BACKWARD -> window.previousCursor
        } ?: return
        source.sessionPage(sessionId, cursor).fold(
            onSuccess = { page ->
                update {
                    val entryId = it.currentEntryId
                        ?: page.items.firstOrNull()?.entryId
                            .takeIf { direction == FeedDirection.FORWARD }
                    it.copy(
                        window = it.window.extend(page, direction)
                            .trim(entryId, direction, MAX_PAGES, PREFETCH_THRESHOLD),
                        currentEntryId = entryId,
                    )
                }
            },
            onFailure = { error -> onPageFailure(error, direction) },
        )
    }

    private fun onPageFailure(error: Throwable, direction: FeedDirection) {
        val state = state()
        val message = ProfileErrors.common(error)
        if (error.isSessionLost()) {
            sessionLost = true
            when {
                state.current != null -> Unit
                state.cards.isEmpty() -> update { it.copy(error = message) }
                else -> startNewSession()
            }
        } else if (direction == FeedDirection.FORWARD) {
            update { it.copy(error = message) }
        } else {
            backwardFailed = true
            if (state.currentIndex == 0) {
                update { it.copy(notice = FeedNotice(message, true)) }
            }
        }
    }

    private suspend fun reloadPage(sessionId: String, cursor: String) {
        awaitActions()
        if (state().window.pages.none { it.cursor == cursor }) return
        val actionsBefore = actionCount()
        source.sessionPage(sessionId, cursor).fold(
            onSuccess = { page ->
                if (actionCount() == actionsBefore) {
                    update { it.withWindow(it.window.replaceItems(cursor, page.items)) }
                } else {
                    stalePages.addFirst(cursor)
                }
            },
            onFailure = { error -> if (error.isSessionLost()) startNewSession() },
        )
    }

    private fun Throwable.isSessionLost() = this is AppError.Http && status == 404

    companion object {
        const val PREFETCH_THRESHOLD = 3
        const val MAX_PAGES = 3
    }
}
