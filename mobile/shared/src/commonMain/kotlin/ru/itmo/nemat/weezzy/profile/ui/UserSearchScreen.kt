package ru.itmo.nemat.weezzy.profile.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel
import ru.itmo.nemat.weezzy.auth.SessionManager
import ru.itmo.nemat.weezzy.auth.SessionState
import ru.itmo.nemat.weezzy.designsystem.WeezzyAvatar
import ru.itmo.nemat.weezzy.designsystem.WeezzyBackButton
import ru.itmo.nemat.weezzy.designsystem.WeezzyFieldType
import ru.itmo.nemat.weezzy.designsystem.WeezzyFormScreen
import ru.itmo.nemat.weezzy.designsystem.WeezzyHeader
import ru.itmo.nemat.weezzy.designsystem.WeezzyIcons
import ru.itmo.nemat.weezzy.designsystem.WeezzyListRow
import ru.itmo.nemat.weezzy.designsystem.WeezzyMessage
import ru.itmo.nemat.weezzy.designsystem.WeezzyMessageKind
import ru.itmo.nemat.weezzy.designsystem.WeezzyPrimaryButton
import ru.itmo.nemat.weezzy.designsystem.WeezzyTextField
import ru.itmo.nemat.weezzy.profile.ProfileErrors
import ru.itmo.nemat.weezzy.profile.ProfileInput
import ru.itmo.nemat.weezzy.profile.ProfileRepository
import ru.itmo.nemat.weezzy.profile.ProfileResponse
import ru.itmo.nemat.weezzy.profile.orderedPhotos
import ru.itmo.nemat.weezzy.profile.studyLine

sealed interface UserSearchResult {
    data class Found(val profile: ProfileResponse) : UserSearchResult
    data object Self : UserSearchResult
    data object NotFound : UserSearchResult
}

data class UserSearchUiState(
    val username: String = "",
    val inputError: String? = null,
    val searching: Boolean = false,
    val result: UserSearchResult? = null,
    val error: String? = null,
)

class UserSearchViewModel(
    private val repository: ProfileRepository,
    private val sessionManager: SessionManager,
) : ViewModel() {

    private val _state = MutableStateFlow(UserSearchUiState())
    val state: StateFlow<UserSearchUiState> = _state.asStateFlow()
    private var searchJob: Job? = null

    fun onUsername(value: String) {
        val username = ProfileInput.normalizeUsername(value)
        if (username == _state.value.username) return
        searchJob?.cancel()
        _state.value = UserSearchUiState(username = username)
    }

    fun search() {
        val current = _state.value
        if (current.searching) return
        val inputError = ProfileInput.usernameError(current.username)
        if (inputError != null) {
            _state.update { it.copy(inputError = inputError) }
            return
        }
        _state.update { it.copy(searching = true, error = null) }
        searchJob = viewModelScope.launch {
            repository.findByUsername(current.username)
                .onSuccess { profile ->
                    _state.update { it.copy(searching = false, result = profile.toResult()) }
                }
                .onFailure { error ->
                    _state.update { it.copy(searching = false, error = ProfileErrors.common(error)) }
                }
        }
    }

    fun refresh() {
        if (_state.value.result is UserSearchResult.Found) search()
    }

    private fun ProfileResponse?.toResult(): UserSearchResult = when {
        this == null -> UserSearchResult.NotFound
        userId != null && userId == currentUserId() -> UserSearchResult.Self
        else -> UserSearchResult.Found(this)
    }

    private fun currentUserId(): String? =
        (sessionManager.state.value as? SessionState.LoggedIn)?.user?.id
}

@Composable
fun UserSearchScreen(
    onOpenProfile: (String) -> Unit,
    onBack: () -> Unit,
    viewModel: UserSearchViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val search = {
        focusManager.clearFocus()
        viewModel.search()
    }

    LaunchedEffect(Unit) {
        if (state.result == null) focusRequester.requestFocus()
        viewModel.refresh()
    }

    WeezzyFormScreen(
        navigation = { WeezzyBackButton(onClick = onBack) },
        bottom = {
            WeezzyPrimaryButton(text = "Найти", onClick = search, loading = state.searching)
        },
    ) {
        WeezzyHeader(title = "Поиск по нику", subtitle = "Введите ник человека целиком")
        WeezzyTextField(
            value = state.username,
            onValueChange = viewModel::onUsername,
            label = "Ник",
            type = WeezzyFieldType.USERNAME,
            error = state.inputError,
            imeAction = ImeAction.Search,
            onImeAction = search,
            modifier = Modifier.focusRequester(focusRequester),
        )
        state.error?.let { WeezzyMessage(it) }
        when (val result = state.result) {
            is UserSearchResult.Found -> FoundProfileRow(
                profile = result.profile,
                onClick = { onOpenProfile(result.profile.id) },
            )
            UserSearchResult.Self -> WeezzyMessage(
                "Это ваш ник — по нему вас находят другие",
                kind = WeezzyMessageKind.INFO,
            )
            UserSearchResult.NotFound -> WeezzyMessage(
                "Никого с ником @${state.username} не нашли. Проверьте, нет ли опечатки",
                kind = WeezzyMessageKind.INFO,
            )
            null -> Unit
        }
    }
}

@Composable
private fun FoundProfileRow(profile: ProfileResponse, onClick: () -> Unit) {
    WeezzyListRow(
        title = profile.displayName,
        subtitle = profile.studyLine().ifBlank { null },
        caption = profile.username?.let { "@$it" },
        titleMaxLines = 1,
        subtitleMaxLines = 1,
        onClick = onClick,
        leading = {
            WeezzyAvatar(
                url = profile.orderedPhotos().firstOrNull()?.downloadUrl,
                size = 49.dp,
                placeholder = WeezzyIcons.Profile,
            )
        },
    )
}
