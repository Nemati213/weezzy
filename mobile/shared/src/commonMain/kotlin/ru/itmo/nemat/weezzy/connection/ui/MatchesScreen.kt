package ru.itmo.nemat.weezzy.connection.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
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
import ru.itmo.nemat.weezzy.designsystem.WeezzyLoading
import ru.itmo.nemat.weezzy.designsystem.WeezzyMessage
import ru.itmo.nemat.weezzy.designsystem.WeezzySecondaryButton
import ru.itmo.nemat.weezzy.designsystem.WeezzyTextButton
import ru.itmo.nemat.weezzy.designsystem.WeezzyTheme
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

    Box(
        modifier = Modifier.fillMaxSize().safeDrawingPadding(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(modifier = Modifier.widthIn(max = 480.dp).fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = WeezzyTheme.spacing.sm, end = WeezzyTheme.spacing.lg),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                WeezzyTextButton("Назад", onClick = onBack)
                Text("Матчи", style = WeezzyTheme.typography.titleLarge)
            }
            when {
                state.loading -> WeezzyLoading()
                state.empty -> Column(
                    modifier = Modifier.padding(WeezzyTheme.spacing.lg),
                    verticalArrangement = Arrangement.spacedBy(WeezzyTheme.spacing.md),
                ) {
                    Text("Пока нет матчей", style = WeezzyTheme.typography.titleMedium)
                    Text(
                        "Когда симпатия окажется взаимной, человек появится здесь " +
                            "вместе с его Telegram",
                        style = WeezzyTheme.typography.bodyLarge,
                        color = WeezzyTheme.colors.onSurfaceVariant,
                    )
                }
                else -> MatchList(state, onOpenProfile, viewModel)
            }
        }
    }
}

@Composable
private fun MatchList(
    state: MatchesUiState,
    onOpenProfile: (String) -> Unit,
    viewModel: MatchesViewModel,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(WeezzyTheme.spacing.xs),
    ) {
        if (state.error != null && state.matches.isEmpty()) {
            item {
                Column(
                    modifier = Modifier.padding(WeezzyTheme.spacing.lg),
                    verticalArrangement = Arrangement.spacedBy(WeezzyTheme.spacing.md),
                ) {
                    WeezzyMessage(state.error)
                    WeezzySecondaryButton(text = "Повторить", onClick = viewModel::refresh)
                }
            }
        }
        items(state.matches, key = { it.matchedProfile.id }) { match ->
            MatchRow(match, onClick = { onOpenProfile(match.matchedProfile.id) })
        }
        when {
            state.error != null && state.matches.isNotEmpty() -> item {
                Column(
                    modifier = Modifier.padding(WeezzyTheme.spacing.lg),
                    verticalArrangement = Arrangement.spacedBy(WeezzyTheme.spacing.md),
                ) {
                    WeezzyMessage(state.error)
                    WeezzySecondaryButton(
                        text = "Повторить",
                        onClick = if (state.nextCursor != null) viewModel::loadMore else viewModel::refresh,
                    )
                }
            }
            state.nextCursor != null -> item(key = state.nextCursor) {
                LaunchedEffect(state.nextCursor) { viewModel.loadMore() }
                Box(
                    modifier = Modifier.fillMaxWidth().padding(WeezzyTheme.spacing.md),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "Загружаем…",
                        style = WeezzyTheme.typography.labelMedium,
                        color = WeezzyTheme.colors.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun MatchRow(match: ProfileMatchResponse, onClick: () -> Unit) {
    val profile = match.matchedProfile
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = WeezzyTheme.spacing.lg, vertical = WeezzyTheme.spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(WeezzyTheme.spacing.md),
    ) {
        WeezzyAvatar(url = profile.orderedPhotos().firstOrNull()?.downloadUrl, size = 56.dp)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                profile.displayName,
                style = WeezzyTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val subtitle = when {
                profile.deleted -> "Профиль удалён"
                profile.telegram != null -> "@${profile.telegram}"
                else -> profile.studyLine()
            }
            if (subtitle.isNotBlank()) {
                Text(
                    subtitle,
                    style = WeezzyTheme.typography.bodyMedium,
                    color = WeezzyTheme.colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
