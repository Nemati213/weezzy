package ru.itmo.nemat.weezzy.recommendation.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import coil3.compose.AsyncImage
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sign
import ru.itmo.nemat.weezzy.connection.ConnectionErrors
import ru.itmo.nemat.weezzy.connection.ConnectionRepository
import ru.itmo.nemat.weezzy.connection.ProfileVoteAction
import ru.itmo.nemat.weezzy.connection.ui.MatchScreen
import ru.itmo.nemat.weezzy.designsystem.WeezzyChipGroup
import ru.itmo.nemat.weezzy.designsystem.WeezzyHeader
import ru.itmo.nemat.weezzy.designsystem.WeezzyIcons
import ru.itmo.nemat.weezzy.designsystem.WeezzyLoading
import ru.itmo.nemat.weezzy.designsystem.WeezzyMessage
import ru.itmo.nemat.weezzy.designsystem.WeezzyMessageKind
import ru.itmo.nemat.weezzy.designsystem.WeezzyOutlinedButton
import ru.itmo.nemat.weezzy.designsystem.WeezzyPrimaryButton
import ru.itmo.nemat.weezzy.designsystem.WeezzyRoundButtonKind
import ru.itmo.nemat.weezzy.designsystem.WeezzyRoundIconButton
import ru.itmo.nemat.weezzy.designsystem.WeezzyScreen
import ru.itmo.nemat.weezzy.designsystem.WeezzySectionTitle
import ru.itmo.nemat.weezzy.designsystem.WeezzyTag
import ru.itmo.nemat.weezzy.designsystem.WeezzyTheme
import ru.itmo.nemat.weezzy.profile.ProfileErrors
import ru.itmo.nemat.weezzy.profile.ProfilePhotoResponse
import ru.itmo.nemat.weezzy.profile.ProfileResponse
import ru.itmo.nemat.weezzy.recommendation.ProfileRecommendationResponse
import ru.itmo.nemat.weezzy.recommendation.RecommendationRepository

data class FeedNotice(val text: String, val error: Boolean)

data class PeopleFeedUiState(
    val cards: List<ProfileRecommendationResponse> = emptyList(),
    val nextCursor: String? = null,
    val loading: Boolean = true,
    val loadingMore: Boolean = false,
    val error: String? = null,
    val voting: Boolean = false,
    val notice: FeedNotice? = null,
    val match: ProfileResponse? = null,
) {
    val current: ProfileRecommendationResponse? get() = cards.firstOrNull()
    val exhausted: Boolean
        get() = cards.isEmpty() && nextCursor == null && !loading && !loadingMore && error == null
}

class PeopleFeedViewModel(
    private val recommendations: RecommendationRepository,
    private val connections: ConnectionRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(PeopleFeedUiState())
    val state: StateFlow<PeopleFeedUiState> = _state.asStateFlow()

    private val seenProfileIds = mutableSetOf<String>()
    private var loadJob: Job? = null

    init {
        refresh()
    }

    fun refresh() {
        if (loadJob?.isActive == true || _state.value.voting) return
        seenProfileIds.clear()
        _state.value = PeopleFeedUiState(match = _state.value.match)
        load(cursor = null)
    }

    fun retry() {
        val state = _state.value
        if (loadJob?.isActive == true) return
        if (state.nextCursor != null) {
            _state.update { it.copy(loadingMore = true, error = null) }
            load(state.nextCursor)
        } else {
            refresh()
        }
    }

    fun like() = vote(ProfileVoteAction.LIKE)

    fun pass() = vote(ProfileVoteAction.PASS)

    fun skip() {
        if (_state.value.current == null) return
        _state.update { it.copy(cards = it.cards.drop(1), notice = null) }
        loadMoreIfNeeded()
    }

    fun onMatchHandled() {
        _state.update { it.copy(match = null) }
    }

    private fun vote(action: ProfileVoteAction) {
        val card = _state.value.current ?: return
        if (_state.value.voting) return
        _state.update { it.copy(cards = it.cards.drop(1), voting = true, notice = null) }
        loadMoreIfNeeded()
        viewModelScope.launch {
            connections.vote(card.profile.id, action).fold(
                onSuccess = { result ->
                    _state.update {
                        it.copy(
                            voting = false,
                            match = if (result.matched) card.profile else it.match,
                        )
                    }
                },
                onFailure = { error ->
                    _state.update {
                        if (ConnectionErrors.isTargetUnavailable(error)) {
                            it.copy(
                                voting = false,
                                notice = FeedNotice(ConnectionErrors.TARGET_UNAVAILABLE, false),
                            )
                        } else {
                            it.copy(
                                cards = listOf(card) + it.cards,
                                voting = false,
                                notice = FeedNotice(ConnectionErrors.vote(error), true),
                            )
                        }
                    }
                },
            )
        }
    }

    private fun loadMoreIfNeeded() {
        val state = _state.value
        val cursor = state.nextCursor ?: return
        if (loadJob?.isActive == true || state.cards.size > PREFETCH_THRESHOLD) return
        _state.update { it.copy(loadingMore = true) }
        load(cursor)
    }

    private fun load(cursor: String?) {
        loadJob = viewModelScope.launch {
            recommendations.page(cursor, PAGE_SIZE).fold(
                onSuccess = { page ->
                    val fresh = page.content.filter { seenProfileIds.add(it.profile.id) }
                    _state.update {
                        it.copy(
                            cards = it.cards + fresh,
                            nextCursor = page.nextCursor,
                            loading = false,
                            loadingMore = false,
                            error = null,
                        )
                    }
                },
                onFailure = { error ->
                    _state.update {
                        it.copy(
                            loading = false,
                            loadingMore = false,
                            error = ProfileErrors.common(error),
                        )
                    }
                },
            )
        }
    }

    companion object {
        const val PAGE_SIZE = 10
        const val PREFETCH_THRESHOLD = 3
    }
}

@Composable
fun PeopleFeedScreen(viewModel: PeopleFeedViewModel = koinViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    val match = state.match
    if (match != null) {
        MatchScreen(profile = match, onContinue = viewModel::onMatchHandled)
        return
    }

    val card = state.current
    when {
        card != null -> key(card.profile.id) {
            FeedCard(
                card = card,
                notice = state.notice,
                voting = state.voting,
                onLike = viewModel::like,
                onPass = viewModel::pass,
                onSkip = viewModel::skip,
            )
        }
        state.loading || state.loadingMore -> WeezzyLoading()
        state.error != null -> WeezzyScreen {
            WeezzyHeader(title = "Люди")
            WeezzyMessage(state.error.orEmpty())
            WeezzyPrimaryButton(text = "Повторить", onClick = viewModel::retry)
        }
        else -> WeezzyScreen {
            WeezzyHeader(
                title = "Пока это все",
                subtitle = "Новые люди появятся позже, а тех, кого вы пропустили без ответа, " +
                    "мы покажем снова через несколько дней",
            )
            state.notice?.let { NoticeMessage(it) }
            WeezzyOutlinedButton(text = "Обновить", onClick = viewModel::refresh)
        }
    }
}

@Composable
private fun FeedCard(
    card: ProfileRecommendationResponse,
    notice: FeedNotice?,
    voting: Boolean,
    onLike: () -> Unit,
    onPass: () -> Unit,
    onSkip: () -> Unit,
) {
    val profile = card.profile
    val scope = rememberCoroutineScope()
    val offsetX = remember { Animatable(0f) }
    var widthPx by remember { mutableIntStateOf(1) }
    val dragState = rememberDraggableState { delta ->
        scope.launch { offsetX.snapTo(offsetX.value + delta) }
    }

    Box(
        modifier = Modifier.fillMaxSize().safeDrawingPadding(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(modifier = Modifier.widthIn(max = 480.dp).fillMaxSize()) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .onSizeChanged { widthPx = it.width.coerceAtLeast(1) }
                    .graphicsLayer {
                        val progress = offsetX.value / widthPx
                        translationX = offsetX.value
                        rotationZ = progress * SWIPE_ROTATION_DEGREES
                        alpha = 1f - min(abs(progress), 1f) * 0.5f
                    }
                    .draggable(
                        state = dragState,
                        orientation = Orientation.Horizontal,
                        onDragStopped = { velocity ->
                            val distance = offsetX.value
                            val passed = abs(distance) > widthPx * SWIPE_DISTANCE_FRACTION ||
                                abs(velocity) > SWIPE_VELOCITY
                            if (passed) {
                                val direction = if (distance != 0f) sign(distance) else sign(velocity)
                                offsetX.animateTo(direction * widthPx * 1.5f, tween(200))
                                onSkip()
                            } else {
                                offsetX.animateTo(0f, spring())
                            }
                        },
                    )
                    .semantics {
                        customActions = listOf(
                            CustomAccessibilityAction("Следующий без ответа") {
                                onSkip()
                                true
                            },
                        )
                    }
                    .verticalScroll(rememberScrollState())
                    .padding(
                        horizontal = WeezzyTheme.spacing.lg,
                        vertical = WeezzyTheme.spacing.md,
                    ),
                verticalArrangement = Arrangement.spacedBy(WeezzyTheme.spacing.md),
            ) {
                notice?.let { NoticeMessage(it) }
                PhotoGallery(profile)
                WeezzyHeader(title = profile.displayName, subtitle = profile.studyLine())
                profile.bio?.takeIf { it.isNotBlank() }?.let {
                    Text(it, style = WeezzyTheme.typography.bodyLarge)
                }
                CommonSignals("Общие навыки", card.matchedSkills)
                CommonSignals("Общие интересы", card.matchedInterests)
                CommonSignals("Общие цели", card.matchedGoals)
            }
            Column(
                modifier = Modifier.fillMaxWidth().padding(
                    horizontal = WeezzyTheme.spacing.lg,
                    vertical = WeezzyTheme.spacing.md,
                ),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(WeezzyTheme.spacing.sm),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(WeezzyTheme.spacing.xl)) {
                    WeezzyRoundIconButton(
                        icon = WeezzyIcons.Pass,
                        contentDescription = "Не интересно",
                        onClick = onPass,
                        kind = WeezzyRoundButtonKind.NEGATIVE,
                        enabled = !voting,
                    )
                    WeezzyRoundIconButton(
                        icon = WeezzyIcons.Like,
                        contentDescription = "Познакомиться",
                        onClick = onLike,
                        kind = WeezzyRoundButtonKind.POSITIVE,
                        enabled = !voting,
                    )
                }
                Text(
                    text = "Свайп в сторону — следующий без ответа",
                    style = WeezzyTheme.typography.labelMedium,
                    color = WeezzyTheme.colors.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun NoticeMessage(notice: FeedNotice) {
    WeezzyMessage(
        notice.text,
        kind = if (notice.error) WeezzyMessageKind.ERROR else WeezzyMessageKind.INFO,
    )
}

@Composable
private fun PhotoGallery(profile: ProfileResponse) {
    val photos = profile.photos.sortedWith(
        compareByDescending<ProfilePhotoResponse> { it.avatar }.thenBy { it.position }
    )
    var index by remember { mutableIntStateOf(0) }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(4f / 5f)
            .clip(WeezzyTheme.shapes.large)
            .background(WeezzyTheme.colors.surfaceContainerHigh)
            .pointerInput(photos.size) {
                detectTapGestures { tap ->
                    index = if (tap.x < size.width / 2) {
                        (index - 1).coerceAtLeast(0)
                    } else {
                        (index + 1).coerceAtMost((photos.size - 1).coerceAtLeast(0))
                    }
                }
            },
    ) {
        photos.getOrNull(index)?.let { photo ->
            AsyncImage(
                model = photo.downloadUrl,
                contentDescription = "Фото ${index + 1} из ${photos.size}",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        if (photos.size > 1) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .padding(WeezzyTheme.spacing.sm),
                horizontalArrangement = Arrangement.spacedBy(WeezzyTheme.spacing.xs),
            ) {
                repeat(photos.size) { position ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(WeezzyTheme.spacing.xs)
                            .clip(CircleShape)
                            .background(
                                if (position == index) {
                                    WeezzyTheme.colors.primary
                                } else {
                                    WeezzyTheme.colors.surfaceContainer
                                }
                            ),
                    )
                }
            }
        }
    }
}

@Composable
private fun CommonSignals(title: String, names: List<String>) {
    if (names.isEmpty()) return
    WeezzySectionTitle(title)
    WeezzyChipGroup {
        names.forEach { WeezzyTag(it) }
    }
}

fun ProfileResponse.studyLine(): String = listOfNotNull(
    course?.let { "$it курс" },
    faculty,
    studyProgram,
).joinToString(" · ")

private const val SWIPE_DISTANCE_FRACTION = 0.3f
private const val SWIPE_VELOCITY = 2000f
private const val SWIPE_ROTATION_DEGREES = 8f
