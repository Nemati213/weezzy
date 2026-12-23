package ru.itmo.nemat.weezzy.recommendation.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel
import kotlin.math.abs
import kotlin.math.min
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import ru.itmo.nemat.weezzy.connection.ConnectionErrors
import ru.itmo.nemat.weezzy.connection.ConnectionRepository
import ru.itmo.nemat.weezzy.connection.ProfileVoteAction
import ru.itmo.nemat.weezzy.connection.ui.MatchScreen
import ru.itmo.nemat.weezzy.designsystem.WeezzyBottomSheet
import ru.itmo.nemat.weezzy.designsystem.WeezzyChipGroup
import ru.itmo.nemat.weezzy.designsystem.WeezzyIconButton
import ru.itmo.nemat.weezzy.designsystem.WeezzyIcons
import ru.itmo.nemat.weezzy.designsystem.WeezzyLoading
import ru.itmo.nemat.weezzy.designsystem.WeezzyLogo
import ru.itmo.nemat.weezzy.designsystem.WeezzyMessage
import ru.itmo.nemat.weezzy.designsystem.WeezzyMessageKind
import ru.itmo.nemat.weezzy.designsystem.WeezzyPhotoScrim
import ru.itmo.nemat.weezzy.designsystem.WeezzyPrimaryButton
import ru.itmo.nemat.weezzy.designsystem.WeezzySecondaryButton
import ru.itmo.nemat.weezzy.designsystem.WeezzySectionTitle
import ru.itmo.nemat.weezzy.designsystem.WeezzyTag
import ru.itmo.nemat.weezzy.designsystem.WeezzyTheme
import ru.itmo.nemat.weezzy.network.AppError
import ru.itmo.nemat.weezzy.network.isTemporary
import ru.itmo.nemat.weezzy.profile.ProfileErrors
import ru.itmo.nemat.weezzy.profile.ProfileResponse
import ru.itmo.nemat.weezzy.profile.studyLine
import ru.itmo.nemat.weezzy.profile.ui.ProfilePhotoGallery
import ru.itmo.nemat.weezzy.recommendation.RecommendationRepository
import ru.itmo.nemat.weezzy.recommendation.RecommendationSessionItemResponse
import ru.itmo.nemat.weezzy.recommendation.RecommendationSessionPageResponse

data class FeedNotice(val text: String, val error: Boolean)

data class PeopleFeedUiState(
    val sessionId: String? = null,
    val window: FeedWindow = FeedWindow(),
    val currentEntryId: String? = null,
    val snapshotLimited: Boolean = false,
    val error: String? = null,
    val voting: Boolean = false,
    val refreshing: Boolean = false,
    val notice: FeedNotice? = null,
    val match: ProfileResponse? = null,
) {
    val cards: List<RecommendationSessionItemResponse> get() = window.cards
    val currentIndex: Int get() = window.indexOf(currentEntryId)
    val current: RecommendationSessionItemResponse? get() = cards.getOrNull(currentIndex)
    val exhausted: Boolean
        get() = sessionId != null && current == null && window.nextCursor == null &&
            error == null && !refreshing
    val loading: Boolean get() = current == null && !exhausted && error == null
}

@OptIn(ExperimentalUuidApi::class)
class PeopleFeedViewModel(
    private val recommendations: RecommendationRepository,
    private val connections: ConnectionRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(PeopleFeedUiState())
    val state: StateFlow<PeopleFeedUiState> = _state.asStateFlow()

    private val impressions = FeedImpressions(recommendations, viewModelScope)
    private val stalePages = ArrayDeque<String>()
    private var clientRequestId = Uuid.random().toString()
    private var refreshRequestId: String? = null
    private var sessionLost = false
    private var backwardFailed = false
    private var moves = 0
    private var votes = 0
    private var loadJob: Job? = null
    private var voteJob: Job? = null

    init {
        load()
    }

    fun refresh() {
        val state = _state.value
        if (state.refreshing || (state.sessionId == null && state.error == null)) return
        loadJob?.cancel()
        if (state.sessionId == null) {
            startNewSession()
        } else {
            _state.update { it.copy(refreshing = true, notice = null) }
        }
        load()
    }

    fun retry() {
        if (_state.value.error == null) return
        if (sessionLost) startNewSession() else _state.update { it.copy(error = null) }
        load()
    }

    fun next() {
        val state = _state.value
        if (state.current == null) return
        moveTo(state.cards.getOrNull(state.currentIndex + 1)?.entryId)
        load()
    }

    fun previous() {
        val state = _state.value
        if (state.currentIndex > 0) {
            moveTo(state.cards[state.currentIndex - 1].entryId)
        } else {
            backwardFailed = false
        }
        load()
    }

    fun onCardSettled(entryId: String?) {
        val state = _state.value
        when {
            entryId != null && entryId !in state.window -> return
            entryId != state.currentEntryId -> moveTo(entryId)
            state.currentIndex == 0 -> backwardFailed = false
            else -> return
        }
        load()
    }

    fun like(entryId: String) = vote(entryId, ProfileVoteAction.LIKE)

    fun pass(entryId: String) = vote(entryId, ProfileVoteAction.PASS)

    fun undoVote(entryId: String) {
        val card = _state.value.window.card(entryId) ?: return
        if (_state.value.voting || card.myVote == null) return
        startVoting(card.entryId, vote = null)
        _state.update { it.copy(notice = null) }
        voteJob = viewModelScope.launch {
            connections.removeVote(card.profile.id).fold(
                onSuccess = { _state.update { it.copy(voting = false) } },
                onFailure = { error ->
                    if (error is AppError.Http && error.status == 404) {
                        removeUnavailable(card.entryId)
                    } else {
                        restoreVote(card, ConnectionErrors.removeVote(error), returnToCard = false)
                    }
                },
            )
        }
    }

    fun onMatchHandled() {
        _state.update { it.copy(match = null) }
    }

    fun onCardVisible(entryId: String?) {
        impressions.watch(_state.value.sessionId, entryId)
    }

    fun onScreenShown() {
        impressions.send()
        val state = _state.value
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

    private fun vote(entryId: String, action: ProfileVoteAction) {
        val state = _state.value
        val card = state.window.card(entryId) ?: return
        if (state.voting || card.myVote != null) return
        startVoting(entryId, action)
        moveTo(state.cards.getOrNull(state.window.indexOf(entryId) + 1)?.entryId)
        val movesAfterVote = moves
        voteJob = viewModelScope.launch {
            connections.vote(card.profile.id, action).fold(
                onSuccess = { result ->
                    _state.update {
                        it.copy(
                            voting = false,
                            window = it.window.updateCard(card.entryId) { item ->
                                item.copy(myVote = result.action, matched = result.matched)
                            },
                            match = if (result.matched) card.profile else it.match,
                        )
                    }
                },
                onFailure = { error ->
                    if (ConnectionErrors.isTargetUnavailable(error)) {
                        removeUnavailable(card.entryId)
                    } else {
                        restoreVote(
                            card = card,
                            message = ConnectionErrors.vote(error),
                            returnToCard = moves == movesAfterVote,
                        )
                    }
                },
            )
        }
        load()
    }

    private fun startVoting(entryId: String, vote: ProfileVoteAction?) {
        votes++
        _state.update {
            it.copy(
                voting = true,
                window = it.window.updateCard(entryId) { item ->
                    item.copy(myVote = vote, matched = false)
                },
            )
        }
    }

    private fun restoreVote(
        card: RecommendationSessionItemResponse,
        message: String,
        returnToCard: Boolean,
    ) {
        _state.update {
            it.copy(
                voting = false,
                window = it.window.updateCard(card.entryId) { item ->
                    item.copy(myVote = card.myVote, matched = card.matched)
                },
                currentEntryId = card.entryId.takeIf { id -> returnToCard && id in it.window }
                    ?: it.currentEntryId,
                notice = FeedNotice(message, true),
            )
        }
    }

    private fun removeUnavailable(entryId: String) {
        _state.update {
            it.withWindow(it.window.remove(entryId)).copy(
                voting = false,
                notice = FeedNotice(ConnectionErrors.TARGET_UNAVAILABLE, false),
            )
        }
        load()
    }

    private fun moveTo(entryId: String?) {
        moves++
        backwardFailed = false
        if (entryId == null && sessionLost) {
            startNewSession()
        } else {
            _state.update { it.copy(currentEntryId = entryId, error = null, notice = null) }
        }
    }

    private fun startNewSession() {
        clientRequestId = Uuid.random().toString()
        sessionLost = false
        backwardFailed = false
        stalePages.clear()
        _state.update { PeopleFeedUiState(voting = it.voting, match = it.match) }
    }

    private fun load() {
        if (loadJob?.isActive == true) return
        loadJob = viewModelScope.launch {
            while (true) {
                val state = _state.value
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

    private fun neededDirection(state: PeopleFeedUiState): FeedDirection? {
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
        voteJob?.join()
        impressions.flush()
        recommendations.createSession(clientRequestId, PAGE_SIZE).fold(
            onSuccess = { page -> _state.update { it.withSession(page) } },
            onFailure = { error ->
                if (!error.isTemporary()) clientRequestId = Uuid.random().toString()
                _state.update { it.copy(error = ProfileErrors.common(error)) }
            },
        )
    }

    private suspend fun replaceSession() {
        voteJob?.join()
        impressions.flush()
        val requestId = refreshRequestId ?: Uuid.random().toString().also { refreshRequestId = it }
        recommendations.createSession(requestId, PAGE_SIZE).fold(
            onSuccess = { page ->
                refreshRequestId = null
                if (page.items.isEmpty() && page.nextCursor == null) {
                    _state.update {
                        it.copy(refreshing = false, notice = FeedNotice(NO_NEW_PEOPLE, false))
                    }
                } else {
                    sessionLost = false
                    backwardFailed = false
                    stalePages.clear()
                    _state.update {
                        PeopleFeedUiState(voting = it.voting, match = it.match).withSession(page)
                    }
                }
            },
            onFailure = { error ->
                if (!error.isTemporary()) refreshRequestId = null
                _state.update {
                    it.copy(
                        refreshing = false,
                        notice = FeedNotice(ProfileErrors.common(error), true),
                    )
                }
            },
        )
    }

    private fun PeopleFeedUiState.withSession(page: RecommendationSessionPageResponse) = copy(
        sessionId = page.sessionId,
        window = FeedWindow(listOf(page.toFeedPage())),
        currentEntryId = page.items.firstOrNull()?.entryId,
        snapshotLimited = page.snapshotLimited,
    )

    private suspend fun loadPage(sessionId: String, direction: FeedDirection) {
        val window = _state.value.window
        val cursor = when (direction) {
            FeedDirection.FORWARD -> window.nextCursor
            FeedDirection.BACKWARD -> window.previousCursor
        } ?: return
        recommendations.sessionPage(sessionId, cursor).fold(
            onSuccess = { page ->
                _state.update {
                    val entryId = it.currentEntryId
                        ?: page.items.firstOrNull()?.entryId
                            .takeIf { direction == FeedDirection.FORWARD }
                    it.copy(
                        window = it.window.extend(page.toFeedPage(), direction)
                            .trim(entryId, direction, MAX_PAGES, PREFETCH_THRESHOLD),
                        currentEntryId = entryId,
                    )
                }
            },
            onFailure = { error -> onPageFailure(error, direction) },
        )
    }

    private fun onPageFailure(error: Throwable, direction: FeedDirection) {
        val state = _state.value
        val message = ProfileErrors.common(error)
        if (error.isSessionLost()) {
            sessionLost = true
            when {
                state.current != null -> Unit
                state.cards.isEmpty() -> _state.update { it.copy(error = message) }
                else -> startNewSession()
            }
        } else if (direction == FeedDirection.FORWARD) {
            _state.update { it.copy(error = message) }
        } else {
            backwardFailed = true
            if (state.currentIndex == 0) {
                _state.update { it.copy(notice = FeedNotice(message, true)) }
            }
        }
    }

    private suspend fun reloadPage(sessionId: String, cursor: String) {
        voteJob?.join()
        if (_state.value.window.pages.none { it.cursor == cursor }) return
        val votesBefore = votes
        recommendations.sessionPage(sessionId, cursor).fold(
            onSuccess = { page ->
                if (votes == votesBefore) {
                    _state.update { it.withWindow(it.window.replaceItems(cursor, page.items)) }
                } else {
                    stalePages.addFirst(cursor)
                }
            },
            onFailure = { error -> if (error.isSessionLost()) startNewSession() },
        )
    }

    private fun PeopleFeedUiState.withWindow(updated: FeedWindow) = copy(
        window = updated,
        currentEntryId = window.survivorFrom(currentEntryId, updated),
    )

    private fun Throwable.isSessionLost() = this is AppError.Http && status == 404

    companion object {
        const val PAGE_SIZE = 10
        const val PREFETCH_THRESHOLD = 3
        const val MAX_PAGES = 3
        const val NO_NEW_PEOPLE = "Новых людей пока нет"
    }
}

@Composable
fun PeopleFeedScreen(
    onOpenSearch: () -> Unit,
    onOpenMatches: () -> Unit,
    onOpenProfile: (String) -> Unit,
    viewModel: PeopleFeedViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    LifecycleResumeEffect(viewModel) {
        viewModel.onScreenShown()
        onPauseOrDispose { viewModel.onScreenHidden() }
    }

    val match = state.match
    if (match != null) {
        FeedFrame {
            MatchScreen(
                profile = match,
                onOpenProfile = {
                    viewModel.onMatchHandled()
                    onOpenProfile(match.id)
                },
                onContinue = viewModel::onMatchHandled,
            )
        }
        return
    }

    FeedFrame {
        if (state.sessionId == null) {
            FeedTail(state, viewModel)
        } else {
            key(state.sessionId) { FeedPager(state, viewModel) }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(
                        WindowInsetsSides.Top + WindowInsetsSides.Horizontal,
                    ),
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            FeedTopBar(onOpenSearch, onOpenMatches)
            state.notice?.let { NoticeMessage(it) }
        }
    }
}

@Composable
private fun FeedFrame(content: @Composable BoxScope.() -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .clip(
                WeezzyTheme.shapes.large.copy(
                    topStart = CornerSize(0.dp),
                    topEnd = CornerSize(0.dp),
                ),
            )
            .background(WeezzyTheme.colors.surfaceContainerLowest),
        contentAlignment = Alignment.TopCenter,
        content = content,
    )
}

@Composable
private fun FeedPager(state: PeopleFeedUiState, viewModel: PeopleFeedViewModel) {
    val latest by rememberUpdatedState(state)
    val pager = remember { PagerState(currentPage = state.currentIndex) { latest.cards.size + 1 } }
    var detailsEntryId by rememberSaveable { mutableStateOf<String?>(null) }
    var onTail by remember { mutableStateOf(state.currentEntryId == null) }

    SideEffect {
        if (onTail && state.currentEntryId != null) pager.requestScrollToPage(state.currentIndex)
        onTail = state.currentEntryId == null
    }
    LaunchedEffect(state.currentEntryId) {
        pager.animateScrollToPage(latest.currentIndex)
    }
    LaunchedEffect(pager) {
        snapshotFlow { if (pager.isScrollInProgress) null else pager.nearestKey() }
            .filterNotNull()
            .collect { key ->
                if (!key.isTailKey()) {
                    viewModel.onCardSettled(key)
                } else if (key == latest.window.tailKey()) {
                    viewModel.onCardSettled(null)
                }
            }
    }
    val visibleEntryId by remember {
        derivedStateOf { pager.nearestKey()?.takeUnless { it.isTailKey() } }
    }
    LifecycleResumeEffect(viewModel, visibleEntryId) {
        viewModel.onCardVisible(visibleEntryId)
        onPauseOrDispose { viewModel.onCardVisible(null) }
    }

    VerticalPager(
        state = pager,
        key = { page -> latest.cards.getOrNull(page)?.entryId ?: latest.window.tailKey() },
        beyondViewportPageCount = 1,
        flingBehavior = PagerDefaults.flingBehavior(
            state = pager,
            snapPositionalThreshold = SWIPE_THRESHOLD,
        ),
        modifier = Modifier.fillMaxSize(),
    ) { page ->
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            val card = state.cards.getOrNull(page)
            if (card == null) {
                FeedTail(state, viewModel)
            } else {
                FeedCard(
                    card = card,
                    voting = state.voting,
                    onLike = { viewModel.like(card.entryId) },
                    onPass = { viewModel.pass(card.entryId) },
                    onUndo = { viewModel.undoVote(card.entryId) },
                    onDetails = { detailsEntryId = card.entryId },
                    onNext = viewModel::next,
                    onPrevious = viewModel::previous,
                )
            }
        }
    }

    detailsEntryId?.let { state.window.card(it) }?.let { card ->
        FeedCardDetails(card, onDismiss = { detailsEntryId = null })
    }
}

private fun PagerState.nearestKey(): String? =
    layoutInfo.visiblePagesInfo.minByOrNull { abs(it.offset) }?.key as? String

private fun FeedWindow.tailKey() = TAIL_KEY_PREFIX + cards.lastOrNull()?.entryId.orEmpty()

private fun String.isTailKey() = startsWith(TAIL_KEY_PREFIX)

@Composable
private fun FeedTopBar(onOpenSearch: () -> Unit, onOpenMatches: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(FEED_TOP_BAR_HEIGHT)
            .padding(
                start = WeezzyTheme.spacing.md + WeezzyTheme.spacing.xs,
                end = WeezzyTheme.spacing.xs,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        WeezzyLogo(tint = WeezzyTheme.photo.content)
        Spacer(modifier = Modifier.weight(1f))
        WeezzyIconButton(
            WeezzyIcons.Search,
            contentDescription = "Поиск по нику",
            onClick = onOpenSearch,
            tint = WeezzyTheme.photo.content,
            iconSize = 26.dp,
        )
        WeezzyIconButton(
            WeezzyIcons.Matches,
            contentDescription = "Матчи",
            onClick = onOpenMatches,
            tint = WeezzyTheme.photo.content,
        )
    }
}

@Composable
private fun FeedTail(state: PeopleFeedUiState, viewModel: PeopleFeedViewModel) {
    if (state.error == null && !state.exhausted) {
        WeezzyLoading()
        return
    }
    Column(
        modifier = Modifier
            .widthIn(max = 480.dp)
            .fillMaxSize()
            .padding(horizontal = WeezzyTheme.spacing.lg),
        verticalArrangement = Arrangement.spacedBy(
            WeezzyTheme.spacing.md,
            Alignment.CenterVertically,
        ),
    ) {
        if (state.error != null) {
            WeezzyMessage(state.error)
            WeezzyPrimaryButton(text = "Повторить", onClick = viewModel::retry)
        } else {
            Text("Пока это все", style = WeezzyTheme.typography.titleLarge)
            Text(
                if (state.snapshotLimited) {
                    "Эта подборка закончилась. Обновите ленту, чтобы увидеть других людей"
                } else {
                    "Новые люди появятся позже, а тех, кого вы пропустили без ответа, " +
                        "мы покажем снова через несколько дней"
                },
                style = WeezzyTheme.typography.bodyLarge,
                color = WeezzyTheme.colors.onSurfaceVariant,
            )
            WeezzySecondaryButton(text = "Обновить", onClick = viewModel::refresh)
        }
    }
}

@Composable
private fun FeedCard(
    card: RecommendationSessionItemResponse,
    voting: Boolean,
    onLike: () -> Unit,
    onPass: () -> Unit,
    onUndo: () -> Unit,
    onDetails: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
) {
    val topInset = WindowInsets.safeDrawing.asPaddingValues().calculateTopPadding()
    Box(modifier = Modifier.fillMaxSize()) {
        ProfilePhotoGallery(
            card.profile,
            modifier = Modifier.fillMaxSize(),
            shape = RectangleShape,
            indicatorTopPadding = topInset + FEED_TOP_BAR_HEIGHT,
        )
        WeezzyPhotoScrim()
        FeedCardSummary(
            profile = card.profile,
            onDetails = onDetails,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(
                    start = WeezzyTheme.spacing.md + WeezzyTheme.spacing.xs,
                    end = FEED_ACTIONS_WIDTH,
                    bottom = WeezzyTheme.spacing.lg,
                )
                .semantics {
                    customActions = listOf(
                        CustomAccessibilityAction("Следующий человек") {
                            onNext()
                            true
                        },
                        CustomAccessibilityAction("Предыдущий человек") {
                            onPrevious()
                            true
                        },
                    )
                },
        )
        FeedCardVote(
            myVote = card.myVote,
            voting = voting,
            onLike = onLike,
            onPass = onPass,
            onUndo = onUndo,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = WeezzyTheme.spacing.xs, bottom = WeezzyTheme.spacing.md),
        )
    }
}

@Composable
private fun FeedCardSummary(
    profile: ProfileResponse,
    onDetails: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val photo = WeezzyTheme.photo
    Column(modifier = modifier) {
        Row(
            modifier = Modifier
                .heightIn(min = 48.dp)
                .clickable(onClickLabel = "Подробнее", onClick = onDetails),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(WeezzyTheme.spacing.xs),
        ) {
            Text(
                profile.displayName,
                style = WeezzyTheme.typography.headlineMedium.copy(shadow = photo.textShadow),
                color = photo.content,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Icon(
                WeezzyIcons.Forward,
                contentDescription = null,
                tint = photo.content,
                modifier = Modifier.size(20.dp),
            )
        }
        profile.studyLine().takeIf { it.isNotBlank() }?.let {
            Text(
                it,
                style = WeezzyTheme.typography.bodyMedium.copy(shadow = photo.textShadow),
                color = photo.contentMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        profile.bio?.takeIf { it.isNotBlank() }?.let {
            Text(
                it,
                style = WeezzyTheme.typography.bodyLarge.copy(shadow = photo.textShadow),
                color = photo.content,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = WeezzyTheme.spacing.md - WeezzyTheme.spacing.xs),
            )
        }
    }
}

@Composable
private fun FeedCardVote(
    myVote: ProfileVoteAction?,
    voting: Boolean,
    onLike: () -> Unit,
    onPass: () -> Unit,
    onUndo: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tint = WeezzyTheme.photo.content
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(WeezzyTheme.spacing.md - WeezzyTheme.spacing.xs),
    ) {
        if (myVote != null) {
            WeezzyIconButton(
                WeezzyIcons.Undo,
                contentDescription = if (myVote == ProfileVoteAction.LIKE) {
                    "Отменить лайк"
                } else {
                    "Отменить отказ"
                },
                onClick = onUndo,
                enabled = !voting,
                tint = tint,
                iconSize = 27.dp,
            )
        } else {
            WeezzyIconButton(
                WeezzyIcons.Like,
                contentDescription = "Познакомиться",
                onClick = onLike,
                enabled = !voting,
                tint = tint,
                iconSize = 34.dp,
            )
            WeezzyIconButton(
                WeezzyIcons.Pass,
                contentDescription = "Не интересно",
                onClick = onPass,
                enabled = !voting,
                tint = tint,
                iconSize = 27.dp,
            )
        }
    }
}

@Composable
private fun FeedCardDetails(card: RecommendationSessionItemResponse, onDismiss: () -> Unit) {
    val profile = card.profile
    WeezzyBottomSheet(onDismiss = onDismiss) {
        Text(profile.displayName, style = WeezzyTheme.typography.headlineMedium)
        profile.studyLine().takeIf { it.isNotBlank() }?.let {
            Text(
                it,
                style = WeezzyTheme.typography.bodyMedium,
                color = WeezzyTheme.colors.onSurfaceVariant,
            )
        }
        profile.bio?.takeIf { it.isNotBlank() }?.let {
            Text(it, style = WeezzyTheme.typography.bodyLarge)
        }
        CommonSignals("Общие навыки", card.matchedSkills)
        CommonSignals("Общие интересы", card.matchedInterests)
        CommonSignals("Общие цели", card.matchedGoals)
    }
}

@Composable
private fun NoticeMessage(notice: FeedNotice) {
    WeezzyMessage(
        notice.text,
        kind = if (notice.error) WeezzyMessageKind.ERROR else WeezzyMessageKind.INFO,
        modifier = Modifier
            .widthIn(max = 480.dp)
            .padding(horizontal = WeezzyTheme.spacing.lg, vertical = WeezzyTheme.spacing.sm)
            .semantics { liveRegion = LiveRegionMode.Polite },
    )
}

@Composable
private fun CommonSignals(title: String, names: List<String>) {
    if (names.isEmpty()) return
    WeezzySectionTitle(title)
    WeezzyChipGroup {
        names.forEach { WeezzyTag(it, highlighted = true) }
    }
}

private const val TAIL_KEY_PREFIX = "tail:"
private val FEED_TOP_BAR_HEIGHT = 56.dp
private val FEED_ACTIONS_WIDTH = 72.dp
private const val SWIPE_THRESHOLD = 0.17f
