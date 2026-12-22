package ru.itmo.nemat.weezzy.profile.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import ru.itmo.nemat.weezzy.connection.ConnectionErrors
import ru.itmo.nemat.weezzy.connection.ConnectionRepository
import ru.itmo.nemat.weezzy.connection.ProfileVoteAction
import ru.itmo.nemat.weezzy.designsystem.WeezzyBackButton
import ru.itmo.nemat.weezzy.designsystem.WeezzyConfirmDialog
import ru.itmo.nemat.weezzy.designsystem.WeezzyHeader
import ru.itmo.nemat.weezzy.designsystem.WeezzyListRow
import ru.itmo.nemat.weezzy.designsystem.WeezzyLoading
import ru.itmo.nemat.weezzy.designsystem.WeezzyMessage
import ru.itmo.nemat.weezzy.designsystem.WeezzyMessageKind
import ru.itmo.nemat.weezzy.designsystem.WeezzyPhotoScrim
import ru.itmo.nemat.weezzy.designsystem.WeezzyPrimaryButton
import ru.itmo.nemat.weezzy.designsystem.WeezzyScreen
import ru.itmo.nemat.weezzy.designsystem.WeezzySecondaryButton
import ru.itmo.nemat.weezzy.designsystem.WeezzyTheme
import ru.itmo.nemat.weezzy.network.AppError
import ru.itmo.nemat.weezzy.profile.ProfileErrors
import ru.itmo.nemat.weezzy.profile.ProfileInput
import ru.itmo.nemat.weezzy.profile.ProfileRepository
import ru.itmo.nemat.weezzy.profile.ProfileResponse
import ru.itmo.nemat.weezzy.profile.headerSubtitle

enum class UserProfileAction { UNMATCH, BLOCK }

data class UserProfileUiState(
    val loading: Boolean = true,
    val error: String? = null,
    val profile: ProfileResponse? = null,
    val matched: Boolean = false,
    val confirming: UserProfileAction? = null,
    val running: UserProfileAction? = null,
    val actionError: String? = null,
    val closed: Boolean = false,
    val voting: Boolean = false,
    val justMatched: Boolean = false,
) {
    val idle: Boolean get() = running == null && !voting
    val liked: Boolean get() = profile?.myVote == ProfileVoteAction.LIKE
}

class UserProfileViewModel(
    private val profileId: String,
    private val knownMatch: Boolean,
    private val profiles: ProfileRepository,
    private val connections: ConnectionRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(UserProfileUiState())
    val state: StateFlow<UserProfileUiState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        _state.update { it.copy(loading = it.profile == null, error = null) }
        viewModelScope.launch {
            profiles.profile(profileId).fold(
                onSuccess = { profile ->
                    _state.update {
                        it.copy(
                            loading = false,
                            profile = profile,
                            matched = !profile.deleted && (knownMatch || profile.telegram != null),
                        )
                    }
                },
                onFailure = { error ->
                    val message = if (error is AppError.Http && error.status == 404) {
                        ConnectionErrors.PROFILE_UNAVAILABLE
                    } else {
                        ProfileErrors.common(error)
                    }
                    _state.update { it.copy(loading = false, error = message) }
                },
            )
        }
    }

    fun like() {
        val state = _state.value
        if (state.profile == null || !state.idle || state.matched || state.liked) return
        _state.update { it.copy(voting = true, actionError = null) }
        viewModelScope.launch {
            connections.vote(profileId, ProfileVoteAction.LIKE)
                .onSuccess { vote ->
                    val opened = if (vote.matched) profiles.profile(profileId).getOrNull() else null
                    _state.update {
                        it.copy(
                            voting = false,
                            profile = (opened ?: it.profile)?.copy(myVote = ProfileVoteAction.LIKE),
                            matched = vote.matched,
                            justMatched = vote.matched,
                        )
                    }
                }
                .onFailure { error -> onVoteFailed(ConnectionErrors.profileVote(error)) }
        }
    }

    fun undoLike() {
        val state = _state.value
        if (!state.idle || state.matched || !state.liked) return
        _state.update { it.copy(voting = true, actionError = null) }
        viewModelScope.launch {
            connections.removeVote(profileId)
                .onSuccess {
                    _state.update {
                        it.copy(voting = false, profile = it.profile?.copy(myVote = null))
                    }
                }
                .onFailure { error -> onVoteFailed(ConnectionErrors.removeVote(error)) }
        }
    }

    fun requestUnmatch() = request(UserProfileAction.UNMATCH)

    fun requestBlock() = request(UserProfileAction.BLOCK)

    fun dismissConfirmation() {
        _state.update { it.copy(confirming = null) }
    }

    fun confirm() {
        val action = _state.value.confirming ?: return
        if (_state.value.running != null) return
        _state.update { it.copy(confirming = null, running = action, actionError = null) }
        viewModelScope.launch {
            val result = when (action) {
                UserProfileAction.UNMATCH -> connections.unmatch(profileId)
                UserProfileAction.BLOCK -> connections.block(profileId)
            }
            _state.update {
                result.fold(
                    onSuccess = { _ -> it.copy(running = null, closed = true) },
                    onFailure = { error ->
                        it.copy(running = null, actionError = ConnectionErrors.profileAction(error))
                    },
                )
            }
        }
    }

    fun onClosedHandled() {
        _state.update { it.copy(closed = false) }
    }

    private fun onVoteFailed(message: String) {
        _state.update { it.copy(voting = false, actionError = message) }
    }

    private fun request(action: UserProfileAction) {
        val state = _state.value
        if (state.profile == null || !state.idle) return
        if (action == UserProfileAction.UNMATCH && !state.matched) return
        _state.update { it.copy(confirming = action, actionError = null) }
    }
}

@Composable
fun UserProfileScreen(
    profileId: String,
    matched: Boolean,
    onReport: (ProfileResponse) -> Unit,
    onClosed: () -> Unit,
    onBack: () -> Unit,
    viewModel: UserProfileViewModel = koinViewModel { parametersOf(profileId, matched) },
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val uriHandler = LocalUriHandler.current

    LaunchedEffect(state.closed) {
        if (state.closed) {
            viewModel.onClosedHandled()
            onClosed()
        }
    }

    val profile = state.profile
    if (profile == null) {
        if (state.loading) {
            WeezzyLoading()
        } else {
            WeezzyScreen {
                ScreenBackButton(onBack)
                WeezzyMessage(state.error ?: ConnectionErrors.PROFILE_UNAVAILABLE)
                WeezzyPrimaryButton(text = "Повторить", onClick = viewModel::load)
            }
        }
        return
    }

    if (profile.deleted) {
        WeezzyScreen {
            ScreenBackButton(onBack)
            WeezzyHeader(title = profile.displayName)
            WeezzyMessage(ConnectionErrors.PROFILE_DELETED, kind = WeezzyMessageKind.INFO)
        }
        return
    }

    UserProfileContent(
        profile = profile,
        state = state,
        onBack = onBack,
        onLike = viewModel::like,
        onUndoLike = viewModel::undoLike,
        onOpenTelegram = { telegram ->
            runCatching { uriHandler.openUri(ProfileInput.telegramUrl(telegram)) }
        },
        onUnmatch = viewModel::requestUnmatch,
        onReport = { onReport(profile) },
        onBlock = viewModel::requestBlock,
    )

    when (state.confirming) {
        UserProfileAction.UNMATCH -> WeezzyConfirmDialog(
            title = "Удалить из матчей?",
            text = "${profile.displayName} пропадёт из ваших матчей, и вы перестанете видеть " +
                "Telegram друг друга",
            confirmText = "Удалить",
            onConfirm = viewModel::confirm,
            onDismiss = viewModel::dismissConfirmation,
            destructive = true,
        )
        UserProfileAction.BLOCK -> WeezzyConfirmDialog(
            title = "Заблокировать?",
            text = "Вы больше не увидите друг друга в рекомендациях, а матч, если он есть, " +
                "будет удалён",
            confirmText = "Заблокировать",
            onConfirm = viewModel::confirm,
            onDismiss = viewModel::dismissConfirmation,
            destructive = true,
        )
        null -> Unit
    }
}

@Composable
private fun UserProfileContent(
    profile: ProfileResponse,
    state: UserProfileUiState,
    onBack: () -> Unit,
    onLike: () -> Unit,
    onUndoLike: () -> Unit,
    onOpenTelegram: (String) -> Unit,
    onUnmatch: () -> Unit,
    onReport: () -> Unit,
    onBlock: () -> Unit,
) {
    val insets = WindowInsets.safeDrawing
    val topInset = insets.asPaddingValues().calculateTopPadding()
    val photoShape = WeezzyTheme.shapes.large.copy(
        topStart = CornerSize(0),
        topEnd = CornerSize(0),
    )
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .widthIn(max = 480.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .windowInsetsPadding(insets.only(WindowInsetsSides.Bottom)),
        ) {
            Box {
                ProfilePhotoGallery(
                    profile,
                    shape = photoShape,
                    indicatorTopPadding = topInset + BACK_BAR_HEIGHT,
                )
                WeezzyPhotoScrim(Modifier.matchParentSize().clip(photoShape))
            }
            Column(
                modifier = Modifier.padding(WeezzyTheme.spacing.lg),
                verticalArrangement = Arrangement.spacedBy(WeezzyTheme.spacing.md),
            ) {
                WeezzyHeader(
                    title = profile.displayName,
                    subtitle = profile.headerSubtitle(),
                )
                profile.bio?.takeIf { it.isNotBlank() }?.let {
                    Text(it, style = WeezzyTheme.typography.bodyLarge)
                }
                state.actionError?.let { WeezzyMessage(it) }
                if (state.matched) {
                    MatchedContact(profile.telegram, state.justMatched, onOpenTelegram)
                } else {
                    LikeBlock(state, onLike, onUndoLike)
                }
                ProfileActions(state, onUnmatch, onReport, onBlock)
            }
        }
        WeezzyBackButton(
            onClick = onBack,
            tint = WeezzyTheme.photo.content,
            modifier = Modifier
                .align(Alignment.TopStart)
                .windowInsetsPadding(insets.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                .padding(WeezzyTheme.spacing.xs),
        )
    }
}

@Composable
private fun MatchedContact(telegram: String?, justMatched: Boolean, onOpen: (String) -> Unit) {
    if (justMatched) {
        WeezzyMessage(
            if (telegram != null) {
                "Это взаимно! Теперь можно написать"
            } else {
                "Это взаимно! Telegram — в списке матчей"
            },
            kind = WeezzyMessageKind.SUCCESS,
        )
    }
    if (telegram != null) {
        Text(
            "Telegram: @$telegram",
            style = WeezzyTheme.typography.bodyMedium,
            color = WeezzyTheme.colors.onSurfaceVariant,
        )
        WeezzyPrimaryButton(text = "Написать в Telegram", onClick = { onOpen(telegram) })
    }
}

@Composable
private fun LikeBlock(state: UserProfileUiState, onLike: () -> Unit, onUndoLike: () -> Unit) {
    Text(
        if (state.liked) {
            "Лайк отправлен. Telegram станет виден, когда симпатия окажется взаимной"
        } else {
            "Telegram станет виден, когда симпатия окажется взаимной"
        },
        style = WeezzyTheme.typography.bodyMedium,
        color = WeezzyTheme.colors.onSurfaceVariant,
    )
    if (state.liked) {
        WeezzySecondaryButton(
            text = if (state.voting) "Отменяем…" else "Отменить лайк",
            onClick = onUndoLike,
            enabled = state.idle,
        )
    } else {
        WeezzyPrimaryButton(
            text = "Познакомиться",
            onClick = onLike,
            enabled = state.running == null,
            loading = state.voting,
        )
    }
}

@Composable
private fun ProfileActions(
    state: UserProfileUiState,
    onUnmatch: () -> Unit,
    onReport: () -> Unit,
    onBlock: () -> Unit,
) {
    val idle = state.idle
    Column(modifier = Modifier.padding(top = WeezzyTheme.spacing.sm)) {
        if (state.matched) {
            WeezzyListRow(
                title = if (state.running == UserProfileAction.UNMATCH) {
                    "Удаляем…"
                } else {
                    "Удалить из матчей"
                },
                subtitle = "Telegram перестанет быть виден",
                onClick = onUnmatch,
                enabled = idle,
                showArrow = false,
            )
        }
        WeezzyListRow(
            title = "Пожаловаться",
            subtitle = "Модераторы рассмотрят жалобу",
            onClick = onReport,
            enabled = idle,
        )
        WeezzyListRow(
            title = if (state.running == UserProfileAction.BLOCK) "Блокируем…" else "Заблокировать",
            subtitle = "Вы больше не увидите друг друга",
            onClick = onBlock,
            enabled = idle,
            destructive = true,
            showArrow = false,
        )
    }
}

@Composable
private fun ScreenBackButton(onBack: () -> Unit) {
    WeezzyBackButton(
        onClick = onBack,
        modifier = Modifier.offset(x = -(WeezzyTheme.spacing.sm + WeezzyTheme.spacing.xs)),
    )
}

private val BACK_BAR_HEIGHT = 56.dp
