package ru.itmo.nemat.weezzy.team.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDateTime
import org.koin.compose.viewmodel.koinViewModel
import ru.itmo.nemat.weezzy.designsystem.WeezzyBackButton
import ru.itmo.nemat.weezzy.designsystem.WeezzyBottomSheet
import ru.itmo.nemat.weezzy.designsystem.WeezzyHeader
import ru.itmo.nemat.weezzy.designsystem.WeezzyListLoading
import ru.itmo.nemat.weezzy.designsystem.WeezzyListRow
import ru.itmo.nemat.weezzy.designsystem.WeezzyListScreen
import ru.itmo.nemat.weezzy.designsystem.WeezzyLoadingMore
import ru.itmo.nemat.weezzy.designsystem.WeezzyMessage
import ru.itmo.nemat.weezzy.designsystem.WeezzyRetry
import ru.itmo.nemat.weezzy.designsystem.WeezzySecondaryButton
import ru.itmo.nemat.weezzy.designsystem.WeezzySectionTitle
import ru.itmo.nemat.weezzy.designsystem.WeezzyTheme
import ru.itmo.nemat.weezzy.team.TeamErrors
import ru.itmo.nemat.weezzy.team.application.TeamApplicationRepository
import ru.itmo.nemat.weezzy.team.application.TeamApplicationResponse
import ru.itmo.nemat.weezzy.team.application.TeamApplicationStatus
import ru.itmo.nemat.weezzy.team.breakableAfterHyphens
import ru.itmo.nemat.weezzy.team.currentLocalDateTime
import ru.itmo.nemat.weezzy.team.statusText

data class WithdrawalFailure(val applicationId: String, val text: String)

data class TeamApplicationsUiState(
    val applications: List<TeamApplicationResponse> = emptyList(),
    val nextPage: Int? = null,
    val loading: Boolean = true,
    val loadingMore: Boolean = false,
    val error: String? = null,
    val openedId: String? = null,
    val withdrawing: Boolean = false,
    val failure: WithdrawalFailure? = null,
) {
    val empty: Boolean get() = applications.isEmpty() && !loading && error == null
    val opened: TeamApplicationResponse? get() = applications.firstOrNull { it.id == openedId }
    val openedError: String? get() = failure?.takeIf { it.applicationId == openedId }?.text
    val listError: String? get() = failure?.takeIf { it.applicationId != openedId }?.text
}

class TeamApplicationsViewModel(
    private val repository: TeamApplicationRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(TeamApplicationsUiState())
    val state: StateFlow<TeamApplicationsUiState> = _state.asStateFlow()

    private var loadJob: Job? = null
    private var withdrawal: Job? = null

    fun refresh() {
        loadJob?.cancel()
        _state.update {
            it.copy(loading = it.applications.isEmpty(), loadingMore = false, error = null)
        }
        load(page = 0)
    }

    fun loadMore() {
        val page = _state.value.nextPage ?: return
        if (loadJob?.isActive == true) return
        _state.update { it.copy(loadingMore = true, error = null) }
        load(page)
    }

    fun open(applicationId: String) {
        _state.update { it.copy(openedId = applicationId, failure = null) }
    }

    fun close() {
        _state.update { it.copy(openedId = null, failure = null) }
    }

    fun withdraw() {
        val application = _state.value.opened ?: return
        if (_state.value.withdrawing || application.status != TeamApplicationStatus.PENDING) return
        _state.update { it.copy(withdrawing = true, failure = null) }
        withdrawal = viewModelScope.launch {
            repository.withdraw(application.id).fold(
                onSuccess = { onResolved(it) },
                onFailure = { error ->
                    val text = TeamErrors.withdrawApplication(error)
                    _state.update { it.copy(failure = WithdrawalFailure(application.id, text)) }
                },
            )
            _state.update { it.copy(withdrawing = false) }
        }
    }

    private fun onResolved(application: TeamApplicationResponse) {
        val withdrawn = application.status == TeamApplicationStatus.WITHDRAWN
        _state.update { state ->
            state.copy(
                applications = state.applications.map {
                    if (it.id == application.id) application else it
                },
                openedId = state.openedId.takeUnless { withdrawn && it == application.id },
            )
        }
    }

    private fun load(page: Int) {
        loadJob = viewModelScope.launch {
            withdrawal?.join()
            repository.ownApplications(status = null, page, PAGE_SIZE).fold(
                onSuccess = { response ->
                    _state.update {
                        val previous = if (page == 0) emptyList() else it.applications
                        it.copy(
                            applications = (previous + response.content).distinctBy { item -> item.id },
                            nextPage = (page + 1).takeIf { response.hasNext },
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
                            error = TeamErrors.common(error),
                        )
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
fun TeamApplicationsScreen(
    onBack: () -> Unit,
    viewModel: TeamApplicationsViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val now = remember { currentLocalDateTime() }

    LaunchedEffect(Unit) { viewModel.refresh() }

    WeezzyListScreen(
        navigation = { WeezzyBackButton(onClick = onBack) },
        error = state.listError,
    ) {
        item {
            WeezzyHeader(
                title = "Мои отклики",
                subtitle = if (state.empty) {
                    "Здесь появятся позиции в командах, на которые вы откликнулись"
                } else {
                    null
                },
            )
        }
        when {
            state.loading -> item { WeezzyListLoading() }
            state.empty -> Unit
            else -> applicationItems(state, now, viewModel)
        }
    }

    state.opened?.let { application ->
        TeamApplicationSheet(
            application = application,
            now = now,
            withdrawing = state.withdrawing,
            error = state.openedError,
            onWithdraw = viewModel::withdraw,
            onDismiss = viewModel::close,
        )
    }
}

private fun LazyListScope.applicationItems(
    state: TeamApplicationsUiState,
    now: LocalDateTime,
    viewModel: TeamApplicationsViewModel,
) {
    if (state.error != null && state.applications.isEmpty()) {
        item { WeezzyRetry(state.error, onRetry = viewModel::refresh) }
    }
    items(state.applications, key = { it.id }) { application ->
        WeezzyListRow(
            title = application.positionName.breakableAfterHyphens(),
            subtitle = application.teamName.breakableAfterHyphens(),
            caption = application.statusText(now),
            titleMaxLines = 2,
            subtitleMaxLines = 2,
            onClick = { viewModel.open(application.id) },
        )
    }
    when {
        state.error != null && state.applications.isNotEmpty() -> item {
            WeezzyRetry(
                state.error,
                onRetry = if (state.nextPage != null) viewModel::loadMore else viewModel::refresh,
            )
        }
        state.nextPage != null -> item(key = state.nextPage) {
            LaunchedEffect(state.nextPage) { viewModel.loadMore() }
            WeezzyLoadingMore()
        }
    }
}

@Composable
private fun TeamApplicationSheet(
    application: TeamApplicationResponse,
    now: LocalDateTime,
    withdrawing: Boolean,
    error: String?,
    onWithdraw: () -> Unit,
    onDismiss: () -> Unit,
) {
    val pending = application.status == TeamApplicationStatus.PENDING
    WeezzyBottomSheet(
        onDismiss = onDismiss,
        bottom = {
            error?.let {
                WeezzyMessage(
                    it,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            if (pending) {
                WeezzySecondaryButton(
                    text = "Отозвать отклик",
                    onClick = onWithdraw,
                    enabled = !withdrawing,
                )
            }
        },
    ) {
        Text(
            application.positionName.breakableAfterHyphens(),
            style = WeezzyTheme.typography.headlineSmall,
        )
        Column(
            modifier = Modifier.semantics(mergeDescendants = true) {
                liveRegion = LiveRegionMode.Polite
            },
            verticalArrangement = Arrangement.spacedBy(WeezzyTheme.spacing.xs),
        ) {
            Caption(application.teamName)
            Caption(application.statusText(now))
        }
        application.message?.let {
            WeezzySectionTitle("Ваше сообщение")
            Text(it, style = WeezzyTheme.typography.bodyLarge)
        }
        if (pending) Caption("Ответ владельца придёт в уведомления")
    }
}
