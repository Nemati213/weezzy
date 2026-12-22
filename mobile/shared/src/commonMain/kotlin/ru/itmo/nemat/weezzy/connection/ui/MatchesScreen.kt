package ru.itmo.nemat.weezzy.connection.ui

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import ru.itmo.nemat.weezzy.connection.ConnectionRepository
import ru.itmo.nemat.weezzy.connection.ProfileMatchResponse
import ru.itmo.nemat.weezzy.designsystem.WeezzyAvatar
import ru.itmo.nemat.weezzy.designsystem.WeezzyBackButton
import ru.itmo.nemat.weezzy.designsystem.WeezzyHeader
import ru.itmo.nemat.weezzy.designsystem.WeezzyIcons
import ru.itmo.nemat.weezzy.designsystem.WeezzyListLoading
import ru.itmo.nemat.weezzy.designsystem.WeezzyListRow
import ru.itmo.nemat.weezzy.designsystem.WeezzyListScreen
import ru.itmo.nemat.weezzy.designsystem.WeezzyLoadingMore
import ru.itmo.nemat.weezzy.designsystem.WeezzyRetry
import ru.itmo.nemat.weezzy.profile.ProfileErrors
import ru.itmo.nemat.weezzy.profile.orderedPhotos
import ru.itmo.nemat.weezzy.profile.studyLine

data class MatchesUiState(
    val matches: List<ProfileMatchResponse> = emptyList(),
    val nextCursor: String? = null,
    val loading: Boolean = true,
    val loadingMore: Boolean = false,
    val error: String? = null,
) {
    val empty: Boolean get() = matches.isEmpty() && !loading && error == null
}

class MatchesViewModel(private val connections: ConnectionRepository) : ViewModel() {

    private val _state = MutableStateFlow(MatchesUiState())
    val state: StateFlow<MatchesUiState> = _state.asStateFlow()

    private var loadJob: Job? = null

    fun refresh() {
        loadJob?.cancel()
        _state.update {
            it.copy(loading = it.matches.isEmpty(), loadingMore = false, error = null)
        }
        load(cursor = null)
    }

    fun loadMore() {
        val state = _state.value
        val cursor = state.nextCursor ?: return
        if (loadJob?.isActive == true) return
        _state.update { it.copy(loadingMore = true, error = null) }
        load(cursor)
    }

    private fun load(cursor: String?) {
        loadJob = viewModelScope.launch {
            connections.matches(cursor, PAGE_SIZE).fold(
                onSuccess = { page ->
                    _state.update {
                        val previous = if (cursor == null) emptyList() else it.matches
                        val known = previous.mapTo(mutableSetOf()) { match -> match.matchedProfile.id }
                        val fresh = page.content.filter { match -> known.add(match.matchedProfile.id) }
                        it.copy(
                            matches = previous + fresh,
                            nextCursor = page.nextCursor,
                            loading = false,
                            loadingMore = false,
                            error = null,
                        )
                    }
                },
                onFailure = { error ->
                    _state.update {
                        it.copy(loading = false, loadingMore = false, error = ProfileErrors.common(error))
                    }
                },
            )
        }
    }

    companion object {
        const val PAGE_SIZE = 20
    }
}

@Composable
fun MatchesScreen(
    onOpenProfile: (String) -> Unit,
    onBack: () -> Unit,
    viewModel: MatchesViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) { viewModel.refresh() }

    WeezzyListScreen(navigation = { WeezzyBackButton(onClick = onBack) }) {
        item {
            WeezzyHeader(
                title = "Матчи",
                subtitle = if (state.empty) {
                    "Когда симпатия окажется взаимной, человек появится здесь " +
                        "вместе с его Telegram"
                } else {
                    null
                },
            )
        }
        when {
            state.loading -> item { WeezzyListLoading() }
            state.empty -> Unit
            else -> matchItems(state, onOpenProfile, viewModel)
        }
    }
}

private fun LazyListScope.matchItems(
    state: MatchesUiState,
    onOpenProfile: (String) -> Unit,
    viewModel: MatchesViewModel,
) {
    if (state.error != null && state.matches.isEmpty()) {
        item { WeezzyRetry(state.error, onRetry = viewModel::refresh) }
    }
    items(state.matches, key = { it.matchedProfile.id }) { match ->
        MatchRow(match, onClick = { onOpenProfile(match.matchedProfile.id) })
    }
    when {
        state.error != null && state.matches.isNotEmpty() -> item {
            WeezzyRetry(
                state.error,
                onRetry = if (state.nextCursor != null) viewModel::loadMore else viewModel::refresh,
            )
        }
        state.nextCursor != null -> item(key = state.nextCursor) {
            LaunchedEffect(state.nextCursor) { viewModel.loadMore() }
            WeezzyLoadingMore()
        }
    }
}

@Composable
private fun MatchRow(match: ProfileMatchResponse, onClick: () -> Unit) {
    val profile = match.matchedProfile
    WeezzyListRow(
        title = profile.displayName,
        subtitle = if (profile.deleted) {
            "Профиль удалён"
        } else {
            profile.studyLine().ifBlank { null }
        },
        caption = profile.telegram?.takeUnless { profile.deleted }?.let { "@$it" },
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
