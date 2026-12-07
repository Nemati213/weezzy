package ru.itmo.nemat.weezzy.profile.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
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
import ru.itmo.nemat.weezzy.designsystem.WeezzyConfirmDialog
import ru.itmo.nemat.weezzy.designsystem.WeezzyHeader
import ru.itmo.nemat.weezzy.designsystem.WeezzyLoading
import ru.itmo.nemat.weezzy.designsystem.WeezzyMessage
import ru.itmo.nemat.weezzy.designsystem.WeezzyMessageKind
import ru.itmo.nemat.weezzy.designsystem.WeezzyOutlinedButton
import ru.itmo.nemat.weezzy.designsystem.WeezzyPrimaryButton
import ru.itmo.nemat.weezzy.designsystem.WeezzyScreen
import ru.itmo.nemat.weezzy.designsystem.WeezzyTextButton
import ru.itmo.nemat.weezzy.designsystem.WeezzyTheme
import ru.itmo.nemat.weezzy.network.AppError
import ru.itmo.nemat.weezzy.profile.ProfileErrors
import ru.itmo.nemat.weezzy.profile.ProfileInput
import ru.itmo.nemat.weezzy.profile.ProfileRepository
import ru.itmo.nemat.weezzy.profile.ProfileResponse
import ru.itmo.nemat.weezzy.profile.studyLine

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
)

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

    private fun request(action: UserProfileAction) {
        val state = _state.value
        if (state.profile == null || state.running != null) return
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
                WeezzyMessage(state.error ?: ConnectionErrors.PROFILE_UNAVAILABLE)
                WeezzyPrimaryButton(text = "Повторить", onClick = viewModel::load)
                WeezzyTextButton("Назад", onClick = onBack, modifier = Modifier.fillMaxWidth())
            }
        }
        return
    }

    WeezzyScreen {
        WeezzyTextButton("Назад", onClick = onBack)
        if (profile.deleted) {
            WeezzyHeader(title = profile.displayName)
            WeezzyMessage(ConnectionErrors.PROFILE_DELETED, kind = WeezzyMessageKind.INFO)
            return@WeezzyScreen
        }
        ProfilePhotoGallery(profile)
        WeezzyHeader(title = profile.displayName, subtitle = profile.studyLine().ifBlank { null })
        profile.bio?.takeIf { it.isNotBlank() }?.let {
            Text(it, style = WeezzyTheme.typography.bodyLarge)
        }
        state.actionError?.let { WeezzyMessage(it) }
        val telegram = profile.telegram
        if (telegram != null) {
            Text(
                "Telegram: @$telegram",
                style = WeezzyTheme.typography.bodyMedium,
                color = WeezzyTheme.colors.onSurfaceVariant,
            )
            WeezzyPrimaryButton(
                text = "Написать в Telegram",
                onClick = { runCatching { uriHandler.openUri(ProfileInput.telegramUrl(telegram)) } },
            )
        } else if (!state.matched) {
            WeezzyMessage(
                "Telegram станет виден, когда симпатия окажется взаимной",
                kind = WeezzyMessageKind.INFO,
            )
        }
        if (state.matched) {
            WeezzyOutlinedButton(
                text = if (state.running == UserProfileAction.UNMATCH) "Удаляем…" else "Удалить из матчей",
                onClick = viewModel::requestUnmatch,
                enabled = state.running == null,
            )
        }
        WeezzyTextButton(
            text = "Пожаловаться",
            onClick = { onReport(profile) },
            enabled = state.running == null,
            modifier = Modifier.fillMaxWidth(),
        )
        WeezzyTextButton(
            text = if (state.running == UserProfileAction.BLOCK) "Блокируем…" else "Заблокировать",
            onClick = viewModel::requestBlock,
            enabled = state.running == null,
            modifier = Modifier.fillMaxWidth(),
        )
    }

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
