package ru.itmo.nemat.weezzy.recommendation.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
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
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel
import ru.itmo.nemat.weezzy.connection.ConnectionErrors
import ru.itmo.nemat.weezzy.connection.ConnectionRepository
import ru.itmo.nemat.weezzy.connection.ProfileVoteAction
import ru.itmo.nemat.weezzy.connection.ui.MatchScreen
import ru.itmo.nemat.weezzy.designsystem.WeezzyBottomSheet
import ru.itmo.nemat.weezzy.designsystem.WeezzyChipGroup
import ru.itmo.nemat.weezzy.designsystem.WeezzyIconButton
import ru.itmo.nemat.weezzy.designsystem.WeezzyIcons
import ru.itmo.nemat.weezzy.designsystem.WeezzyPhotoScrim
import ru.itmo.nemat.weezzy.designsystem.WeezzySectionTitle
import ru.itmo.nemat.weezzy.designsystem.WeezzyTag
import ru.itmo.nemat.weezzy.designsystem.WeezzyTheme
import ru.itmo.nemat.weezzy.feed.FeedContent
import ru.itmo.nemat.weezzy.feed.FeedLoader
import ru.itmo.nemat.weezzy.feed.FeedNotice
import ru.itmo.nemat.weezzy.feed.FeedPage
import ru.itmo.nemat.weezzy.feed.FeedSession
import ru.itmo.nemat.weezzy.feed.FeedSource
import ru.itmo.nemat.weezzy.feed.FeedState
import ru.itmo.nemat.weezzy.feed.ui.FeedFrame
import ru.itmo.nemat.weezzy.feed.ui.FeedOverlay
import ru.itmo.nemat.weezzy.feed.ui.FeedPager
import ru.itmo.nemat.weezzy.feed.ui.FeedTail
import ru.itmo.nemat.weezzy.feed.ui.FeedTopBarHeight
import ru.itmo.nemat.weezzy.network.AppError
import ru.itmo.nemat.weezzy.profile.ProfileResponse
import ru.itmo.nemat.weezzy.profile.studyLine
import ru.itmo.nemat.weezzy.profile.ui.ProfilePhotoGallery
import ru.itmo.nemat.weezzy.recommendation.RecommendationRepository
import ru.itmo.nemat.weezzy.recommendation.RecommendationSessionItemResponse
import ru.itmo.nemat.weezzy.recommendation.RecommendationSessionPageResponse

data class PeopleFeedUiState(
    val feed: FeedState<RecommendationSessionItemResponse> = FeedState(),
    val voting: Boolean = false,
    val match: ProfileResponse? = null,
) : FeedContent<RecommendationSessionItemResponse> by feed

class PeopleFeedViewModel(
    recommendations: RecommendationRepository,
    private val connections: ConnectionRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(PeopleFeedUiState())
    val state: StateFlow<PeopleFeedUiState> = _state.asStateFlow()

    private var votes = 0
    private var voteJob: Job? = null
    private val loader = FeedLoader(
        scope = viewModelScope,
        source = PeopleFeedSource(recommendations),
        pageSize = PAGE_SIZE,
        nothingNewText = NO_NEW_PEOPLE,
        visibleMillis = VISIBLE_MILLIS,
        state = { _state.value.feed },
        update = { change -> _state.update { it.copy(feed = change(it.feed)) } },
        awaitActions = { voteJob?.join() },
        actionCount = { votes },
    )

    init {
        loader.load()
    }

    fun refresh() = loader.refresh()

    fun retry() = loader.retry()

    fun next() = loader.next()

    fun previous() = loader.previous()

    fun onCardSettled(entryId: String?) = loader.onCardSettled(entryId)

    fun onCardVisible(entryId: String?) = loader.onCardVisible(entryId)

    fun onScreenShown() = loader.onScreenShown()

    fun onScreenHidden() = loader.onScreenHidden()

    fun like(entryId: String) = vote(entryId, ProfileVoteAction.LIKE)

    fun pass(entryId: String) = vote(entryId, ProfileVoteAction.PASS)

    fun undoVote(entryId: String) {
        val card = _state.value.window.card(entryId) ?: return
        if (_state.value.voting || card.myVote == null) return
        startVoting(card.entryId, vote = null)
        _state.update { it.copy(feed = it.feed.copy(notice = null)) }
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

    private fun vote(entryId: String, action: ProfileVoteAction) {
        val state = _state.value
        val card = state.window.card(entryId) ?: return
        if (state.voting || card.myVote != null) return
        startVoting(entryId, action)
        loader.moveTo(state.cards.getOrNull(state.window.indexOf(entryId) + 1)?.entryId)
        val movesAfterVote = loader.moves
        voteJob = viewModelScope.launch {
            connections.vote(card.profile.id, action).fold(
                onSuccess = { result ->
                    _state.update {
                        it.copy(
                            voting = false,
                            feed = it.feed.withVote(card.entryId, result.action, result.matched),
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
                            returnToCard = loader.moves == movesAfterVote,
                        )
                    }
                },
            )
        }
        loader.load()
    }

    private fun startVoting(entryId: String, vote: ProfileVoteAction?) {
        votes++
        _state.update {
            it.copy(voting = true, feed = it.feed.withVote(entryId, vote, matched = false))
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
                feed = it.feed.withVote(card.entryId, card.myVote, card.matched).copy(
                    currentEntryId = card.entryId.takeIf { id -> returnToCard && id in it.window }
                        ?: it.currentEntryId,
                    notice = FeedNotice(message, true),
                ),
            )
        }
    }

    private fun removeUnavailable(entryId: String) {
        _state.update {
            it.copy(
                voting = false,
                feed = it.feed.withWindow(it.window.remove(entryId))
                    .copy(notice = FeedNotice(ConnectionErrors.TARGET_UNAVAILABLE, false)),
            )
        }
        loader.load()
    }

    private fun FeedState<RecommendationSessionItemResponse>.withVote(
        entryId: String,
        vote: ProfileVoteAction?,
        matched: Boolean,
    ) = copy(window = window.updateCard(entryId) { it.copy(myVote = vote, matched = matched) })

    companion object {
        const val PAGE_SIZE = 10
        const val VISIBLE_MILLIS = 500L
        const val NO_NEW_PEOPLE = "Новых людей пока нет"
    }
}

private class PeopleFeedSource(
    private val recommendations: RecommendationRepository,
) : FeedSource<RecommendationSessionItemResponse> {

    override suspend fun createSession(clientRequestId: String, pageSize: Int) =
        recommendations.createSession(clientRequestId, pageSize)
            .map { FeedSession(it.sessionId, it.toFeedPage(), it.snapshotLimited) }

    override suspend fun sessionPage(sessionId: String, cursor: String) =
        recommendations.sessionPage(sessionId, cursor).map { it.toFeedPage() }

    override suspend fun recordImpressions(sessionId: String, entryIds: List<String>) =
        recommendations.recordImpressions(sessionId, entryIds)

    private fun RecommendationSessionPageResponse.toFeedPage() =
        FeedPage(pageCursor, nextCursor, previousCursor, items)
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
            PeopleFeedTail(state, viewModel)
        } else {
            key(state.sessionId) { PeoplePager(state, viewModel) }
        }
        FeedOverlay(state.notice) {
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
}

@Composable
private fun PeoplePager(state: PeopleFeedUiState, viewModel: PeopleFeedViewModel) {
    var detailsEntryId by rememberSaveable { mutableStateOf<String?>(null) }

    FeedPager(
        feed = state,
        onCardSettled = viewModel::onCardSettled,
        onCardVisible = viewModel::onCardVisible,
        tail = { PeopleFeedTail(state, viewModel) },
    ) { card ->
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

    detailsEntryId?.let { state.window.card(it) }?.let { card ->
        FeedCardDetails(card, onDismiss = { detailsEntryId = null })
    }
}

@Composable
private fun PeopleFeedTail(state: PeopleFeedUiState, viewModel: PeopleFeedViewModel) {
    FeedTail(
        feed = state,
        title = "Пока это все",
        text = if (state.snapshotLimited) {
            "Эта подборка закончилась. Обновите ленту, чтобы увидеть других людей"
        } else {
            "Новые люди появятся позже, а тех, кого вы пропустили без ответа, " +
                "мы покажем снова через несколько дней"
        },
        onRetry = viewModel::retry,
        onRefresh = viewModel::refresh,
    )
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
            indicatorTopPadding = topInset + FeedTopBarHeight,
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
private fun CommonSignals(title: String, names: List<String>) {
    if (names.isEmpty()) return
    WeezzySectionTitle(title)
    WeezzyChipGroup {
        names.forEach { WeezzyTag(it, highlighted = true) }
    }
}

private val FEED_ACTIONS_WIDTH = 72.dp
